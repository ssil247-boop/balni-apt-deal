package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.10 — **최근 30일 실제 매물 글만 호가로 쓰고, 카드에 출처 글 링크·작성일을 붙인다.**
 *
 * 성실님 지적: 「이 매물은 어디서 찾은 거야? 네이버부동산·호갱노노에도 매물 없던데」
 *  · 30일이 지난 글·일반 홍보글("체감 유동성")의 숫자는 호가에서 뺀다
 *  · 후보를 만든 그 글의 주소·작성일을 `sourceUrl`/`sourceDate` 로 남겨 카드에서 바로 연다
 */
class V110QuoteSourceTest {

    private val today = LocalDate.parse("2026-12-17")
    private val seohae = RegionCatalog.find("28275")!!      // 인천 서해구

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>>) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> = data[query] ?: emptyList()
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

    private fun snippet(
        title: String,
        desc: String = "",
        postDate: String = "20261210",
        link: String = "https://blog.naver.com/balni/1"
    ) = BlogSnippet(title = title, description = desc, blogger = "청라대박부동산", postDate = postDate, link = link)

    /** 청라자이 84.97㎡ 최근 거래 10억 — 기준가 10억 */
    private fun trades() = mapOf(
        "28275:202611" to listOf(record("청라자이", 84.97, 100_000, "2026-11-18"))
    )

    private fun blogs(posts: List<BlogSnippet>) = FakeBlogs(
        mapOf(
            "청라동 청라자이 급매 부동산" to posts,
            "청라동 청라자이 실거주 후기" to listOf(
                snippet("청라자이 실거주 후기", "역 5분 조용합니다. 주차 넉넉해요.", "20261201", "https://blog.naver.com/review/1")
            )
        )
    )

    @Test
    fun `30일이 지난 글의 호가는 후보로 만들지 않는다`() {
        val old = snippet("청라자이 34평 급매 8억원", "문의 주세요", postDate = "20261001")
        val result = DealScanner(FakeTrades(trades()), blogs(listOf(old)), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertTrue("30일 지난 글로 후보가 나왔다: ${result.alerts.map { it.askingWon }}", result.alerts.isEmpty())
        assertTrue(result.message.contains("급매물이 없습니다"))
    }

    @Test
    fun `체감 유동성 홍보글의 2억은 호가가 아니다`() {
        val promo = snippet(
            title = "경기 광주시 매산동 오포대성 매물 2억원",
            desc = "빠르며 실거주·임대 모두에서 체감 유동성을 제공합니다",
            postDate = "20261216",
            link = "https://blog.naver.com/promo/2"
        )
        val result = DealScanner(FakeTrades(trades()), blogs(listOf(promo)), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertTrue("홍보글 숫자로 후보가 나옴", result.alerts.isEmpty())
        assertTrue(result.alerts.none { it.askingWon == 200_000_000L })
    }

    @Test
    fun `홍보글과 최근 매물 글이 섞이면 매물 글의 호가만 쓴다`() {
        val promo = snippet(
            "경기 광주시 매산동 오포대성 매물 2억원",
            "체감 유동성을 제공합니다",
            "20261216",
            "https://blog.naver.com/promo/2"
        )
        val real = snippet("청라자이 34평 급매 9억원", "문의·연락 주세요", "20261215", "https://blog.naver.com/real/9")
        val result = DealScanner(FakeTrades(trades()), blogs(listOf(promo, real)), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(900_000_000L, alert.askingWon)
        assertNotEquals(200_000_000L, alert.askingWon)
        assertEquals("https://blog.naver.com/real/9", alert.sourceUrl)
        assertEquals("2026.12.15", alert.sourceDate)
    }

    @Test
    fun `최근 30일 실제 매물 글은 통과하고 출처 링크와 작성일이 카드에 붙는다`() {
        val real = snippet("청라자이 34평 급매 9억 2,000만원", "문의 주세요", "20261210", "https://blog.naver.com/real/920")
        val result = DealScanner(FakeTrades(trades()), blogs(listOf(real)), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(DealMode.QUOTE, alert.mode)
        assertEquals(920_000_000L, alert.askingWon)
        assertEquals("https://blog.naver.com/real/920", alert.sourceUrl)
        assertEquals("2026.12.10", alert.sourceDate)
        // 카드 출처 줄 — 작성 중개소 + 작성일이 YYYY.MM.DD 로 보인다 (v1.12: 중개소 이름이 앞에 붙는다)
        assertEquals("청라대박부동산 작성 · 출처 글 2026.12.10 작성", DealCardTexts.source(alert))
        assertTrue(DealCardTexts.lines(alert).contains("청라대박부동산 작성 · 출처 글 2026.12.10 작성"))
        // 원문 주소도 중개소도 없으면 출처 줄을 만들지 않는다(예전 캐시·급락 카드)
        assertEquals("", DealCardTexts.source(alert.copy(sourceUrl = "", agency = "")))
        // 중개소만 있고 원문 주소가 없으면 중개소 이름만 보여 준다
        assertEquals("청라대박부동산 작성", DealCardTexts.source(alert.copy(sourceUrl = "")))
    }

    @Test
    fun `출처 링크와 작성일이 안경 JSON 왕복에도 그대로 남는다`() {
        val real = snippet("청라자이 34평 급매 9억 2,000만원", "문의 주세요", "20261210", "https://blog.naver.com/real/920")
        val alert = DealScanner(FakeTrades(trades()), blogs(listOf(real)), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0).alerts.first()

        val line = DealCodec.encodeDeal(alert)
        assertTrue(line.contains("\"src\":\"https://blog.naver.com/real/920\""))
        assertTrue(line.contains("\"srcDate\":\"2026.12.10\""))
        val decoded = DealCodec.decodeDeal(line)!!
        assertEquals(alert.sourceUrl, decoded.sourceUrl)
        assertEquals(alert.sourceDate, decoded.sourceDate)
        assertEquals(alert.sourceLine(), decoded.sourceLine())
    }

    @Test
    fun `출처 없는 예전 캐시는 형식 8 로 한 번 비운다`() {
        assertEquals(8, AlertCachePolicy.FORMAT_CURRENT)
        assertTrue(AlertCachePolicy.shouldPurge(7, 3))
        assertTrue(AlertCachePolicy.shouldPurge(6, 3))
        assertTrue(AlertCachePolicy.shouldPurge(5, 3))
        assertFalse(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_CURRENT, 3))
        // 형식 5 캐시(출처 없음)는 남은 알림이 있으면 비운다
        val legacy = DealAlert.sample()
        assertEquals("", legacy.sourceUrl)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_QUOTE_ONLY, 1))
    }

    @Test
    fun `검색 API 는 네이버·카카오 모두 최신순으로 부른다`() {
        assertEquals(
            true,
            ApiClients.naverBlogUrl("청라자이 급매", 10).contains("sort=date")
        )
        assertEquals(
            true,
            ApiClients.kakaoBlogUrl("청라자이 급매", 10).contains("sort=recency")
        )
        assertEquals(
            true,
            ApiClients.kakaoWebUrl("청라자이 급매", 5).contains("sort=recency")
        )
        // 정확도순으로 되돌아가지 않는다
        assertFalse(ApiClients.naverBlogUrl("청라자이", 10).contains("sort=sim"))
        assertFalse(ApiClients.kakaoBlogUrl("청라자이", 10).contains("sort=accuracy"))
        assertFalse(ApiClients.kakaoWebUrl("청라자이", 5).contains("sort=accuracy"))
    }
}
