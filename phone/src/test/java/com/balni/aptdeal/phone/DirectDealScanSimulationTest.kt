package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.6 — 성실님 폰 스크린샷(인천 서해구, `지금 한 번 스캔`) 그대로를 재현한다.
 *
 * 스크린샷에는 `두산 25평형 8,900만원(91% 낮음)`, `공작아파트 20평형 8,400만원(87.6% 낮음)` 이
 * 1·2번으로 올라와 진짜 급매를 가리고 있었다. v1.6 은
 *  · 직거래(`dealingGbn=직거래`)와
 *  · 직전 평균 대비 25% 이상 떨어진 이상치 (v1.8: 40% → 25%)
 * 를 빼고, 남은 정상 5~24% 급락만 알린다. 카드·안경 알림에는 시·구·동이 반드시 붙는다.
 */
class DirectDealScanSimulationTest {

    private val today = LocalDate.parse("2026-12-17")
    private val seohae = RegionCatalog.find("28275")!!        // 인천 서해구 (옛 서구 청라·검암·가정)

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>> = emptyMap()) : BlogSource {
        val queries = ArrayList<String>()
        override fun blog(query: String, display: Int): List<BlogSnippet> {
            queries.add(query)
            return data[query] ?: emptyList()
        }

        override fun image(query: String): String = ""
        override val available: Boolean get() = false
    }

    private fun record(
        name: String,
        area: Double,
        manWon: Long,
        date: String,
        dealingGbn: String = "중개거래",
        umdNm: String = "청라동"
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm,
        dealingGbn = dealingGbn
    )

    /** 스크린샷의 세 단지 + 정상 급락 한 곳 */
    private val screenshotData = mapOf(
        "28275:202608" to listOf(
            record("두산", 59.94, 98_000, "2026-08-12"),
            record("공작아파트", 50.02, 67_500, "2026-08-03"),
            record("청라자이", 84.97, 64_000, "2026-08-10")
        ),
        "28275:202609" to listOf(
            record("두산", 59.94, 98_714, "2026-09-05"),
            record("공작아파트", 50.02, 68_078, "2026-09-18"),
            record("청라자이", 84.97, 63_200, "2026-09-28")
        ),
        "28275:202611" to listOf(
            record("두산", 59.94, 8_900, "2026-11-20", dealingGbn = "직거래")
        ),
        "28275:202612" to listOf(
            record("공작아파트", 50.02, 8_400, "2026-12-01"),
            record("청라자이", 84.97, 60_000, "2026-12-02")
        )
    )

    @Test
    fun `스크린샷의 91퍼센트 87퍼센트 후보는 사라지고 정상 급락만 알린다`() {
        // v1.9 — 실거래 급락 카드는 옵션을 직접 켰을 때만 나온다
        val result = DealScanner(
            FakeTrades(screenshotData),
            FakeBlogs(),
            today,
            includeTradeDrops = true
        ).scan(listOf(seohae), periodMonths = 6, band = AreaBand.ALL, thresholdPct = 5.0)

        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("청라자이", alert.aptName)
        assertEquals(DealMode.TRADE_DROP, alert.mode)
        assertEquals(600_000_000L, alert.askingWon)
        assertEquals(5.66, alert.diffPct, 0.02)
        // 두산·공작아파트는 어떤 형태로도 남지 않는다
        assertFalse(result.alerts.any { it.aptName == "두산" })
        assertFalse(result.alerts.any { it.aptName == "공작아파트" })
        // 뺀 건수도 폰 결과줄에 알려 준다
        assertEquals("직거래 1건·이상치 1건 제외", result.filterNote)
    }

    @Test
    fun `남은 후보에는 시·구·동이 붙고 카드·JSON·검색링크까지 이어진다`() {
        val alert = DealScanner(
            FakeTrades(screenshotData),
            FakeBlogs(),
            today,
            includeTradeDrops = true
        ).scan(listOf(seohae), 6, AreaBand.ALL, 5.0).alerts.first()

        // 카드 맨 윗줄 · 안경 HUD 위치줄 · TTS
        assertEquals("인천 서해구 청라동", alert.location)
        assertEquals("인천 서해구 청라동", DealCardTexts.location(alert))
        assertEquals("인천 서해구 청라동", DealCardTexts.lines(alert).first())
        assertTrue(alert.speakText().startsWith("실거래 급락 알림. 인천 서해구 청라동."))

        // 폰 → 안경 JSON 왕복에서 위치가 빠지지 않는다
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("인천 서해구 청라동", decoded.location)

        // 네이버부동산·호갱노노·평면도 검색에 지역 + 단지명이 들어간다
        assertEquals(
            "https://fin.land.naver.com/search?q=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EC%B2%AD%EB%9D%BC%EC%9E%90%EC%9D%B4",
            DealLinks.naverLand(decoded.aptName, decoded.locationLine())
        )
        assertEquals(
            "https://hogangnono.com/search?q=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EC%B2%AD%EB%9D%BC%EC%9E%90%EC%9D%B4",
            DealLinks.hogangnono(decoded.aptName, decoded.locationLine())
        )
        assertTrue(DealLinks.naverBlog(decoded.aptName, "평면도", decoded.locationLine()).contains("%EC%B2%AD%EB%9D%BC%EB%8F%99"))
    }

    @Test
    fun `직거래만 남으면 후보가 없고 직거래 제외 건수만 남는다`() {
        val data = mapOf(
            "28275:202608" to listOf(record("두산", 59.94, 98_000, "2026-08-12")),
            "28275:202609" to listOf(record("두산", 59.94, 98_714, "2026-09-05")),
            "28275:202611" to listOf(record("두산", 59.94, 8_900, "2026-11-20", dealingGbn = "직거래"))
        )
        val result = DealScanner(FakeTrades(data), FakeBlogs(), today).scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertTrue(result.ok)
        assertTrue(result.alerts.isEmpty())
        // v1.9 — 검색 키가 없으면 호가 글을 읽을 수 없어 후보 대신 키 안내만 남긴다
        assertTrue(result.needsQuoteKey)
        assertTrue(result.message.contains(DealScanner.QUOTE_KEY_GUIDE))
        assertEquals("직거래 1건 제외", result.filterNote)
    }

    @Test
    fun `직거래 필터는 호가 모드의 기준가도 지킨다`() {
        // 네이버·카카오 키가 있는 경우 — 8,900만원 직거래가 기준가를 끌어내리면 안 된다
        val data = mapOf(
            "28275:202611" to listOf(record("두산", 59.94, 98_000, "2026-11-01")),
            "28275:202612" to listOf(record("두산", 59.94, 8_900, "2026-12-01", dealingGbn = "직거래"))
        )
        val blogs = object : BlogSource {
            override fun blog(query: String, display: Int): List<BlogSnippet> =
                if (query.contains("급매")) listOf(
                    BlogSnippet(
                        title = "두산 25평 급매",
                        description = "25평 9억 2,000만원 급매입니다",
                        blogger = "청라대박부동산",
                        postDate = "20261210",
                        link = "https://blog.naver.com/x/1"
                    )
                ) else emptyList()

            override fun image(query: String): String = ""
        }
        val result = DealScanner(FakeTrades(data), blogs, today).scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(DealMode.QUOTE, alert.mode)
        assertEquals(980_000_000L, alert.baseWon)      // 직거래 8,900만원이 아니라 정상 거래
        assertTrue(alert.isLower)
        assertEquals("인천 서해구 청라동", alert.location)
    }

    @Test
    fun `직접 비교도 직거래 8,900만원에 흔들리지 않는다`() {
        val data = mapOf(
            "28275:202609" to listOf(record("두산", 59.94, 98_000, "2026-09-05")),
            "28275:202611" to listOf(record("두산", 59.94, 98_714, "2026-11-20")),
            "28275:202612" to listOf(record("두산", 59.94, 8_900, "2026-12-01", dealingGbn = "직거래"))
        )
        val result = DealScanner(FakeTrades(data), FakeBlogs(), today).compareManual(
            regions = listOf(seohae),
            periodMonths = 6,
            complexName = "두산",
            excluUseAr = 59.94,
            askingWon = 920_000_000L,
            thresholdPct = 5.0
        )
        val candidate = result.candidate!!
        assertEquals(987_140_000L, candidate.bargain.benchmark.priceWon)
        assertEquals("인천 서해구 청라동", candidate.location)
    }
}
