package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.9 — **급매물은 블로그·웹 게시글(호가)에서만 찾는다**.
 *
 * 성실님 지적: 「블로그등 게시글을 통해 실거래가 비교 급매를 찾아야지 급매물소개라고 말은 하면서
 * 낮은 실거래가 소개는 뭐야」.
 *  · 검색 키가 없으면 후보 0건 + 카카오 REST API 키 안내
 *  · 실거래 급락은 옵션(기본 꺼짐)을 켜야만 붙는다 — 켜지 않으면 데이터에 급락이 있어도 섞이지 않는다
 */
class V19QuoteOnlyScanTest {

    private val today = LocalDate.parse("2026-12-17")
    private val seohae = RegionCatalog.find("28275")!!

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>>) : BlogSource {
        val queries = ArrayList<String>()
        override fun blog(query: String, display: Int): List<BlogSnippet> {
            queries.add(query)
            return data[query] ?: emptyList()
        }

        override fun image(query: String): String = ""
    }

    private fun record(
        name: String,
        area: Double,
        manWon: Long,
        date: String,
        floor: Int = 8,
        umdNm: String = "청라동"
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        floor = floor,
        umdNm = umdNm,
        dealingGbn = "중개거래"
    )

    private fun snippet(title: String, desc: String) =
        BlogSnippet(title = title, description = desc, blogger = "청라대박부동산", postDate = "20261210", link = "https://blog.naver.com/x/1")

    /** 59.84㎡·59.93㎡ 두 거래 + 84.97㎡ 한 거래 (v1.9 는 1㎡ 단위로 묶는다) */
    private fun smallTypes() = mapOf(
        "28275:202611" to listOf(
            record("청라자이", 59.84, 70_000, "2026-11-02"),
            record("청라자이", 59.93, 71_000, "2026-11-20"),
            record("청라자이", 84.97, 95_000, "2026-11-15")
        )
    )

    @Test
    fun `59_84제곱미터와 59_93제곱미터 표본이 한 타입으로 합쳐져 기준가가 만들어진다`() {
        val blogs = FakeBlogs(
            mapOf(
                "청라동 청라자이 급매 부동산" to listOf(snippet("청라자이 24평 급매", "청라자이 24평 6억 6,000만원 급매")),
                "청라동 청라자이 실거주 후기" to emptyList()
            )
        )
        val result = DealScanner(FakeTrades(smallTypes()), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        val alert = result.alerts.firstOrNull { it.pyeong == 24 }
        assertTrue("59㎡대 후보가 없습니다: ${result.alerts.map { it.aptName + it.pyeong }}", alert != null)
        assertEquals(660_000_000L, alert!!.askingWon)
        // 두 거래(7억·7억 1,000만원)가 한 표본으로 합쳐졌다 — 마지막 7억 1,000만원이 3% 안이라 그대로 기준가
        assertEquals(710_000_000L, alert.baseWon)
        assertEquals(2, alert.sampleCount)
        assertEquals(DealMode.QUOTE, alert.mode)
    }

    @Test
    fun `검색 키가 없으면 데이터에 급락이 있어도 후보를 만들지 않는다`() {
        val trades = mapOf(
            "28275:202608" to listOf(record("청라자이", 84.97, 64_000, "2026-08-10")),
            "28275:202609" to listOf(record("청라자이", 84.97, 63_200, "2026-09-28")),
            "28275:202612" to listOf(record("청라자이", 84.97, 60_000, "2026-12-02"))
        )
        val result = DealScanner(FakeTrades(trades), EmptyBlogSource, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertTrue(result.needsQuoteKey)
        assertTrue(result.alerts.isEmpty())
        assertEquals(0, result.dropCount)
        assertEquals(DealScanner.QUOTE_KEY_GUIDE, result.message.substringBefore(" · "))
    }

    @Test
    fun `검색 키가 있어도 급락 옵션이 꺼져 있으면 급락 카드를 섞지 않는다`() {
        val trades = mapOf(
            "28275:202608" to listOf(record("청라자이", 84.97, 64_000, "2026-08-10")),
            "28275:202609" to listOf(record("청라자이", 84.97, 63_200, "2026-09-28")),
            "28275:202612" to listOf(record("청라자이", 84.97, 60_000, "2026-12-02"))
        )
        val blogs = FakeBlogs(
            mapOf(
                // 호가 글이 전혀 없어도 급락 카드가 올라오면 안 된다
                "청라동 청라자이 급매 부동산" to emptyList(),
                "청라동 청라자이 실거주 후기" to emptyList()
            )
        )
        val result = DealScanner(FakeTrades(trades), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertTrue(result.quoteMode)
        assertTrue(result.alerts.isEmpty())
        assertEquals(0, result.dropCount)

        // 옵션을 켜면 같은 데이터에서 급락 카드가 나온다(고급 설정)
        val advanced = DealScanner(FakeTrades(trades), blogs, today, includeTradeDrops = true)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertEquals(1, advanced.dropCount)
        assertEquals(DealMode.TRADE_DROP, advanced.alerts.first().mode)
    }

    @Test
    fun `호가 급매만 급매 후보로 나오고 안경 JSON 으로도 그대로 간다`() {
        val trades = mapOf(
            "28275:202611" to listOf(
                record("청라자이", 84.97, 100_000, "2026-11-18"),
                record("청라자이", 59.93, 70_000, "2026-11-10")
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "청라동 청라자이 급매 부동산" to listOf(snippet("청라자이 34평 급매", "34평 9억 2,000만원 급매입니다")),
                "청라동 청라자이 실거주 후기" to listOf(snippet("청라자이 실거주 후기", "역 5분 조용합니다. 주차 넉넉해요."))
            )
        )
        val result = DealScanner(FakeTrades(trades), blogs, today).scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(DealMode.QUOTE, alert.mode)
        assertEquals("매물", alert.priceLabel())
        assertEquals(920_000_000L, alert.askingWon)
        assertEquals(1_000_000_000L, alert.baseWon)
        assertEquals(8.0, alert.diffPct, 0.05)
        assertEquals("인천 서해구 청라동", alert.location)
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals(DealMode.QUOTE, decoded.mode)
        assertFalse(decoded.isDrop)
        assertEquals(alert.baseWon, decoded.baseWon)
    }
}
