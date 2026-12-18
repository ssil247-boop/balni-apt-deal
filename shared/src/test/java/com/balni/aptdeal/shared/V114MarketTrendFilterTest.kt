package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.parse.AgencyListingFilter
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.14 — **시장 동향·시황 브리핑 글 · 두리뭉실한 가격대(6억대·6억 초중반·6~7억) 차단**.
 *
 * 성실님 제보: 「부동산앱 매물검색시 블로그 등 부동산 동향으로 두리뭉실 6억대 이런글은 제외해」.
 * 실제 스크린샷 사례: `이지영공인중개사사무소` —
 *   「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」
 * 공인중개사가 쓴 글이라도 시장 동향·시황 글이면 즉시 제외하고,
 * `6억대`·`6억원대`·`6억 5천대`·`6억 초반/중반/후반/초중반`·`6억~7억`·`6~7억` 은
 * 단일 매물 호가로 절대 파싱/채택하지 않는다. `6억 5,000만원`·`7.2억` 같은 확정 호가는 그대로 통과한다.
 */
class V114MarketTrendFilterTest {

    private fun snippet(
        title: String,
        desc: String = "",
        blogger: String = "이지영공인중개사사무소",
        postDate: String = "20261203",
        link: String = "https://blog.naver.com/leejy/223456789"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    /** 실제 스크린샷의 글 — 제목에 `시장 동향`, 본문에 `6억대`·`6억원대`·`6억 초중반`·`6~7억`·`최근 실거래 자료` */
    private val screenshotPost = snippet(
        title = "삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향",
        desc = "안녕하세요. 삼송동 아파트와 부동산 거래를 꼼꼼하게 안내해 드리는 이지영 공인중개사입니다. " +
            "최근 실거래 자료를 바탕으로 삼송동의 분양권과 매매, 전월세 시장 동향을 정리했습니다. " +
            "국민평형 34평 아파트는 6억대·6억원대, 6억 초중반, 6억 5천대, 6~7억 시세를 보입니다.",
        link = "https://blog.naver.com/leejy/223456789012"
    )

    // ── 1. 실제 스크린샷 사례 — 공인중개사가 써도 동향 글은 즉시 제외 ──

    @Test
    fun `스크린샷의 이지영공인중개사사무소 시장 동향 글은 공인중개사 글이라도 제외한다`() {
        // 작성자는 분명히 공인중개사사무소로 인식된다
        assertEquals("이지영공인중개사사무소", AgencyListingFilter.agencyOf(screenshotPost))
        assertTrue(AgencyListingFilter.isAgencyAuthor("이지영공인중개사사무소"))

        // 그래도 시장 동향 글은 과거 실거래·시세 정리 글(HISTORY)로 즉시 탈락
        assertEquals(
            AgencyListingFilter.Reason.HISTORY,
            AgencyListingFilter.checkSingleSalePost(screenshotPost, "삼송동부동산")
        )
        assertFalse(AgencyListingFilter.isSingleSalePost(screenshotPost, "삼송동부동산"))

        val verdict = AgencyListingFilter.verifyPrice(
            snippet = screenshotPost,
            aptName = "삼송동부동산",
            excluUseAr = 84.97,
            pyeong = 35,
            askingWon = 600_000_000L,
            strict = true
        )
        assertFalse("시장 동향 글이 verifyPrice 를 통과했다", verdict.ok)
        assertEquals(AgencyListingFilter.Reason.HISTORY, verdict.reason)

        // 동향 글 본문의 6억대·6억원대·6억 초중반·6~7억은 애초에 호가로 파싱되지 않는다
        assertTrue(NaverBlogParser.priceSpans(screenshotPost.text).isEmpty())
        assertTrue(NaverBlogParser.extractPrices(screenshotPost.text).isEmpty())
    }

    // ── 2. 동향·시황·브리핑 표현은 HISTORIC/STRICT 양쪽에서 차단 ────

    @Test
    fun `시장 동향 시황 브리핑 표현이 하나라도 있으면 중개소 급매 글도 탈락한다`() {
        val trendPhrases = listOf(
            "시장 동향", "시장동향", "부동산 동향", "부동산동향", "거래 동향", "거래동향", "매매 동향",
            "전월세 동향", "전월세 시장", "전월세시장", "아파트 동향",
            "시장 흐름", "시장흐름", "월간 동향", "주간 동향", "최근 실거래 자료",
            "시장 브리핑", "부동산 브리핑", "시황", "동향"
        )
        for (phrase in trendPhrases) {
            val s = snippet(
                title = "삼송자이 34A 정남향 7.2억 급매 — $phrase",
                desc = "3층 매매 급매입니다. 문의 주세요.",
                blogger = "삼송대박공인중개사사무소",
                link = "https://blog.naver.com/ss/1"
            )
            assertEquals(
                "동향 표현이 통과됨: '$phrase'",
                AgencyListingFilter.Reason.HISTORY,
                AgencyListingFilter.checkSingleSalePost(s, "삼송자이")
            )
            assertFalse("동향 글인데 isSingleSalePost 가 true: '$phrase'", AgencyListingFilter.isSingleSalePost(s, "삼송자이"))
            val v = AgencyListingFilter.verifyPrice(s, "삼송자이", 84.97, 35, 720_000_000L, strict = false)
            assertFalse("동향 글이 verifyPrice 를 통과: '$phrase'", v.ok)
            assertEquals("동향 글의 탈락 사유: '$phrase'", AgencyListingFilter.Reason.HISTORY, v.reason)
        }
    }

    @Test
    fun `동향 표현이 없는 같은 중개소 단일 매물 글은 그대로 통과한다`() {
        val real = snippet(
            title = "삼송자이 34A 정남향 인기동 7.2억 급매",
            desc = "3층 매매 급매입니다. 문의 주세요.",
            blogger = "삼송대박공인중개사사무소",
            link = "https://blog.naver.com/ss/2"
        )
        assertTrue(AgencyListingFilter.isSingleSalePost(real, "삼송자이"))
        val v = AgencyListingFilter.verifyPrice(real, "삼송자이", 84.97, 35, 720_000_000L, strict = true)
        assertTrue("정상 중개소 급매 글이 막혔다: ${v.reason}", v.ok)
        assertEquals("삼송대박공인중개사사무소", v.agency)
    }

    // ── 3. 두리뭉실한 가격대·범위 표현은 파싱 자체를 막는다 ────────────

    @Test
    fun `6억대 6억원대 6억 5천대 6억 초중반 6~7억 같은 가격대 표현은 호가로 파싱하지 않는다`() {
        val vagueTexts = listOf(
            "6억대", "6억원대", "6억 5천대", "6억 초반", "6억 중반", "6억 후반", "6억 초중반",
            "6억대 초반", "6억~7억", "6~7억", "6억-7억", "6억 - 7억",
            "6,000만원대", "6천만원대"
        )
        for (t in vagueTexts) {
            assertTrue(
                "가격대 표현이 호가로 파싱됨: '$t' → ${NaverBlogParser.extractPrices(t)}",
                NaverBlogParser.extractPrices(t).isEmpty()
            )
            assertTrue("priceSpans 에 남음: '$t'", NaverBlogParser.priceSpans(t).isEmpty())
        }
        // `6천만원대` 는 금액 자체가 읽히지 않고, 나머지는 '가격대·범위'로 분류된다
        for (t in vagueTexts - "6천만원대") {
            assertTrue("가격대·범위로 분류되지 않음: '$t'", NaverBlogParser.vaguePriceSpans(t).isNotEmpty())
        }
    }

    @Test
    fun `실제 단일 매물 확정 호가 6억 5천만원과 7점2억은 정상 파싱된다`() {
        assertEquals(listOf(650_000_000L), NaverBlogParser.extractPrices("6억 5,000만원").map { it.priceWon })
        assertEquals(listOf(650_000_000L), NaverBlogParser.extractPrices("6억 5천만원").map { it.priceWon })
        assertEquals(listOf(720_000_000L), NaverBlogParser.extractPrices("7.2억").map { it.priceWon })
        assertEquals(listOf(850_000_000L), NaverBlogParser.extractPrices("8억 5,000만원").map { it.priceWon })
        assertTrue(NaverBlogParser.vaguePriceSpans("6억 5,000만원").isEmpty())
        assertTrue(NaverBlogParser.vaguePriceSpans("7.2억").isEmpty())
        // `대비`·`대출` 처럼 '대'로 시작하는 다른 낱말은 가격대가 아니다
        assertTrue(NaverBlogParser.vaguePriceSpans("8억 대비 6억").isEmpty())
        assertEquals(listOf(800_000_000L, 600_000_000L), NaverBlogParser.extractPrices("8억 대비 6억").map { it.priceWon })
        assertEquals(listOf(650_000_000L), NaverBlogParser.extractPrices("6억 5,000만원 대비").map { it.priceWon })
        assertTrue(NaverBlogParser.vaguePriceSpans("6억 대출").isEmpty())
    }

    @Test
    fun `시세 7억대라는 말이 있어도 확정 급매 호가 6억 5천만원은 호가로 남는다`() {
        val text = "삼송자이 34평 시세 7억대인데 급매 6억 5,000만원"
        assertEquals(listOf(650_000_000L), NaverBlogParser.extractPrices(text).map { it.priceWon })
        assertEquals(listOf(650_000_000L), AgencyListingFilter.listingPrices(text))
        // 가격대 표현만 있는 글은 새 호가 사유(VAGUE_PRICE)로 탈락한다
        assertEquals(
            AgencyListingFilter.Reason.VAGUE_PRICE,
            AgencyListingFilter.checkSingleSalePost(
                snippet(
                    title = "삼송자이 34A 정남향 6억대 급매",
                    desc = "3층 매매 급매입니다. 6억대 매물 문의 주세요.",
                    link = "https://blog.naver.com/ss/3"
                ),
                "삼송자이"
            )
        )
    }

    @Test
    fun `가격대 표현별 스니펫은 단일 매물로 통과하지 못하고 verifyPrice 도 거부한다`() {
        // 표현 → 그 표현에서 (버그가 있었다면) 잘못 읽혔을 금액
        val cases = listOf(
            "6억대" to 600_000_000L,
            "6억원대" to 600_000_000L,
            "6억 5천대" to 650_000_000L,
            "6억 초반" to 600_000_000L,
            "6억 중반" to 600_000_000L,
            "6억 후반" to 600_000_000L,
            "6억 초중반" to 600_000_000L,
            "6억대 초반" to 600_000_000L,
            "6억~7억" to 700_000_000L,
            "6~7억" to 700_000_000L
        )
        for ((expr, wrongWon) in cases) {
            val s = snippet(
                title = "삼송자이 34A 정남향 7.2억 급매",
                desc = "3층 매매 급매입니다. 시세는 $expr 입니다.",
                link = "https://blog.naver.com/ss/4"
            )
            // 확정 호가 7.2억은 남고 가격대 표현은 빠진다
            assertEquals("'$expr' 이 호가로 섞였다", listOf(720_000_000L), NaverBlogParser.extractPrices(s.text).map { it.priceWon })
            // 잘못 읽혔을 금액을 호가로 넣으면 verifyPrice 가 거부한다
            val v = AgencyListingFilter.verifyPrice(
                snippet = s,
                aptName = "삼송자이",
                excluUseAr = 84.97,
                pyeong = 35,
                askingWon = wrongWon,
                strict = true
            )
            assertFalse("'$expr' 금액이 verifyPrice 를 통과했다", v.ok)
            assertEquals(AgencyListingFilter.Reason.VAGUE_PRICE, v.reason)

            // 가격대만 있는 글은 checkSingleSalePost 단계에서 탈락한다
            val onlyVague = snippet(
                title = "삼송자이 34A 정남향 $expr",
                desc = "3층 매매 문의 주세요. $expr 매물입니다.",
                link = "https://blog.naver.com/ss/5"
            )
            assertEquals(
                "가격대만 있는 글이 단일 매물로 통과: '$expr'",
                AgencyListingFilter.Reason.VAGUE_PRICE,
                AgencyListingFilter.checkSingleSalePost(onlyVague, "삼송자이")
            )
        }
    }

    // ── 4. 캐시 형식 7 → 8 ─────────────────────────────────────────

    @Test
    fun `캐시 형식을 8로 올려 v1_13 이하 동향 오탐 카드를 자동으로 정리한다`() {
        assertEquals(8, AlertCachePolicy.FORMAT_CURRENT)
        assertEquals(8, AlertCachePolicy.FORMAT_TREND_AND_PRICE_BAND)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_AGENCY_VERIFIED, 1))
        assertFalse(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_TREND_AND_PRICE_BAND, 1))
        assertTrue(AlertCachePolicy.PURGE_NOTICE.contains("지금 한 번 스캔"))
        assertTrue(AlertCachePolicy.PURGE_NOTICE.contains("시장 동향"))
    }
}
