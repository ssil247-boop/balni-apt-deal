package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.KakaoSearchParser
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.3 → **v1.9** — 검색 키가 하나도 없이 data.go.kr 실거래가 키만으로 도는 스캔.
 *
 * v1.9 에서 바뀐 것: 예전에는 이 상황에서 [com.balni.aptdeal.shared.calc.DealDropDetector] 가
 * 「최근 3개월 최저 실거래가 vs 직전 평균」을 자동으로 돌려 **급매 후보처럼** 띄웠다.
 * 성실님 지적 — 「급매물소개라고 말은 하면서 낮은 실거래가 소개는 뭐야」.
 * 이제 키가 없으면 후보를 **만들지 않고** 카카오 REST API 키 안내만 남긴다.
 * 급락 카드는 `includeTradeDrops = true` 로 **직접 켰을 때만** 붙는다(기본 꺼짐).
 */
class TradeOnlyScanSimulationTest {

    private val today = LocalDate.parse("2026-12-17")

    /** 인천 서해구 — 2026-07-01 개편으로 옛 서구(28260)에서 옮겨 온 코드 */
    private val seohae = RegionCatalog.find("28275")!!

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        var calls = 0
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? {
            calls++
            return data["${region.lawdCd}:$yyyymm"] ?: emptyList()
        }
    }

    private fun record(name: String, area: Double, manWon: Long, date: String, umdNm: String = "청라동") = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm
    )

    /** 서해구 청라자이 타입 두 개 — 하나는 급락, 하나는 보합 */
    private fun chunraTrades() = mapOf(
        "28275:202612" to listOf(
            record("청라자이", 145.32, 60_000, "2026-12-02"),
            record("청라자이", 84.97, 71_000, "2026-12-05")
        ),
        "28275:202611" to listOf(record("청라자이", 145.32, 61_500, "2026-11-11")),
        "28275:202609" to listOf(record("청라자이", 145.32, 63_200, "2026-09-28")),
        "28275:202608" to listOf(
            record("청라자이", 145.32, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 70_500, "2026-08-14")
        ),
        "28275:202607" to listOf(record("청라자이", 84.97, 70_000, "2026-07-20"))
    )

    /** 호가 모드 검증용 — 107.6㎡(44평형) 의 **최근 실거래가 2026-09 6억 3,200만원** (12월 거래 없음) */
    private fun quoteTrades() = mapOf(
        "28275:202609" to listOf(record("청라자이", 107.6, 63_200, "2026-09-28")),
        "28275:202608" to listOf(
            record("청라자이", 107.6, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 70_500, "2026-08-14")
        ),
        "28275:202612" to listOf(record("청라자이", 84.97, 71_000, "2026-12-05"))
    )

    @Test
    fun `키가 없으면 급락 후보 대신 카카오 키 안내만 남는다`() {
        val scanner = DealScanner(FakeTrades(chunraTrades()), EmptyBlogSource, today)
        val result = scanner.scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertFalse(result.quoteMode)                    // 검색 키 없음
        assertTrue(result.needsQuoteKey)                  // 키 입력 안내 상태
        assertTrue(result.candidates.isEmpty())
        assertTrue(result.alerts.isEmpty())
        assertEquals(0, result.quoteCount)
        assertEquals(0, result.dropCount)
        assertTrue(result.message.contains(DealScanner.QUOTE_KEY_GUIDE))
        assertTrue(result.message.contains("카카오 REST API 키"))
        // 호가 검색을 위해 네트워크를 부르지 않았다 — 실거래 6개월치만
        assertEquals(6, result.apiCalls)
    }

    @Test
    fun `실거래 급락은 옵션을 켠 경우에만 급락 카드로 붙는다`() {
        val result = DealScanner(
            FakeTrades(chunraTrades()),
            EmptyBlogSource,
            today,
            includeTradeDrops = true
        ).scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertFalse(result.needsQuoteKey)             // 옵션을 켰으므로 안내를 띄우지 않는다
        assertEquals(1, result.dropCount)             // 145.32㎡ 만 급락
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("청라자이", alert.aptName)
        assertEquals(DealMode.TRADE_DROP, alert.mode)
        assertEquals(600_000_000L, alert.askingWon)
        assertEquals(636_000_000L, alert.baseWon)     // 직전 평균 (63,200 + 64,000) / 2
        assertTrue(alert.comparisonLine().contains("직전 평균"))
        assertTrue(alert.badgeText().startsWith("실거래 급락"))
        assertEquals("최근 3개월 최저 실거래", alert.priceLabel())
        assertTrue(result.message.contains("실거래 급락 1건"))
    }

    @Test
    fun `급락 후보가 안경 알림 JSON 을 거쳐 480x640 HUD 에 들어간다`() {
        val alert = DealScanner(
            FakeTrades(chunraTrades()),
            EmptyBlogSource,
            today,
            includeTradeDrops = true
        ).scan(listOf(seohae), 6, AreaBand.ALL, 5.0).alerts.first()

        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))
        assertNotNull(decoded)
        assertEquals(DealMode.TRADE_DROP, decoded!!.mode)
        assertEquals(3, decoded.dropMonths)
        assertEquals(alert.baseWon, decoded.baseWon)
        assertEquals(alert.askingWon, decoded.askingWon)

        val frame = HudLayoutEngine.build(decoded, index = 0, total = 1, width = 480, height = 640)
        val text = frame.lines().joinToString(" | ")
        assertTrue(text.contains("[실거래 급락]"))
        assertTrue(text.contains("청라자이"))
        assertTrue(text.contains("최근 3개월 최저 실거래"))
        assertTrue(text.contains("직전 평균"))
        assertTrue(text.contains("낮음"))
        for (t in frame.texts) {
            assertTrue("위로 벗어남: '${t.text}'", t.top >= 0f)
            assertTrue("아래로 벗어남: '${t.text}' bottom=${t.bottom}", t.bottom <= 640f)
            if (t.align == com.balni.aptdeal.shared.hud.HudAlign.RIGHT) {
                assertTrue("오른쪽 벗어남: '${t.text}'", t.x <= 480f)
                assertTrue("왼쪽 벗어남: '${t.text}'", t.x - t.estimatedWidth >= -1f)
            } else {
                assertTrue("폭 초과: '${t.text}' x=${t.x} w=${t.estimatedWidth}", t.x + t.estimatedWidth <= 481f)
            }
        }
        // 겹침 없음 — 글자 사각형끼리 교차하지 않는다
        val rects = frame.texts.map { listOf(it.x, it.top, it.x + it.estimatedWidth, it.bottom) }
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val overlapX = a[0] < b[2] - 0.5f && b[0] < a[2] - 0.5f
                val overlapY = a[1] < b[3] - 0.5f && b[1] < a[3] - 0.5f
                assertFalse("HUD 글자 겹침: ${frame.texts[i].text} ↔ ${frame.texts[j].text}", overlapX && overlapY)
            }
        }
        // 상세 화면에서도 최근 실거래가 보인다
        val detail = HudLayoutEngine.build(decoded, detail = true, width = 480, height = 640)
        assertTrue(detail.lines().any { it.contains("최근 실거래") })
    }

    @Test
    fun `카카오 키만 있어도 호가 모드로 동작한다`() {
        // 카카오 응답을 그대로 파서에 넣어 만든 소스 (네트워크 없이 같은 경로)
        val kakaoJson = """
            {"documents":[
              {"title":"<b>청라자이</b> 44평 급매","contents":"44평 6억 급매입니다. 최근 실거래 6억 1,000만원보다 낮습니다.","url":"https://blog.example.com/1","blogname":"인천부동산","datetime":"2026-12-10T09:00:00.000+09:00"},
              {"title":"청라자이 실거주 후기","contents":"역 5분이고 조용합니다. 주차 넉넉하고 관리 상태 좋아요.","url":"https://blog.example.com/2","blogname":"청라주민","datetime":"2026-12-09T09:00:00.000+09:00"}
            ],"meta":{"total_count":2}}
        """.trimIndent()
        val kakaoSource = object : BlogSource {
            val docs = KakaoSearchParser.parseBlog(kakaoJson)
            override fun blog(query: String, display: Int): List<BlogSnippet> =
                if (query.contains("후기")) docs.filter { it.title.contains("후기") } else docs
            override fun image(query: String): String = ""
            override val available: Boolean get() = true
        }
        val result = DealScanner(FakeTrades(quoteTrades()), kakaoSource, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.quoteMode)
        assertFalse(result.needsQuoteKey)
        assertTrue(result.quoteCount >= 1)
        val quote = result.alerts.firstOrNull { it.mode == DealMode.QUOTE }
        assertNotNull(quote)
        assertEquals(600_000_000L, quote!!.askingWon)
        assertEquals(44, quote.pyeong)
        assertTrue(quote.review.isNotBlank())
        // 같은 단지·타입이 급락 후보로 중복되지 않는다
        assertEquals(1, result.alerts.count { it.aptName == "청라자이" && it.pyeong == 44 })
        assertTrue(result.message.contains("급매 후보"))
    }

    @Test
    fun `v1_5 급락 후보에는 서해구 청라동이 붙어 HUD·음성 안내까지 간다`() {
        val alert = DealScanner(
            FakeTrades(chunraTrades()),
            EmptyBlogSource,
            today,
            includeTradeDrops = true
        ).scan(listOf(seohae), 6, AreaBand.ALL, 5.0).alerts.first()
        assertEquals("인천 서해구 청라동", alert.location)

        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("인천 서해구 청라동", decoded.location)
        for ((w, h) in listOf(480 to 480, 480 to 640)) {
            for (detail in listOf(false, true)) {
                val frame = HudLayoutEngine.build(decoded, detail = detail, width = w, height = h)
                assertTrue(
                    "${w}x$h detail=$detail 위치줄 없음",
                    frame.lines().any { it == "위치 인천 서해구 청라동" }
                )
            }
        }
        assertTrue(alert.speakText().startsWith("실거래 급락 알림. 인천 서해구 청라동. 청라자이."))
        // 폰 카드도 위치가 첫 줄
        assertEquals(
            "인천 서해구 청라동",
            com.balni.aptdeal.shared.ui.DealCardTexts.lines(alert).first()
        )
    }

    @Test
    fun `옛 서구 28260 을 고른 상태로 저장돼 있어도 서해구로 스캔된다`() {
        // prefs 에 예전 코드가 남아 있던 경우 — resolve 가 새 코드로 펼친다
        val regions = RegionCatalog.resolve(listOf("28260"))
        assertEquals(listOf("28275", "28290"), regions.map { it.lawdCd })
        val trades = FakeTrades(chunraTrades())   // 28290 데이터는 없음(빈 목록)
        // v1.9 — 기본값에서는 급매물이 없으므로 키 안내만 남는다
        val quiet = DealScanner(trades, EmptyBlogSource, today).scan(regions, 6, AreaBand.ALL, 5.0)
        assertTrue(quiet.ok)
        assertTrue(quiet.alerts.isEmpty())
        assertTrue(quiet.needsQuoteKey)
        // 급락 옵션을 켜면 예전처럼 1건이 잡힌다
        val result = DealScanner(trades, EmptyBlogSource, today, includeTradeDrops = true)
            .scan(regions, 6, AreaBand.ALL, 5.0)
        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
    }
}
