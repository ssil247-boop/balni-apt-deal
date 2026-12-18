package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.14 — **시장 동향 글 · 두리뭉실한 가격대 글 차단 (스캔 끝까지)**.
 *
 * 성실님 제보 스크린샷: `이지영공인중개사사무소` —
 *   「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」 (2026.12.03)
 * 같은 글이 스캔 결과에 섞여 `6억대` 같은 금액이 매물 호가로 올라오지 않는지
 * 검색 → 파싱 → 필터 → 카드 → 안경 JSON 왕복까지 확인한다.
 */
class V114TrendScanTest {

    private val today = LocalDate.parse("2026-12-18")
    private val geomdan = RegionCatalog.find("28290")!!      // 인천 검단구

    private fun record(name: String, manWon: Long, date: String, area: Double = 84.97) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        floor = 8,
        umdNm = "당하동",
        dealingGbn = "중개거래"
    )

    /** 기준가 — 호반써밋1차 8억 6,000만원 */
    private fun trades() = mapOf(
        "28290:202612" to listOf(record("호반써밋1차", 86_000, "2026-12-05")),
        "28290:202611" to listOf(record("호반써밋1차", 86_000, "2026-11-12"))
    )

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(
        private val blogData: Map<String, List<BlogSnippet>> = emptyMap(),
        private val webData: Map<String, List<BlogSnippet>> = emptyMap()
    ) : BlogSource {
        val blogQueries = ArrayList<String>()
        val webQueries = ArrayList<String>()
        override fun blog(query: String, display: Int): List<BlogSnippet> {
            blogQueries.add(query)
            return blogData[query] ?: emptyList()
        }

        override fun web(query: String, display: Int): List<BlogSnippet> {
            webQueries.add(query)
            return webData[query] ?: emptyList()
        }

        override fun image(query: String): String = ""
    }

    private val quoteKey = "당하동 호반써밋1차 급매 부동산"

    private fun snippet(
        title: String,
        desc: String = "",
        blogger: String = "다드림부동산",
        postDate: String = "20261216",
        link: String = "https://blog.naver.com/balni/1"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    /** 스크린샷 그대로의 시장 동향 글 — 공인중개사가 썼지만 매물 글이 아니다 */
    private val screenshotTrendPost = snippet(
        title = "삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향",
        desc = "안녕하세요. 삼송동 아파트와 부동산 거래를 꼼꼼하게 안내해 드리는 이지영 공인중개사입니다. " +
            "최근 실거래 자료를 바탕으로 삼송동의 분양권과 매매, 전월세 시장 동향을 정리했습니다. " +
            "국민평형 34평 아파트는 6억대·6억원대, 6억 초중반, 6억 5천대, 6~7억 시세를 보입니다.",
        blogger = "이지영공인중개사사무소",
        postDate = "20261203",
        link = "https://blog.naver.com/leejy/223456789012"
    )

    /** 실제 단일 매물 — ♣호반 다드림부동산, 34A 7.2억 급매 */
    private val realListing = snippet(
        title = "호반써밋1차 34A 정남향 인기동 7.2억 급매!",
        desc = "3층 매매 급매입니다. 문의는 ♣호반 다드림부동산 으로 주세요.",
        blogger = "♣호반 다드림부동산",
        postDate = "20261216",
        link = "https://blog.naver.com/dadream/223456789012"
    )

    // ── 1. 동향 글·가격대 글을 섞어도 확정 호가 단일 매물만 후보가 된다 ──

    @Test
    fun `시장 동향 글과 6억대 가격대 글은 제외하고 7점2억 단일 매물만 후보로 남는다`() {
        val decoys = listOf(
            screenshotTrendPost,
            snippet(
                title = "호반써밋1차 34A 정남향 6억대 급매",
                desc = "3층 매매 급매입니다. 6억대 매물 문의 주세요.",
                link = "https://blog.naver.com/decoy/1"
            ),
            snippet(
                title = "호반써밋1차 34A 6억 5천대 매매",
                desc = "3층 매매 급매입니다. 6억 5천대입니다.",
                link = "https://blog.naver.com/decoy/2"
            ),
            snippet(
                title = "호반써밋1차 34A 6억 초중반 급매",
                desc = "3층 매매 급매입니다. 6억 초중반 매물.",
                link = "https://blog.naver.com/decoy/3"
            ),
            snippet(
                title = "호반써밋1차 34A 6~7억 급매",
                desc = "3층 매매 급매입니다. 6~7억 매물.",
                link = "https://blog.naver.com/decoy/4"
            ),
            // 시장 동향 + 확정 호가처럼 보이는 숫자가 함께 있어도 동향 글이면 제외
            snippet(
                title = "호반써밋1차 34A 매매·전월세 시장 동향 브리핑",
                desc = "3층 매매 급매입니다. 호반써밋1차 34A 급매 6억 8,000만원. 시장 동향 브리핑입니다.",
                blogger = "이지영공인중개사사무소",
                postDate = "20261203",
                link = "https://blog.naver.com/decoy/5"
            )
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to decoys + realListing))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue("스캔 실패: ${result.message}", result.ok)
        assertEquals("동향·가격대 글 중 하나가 후보로 섞였다: ${result.alerts.map { it.askingWon }}", 1, result.alerts.size)

        val alert = result.alerts.first()
        assertEquals("호반써밋1차", alert.aptName)
        assertEquals(720_000_000L, alert.askingWon)
        assertEquals(860_000_000L, alert.baseWon)
        assertEquals(16.3, alert.diffPct, 0.05)
        assertEquals("다드림부동산", alert.agency)
        assertEquals("https://blog.naver.com/dadream/223456789012", alert.sourceUrl)
        assertEquals("2026.12.16", alert.sourceDate)
        assertEquals("인천 검단구 당하동", alert.location)
        assertTrue(DealCardTexts.source(alert).startsWith("다드림부동산 작성 · 출처 글 2026.12.16 작성"))

        // 카드의 금액이 시장 동향 글의 6억대(600,000,000원)로 바뀌지 않는다
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals(720_000_000L, decoded.askingWon)
        assertEquals("다드림부동산", decoded.agency)
        assertEquals(alert.sourceLine(), decoded.sourceLine())

        // 결과줄에 제외 통계가 남는다 — 동향 글은 실거래·모음 글로, 가격대 글은 단일 매물 아님으로
        assertTrue("제외 통계 없음: ${result.message}", result.message.contains("실거래·급매 모음 글"))
        assertTrue("제외 통계 없음: ${result.message}", result.message.contains("단일 매물 글 아님"))
        assertEquals(0, result.dropCount)
    }

    // ── 2. 동향·가격대 글뿐이면 후보가 하나도 없다 ────────────────────

    @Test
    fun `시장 동향 글과 6억대 글만 있으면 후보가 하나도 나오지 않는다`() {
        val decoys = listOf(
            screenshotTrendPost,
            snippet(
                title = "호반써밋1차 34A 정남향 6억대 급매",
                desc = "3층 매매 급매입니다. 6억대 매물 문의 주세요.",
                link = "https://blog.naver.com/decoy/1"
            ),
            snippet(
                title = "호반써밋1차 34A 6억원대 매매",
                desc = "3층 매매 급매입니다. 6억원대입니다.",
                link = "https://blog.naver.com/decoy/2"
            ),
            snippet(
                title = "호반써밋1차 34A 6억 초반 매매",
                desc = "3층 매매 급매입니다. 6억 초반 매물.",
                link = "https://blog.naver.com/decoy/3"
            ),
            snippet(
                title = "호반써밋1차 34A 6억 후반 매매",
                desc = "3층 매매 급매입니다. 6억 후반 매물.",
                link = "https://blog.naver.com/decoy/4"
            ),
            snippet(
                title = "호반써밋1차 34A 6억대 초반 매매",
                desc = "3층 매매 급매입니다. 6억대 초반 매물.",
                link = "https://blog.naver.com/decoy/5"
            )
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to decoys))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertTrue("동향·가격대 글에서 후보가 만들어졌다: ${result.alerts.map { it.askingWon }}", result.alerts.isEmpty())
        assertEquals(0, result.quoteCount)
        assertTrue("후보 없음 안내가 아니다: ${result.message}", result.message.contains("공인중개사·직거래 단일 매매 글이 없습니다"))
    }

    // ── 3. 확정 호가 6억 5,000만원 표기는 정상 후보로 남는다 ────────────

    @Test
    fun `확정 호가 6억 5,000만원 단일 매물은 가격대 차단에 걸리지 않고 후보가 된다`() {
        // 기준가 8억 6,000만원 대비 6억 5,000만원 = 24.4% 낮음 (25% 미만)
        val real = snippet(
            title = "호반써밋1차 34A 정남향 인기동 6억 5,000만원 급매!",
            desc = "3층 매매 급매입니다. 문의는 ♣호반 다드림부동산 으로 주세요.",
            blogger = "♣호반 다드림부동산",
            link = "https://blog.naver.com/dadream/223456789999"
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to listOf(screenshotTrendPost, real)))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(650_000_000L, alert.askingWon)
        assertEquals("https://blog.naver.com/dadream/223456789999", alert.sourceUrl)
        // 가격대 표현은 이 글에서도 호가로 읽히지 않는다
        assertTrue(NaverBlogParser.vaguePriceSpans(real.text).isEmpty())
        assertFalse(alert.askingWon == 600_000_000L)
    }

    // ── 4. 스크린샷 원문은 파서·필터 어느 쪽에서도 호가가 되지 않는다 ─────

    @Test
    fun `스크린샷의 시장 동향 글 원문은 호가가 하나도 파싱되지 않는다`() {
        assertTrue(NaverBlogParser.priceSpans(screenshotTrendPost.text).isEmpty())
        assertTrue(NaverBlogParser.extractPrices(screenshotTrendPost.text).isEmpty())
        assertTrue(NaverBlogParser.vaguePriceSpans(screenshotTrendPost.text).isNotEmpty())
        // 같은 문장에서 확정 호가만 남는다
        assertEquals(
            listOf(720_000_000L),
            NaverBlogParser.extractPrices(screenshotTrendPost.text + " 단, 실제 급매는 34A 7.2억입니다.")
                .map { it.priceWon }
        )
    }
}
