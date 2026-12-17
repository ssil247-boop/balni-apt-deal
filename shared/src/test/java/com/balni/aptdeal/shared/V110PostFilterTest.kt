package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.10 — **최근 글·실제 매물 글만 호가로 인정한다.**
 *
 * 성실님 지적: 「경기 광주시 매산동 오포대성 · 매물 2억원 · "빠르며 실거주·임대 모두에서 '체감 유동성'을 제공합니다"」
 * — 네이버부동산·호갱노노에 없는 매물이었다. 오래된 글·일반 홍보글 속 숫자를 호가로 읽은 것이 원인이었다.
 */
class V110PostFilterTest {

    private val today = LocalDate.parse("2026-12-17")

    private fun snippet(
        title: String,
        desc: String = "",
        postDate: String = "20261210",
        link: String = "https://blog.naver.com/x/1"
    ) = BlogSnippet(title = title, description = desc, postDate = postDate, link = link)

    @Test
    fun `작성일은 YYYYMMDD 만 날짜로 읽는다`() {
        assertEquals(LocalDate.parse("2026-12-10"), NaverBlogParser.parsePostDate("20261210"))
        assertNull(NaverBlogParser.parsePostDate(""))
        assertNull(NaverBlogParser.parsePostDate("2026-12-10"))
        assertNull(NaverBlogParser.parsePostDate("2026123"))
    }

    @Test
    fun `30일 이내 글만 최근 글로 본다`() {
        // 오늘 쓴 글
        assertTrue(NaverBlogParser.isRecentPost("20261217", today))
        // 어제 글
        assertTrue(NaverBlogParser.isRecentPost("20261216", today))
        // 경계 — 30일 전 글까지는 통과
        assertTrue(NaverBlogParser.isRecentPost("20261117", today))
        // 31일 전 글은 제외
        assertFalse(NaverBlogParser.isRecentPost("20261116", today))
        // 두 달 전 글은 제외
        assertFalse(NaverBlogParser.isRecentPost("20261001", today))
    }

    @Test
    fun `날짜가 없거나 미래인 글은 호가 대상이 아니다`() {
        assertFalse(NaverBlogParser.isRecentPost("", today))
        assertFalse(NaverBlogParser.isRecentPost("알수없음", today))
        assertFalse(NaverBlogParser.isRecentPost("20261218", today))
    }

    @Test
    fun `체감 유동성 같은 홍보 칼럼은 매물 글이 아니다`() {
        val promo = "경기 광주시 매산동 오포대성 매물 2억원 빠르며 실거주·임대 모두에서 체감 유동성을 제공합니다"
        assertFalse(NaverBlogParser.isListingPost(promo))
        // 성실님이 지적한 문구 그대로
        assertFalse(NaverBlogParser.isListingPost("빠르며 실거주·임대 모두에서 \"체감 유동성\"을 제공합니다"))
    }

    @Test
    fun `유동성 입지 분석 청약 전망 총정리 글은 호가에서 뺀다`() {
        val cases = listOf(
            "아파트 시장 유동성 분석 — 2026년 하반기",
            "광주시 입지 분석 3편",
            "2027년 청약 일정 총정리",
            "분양가 상한제가 시세에 미치는 영향",
            "내년 아파트 가격 전망",
            "수도권 아파트 급매 시세 총정리"
        )
        for (text in cases) {
            assertFalse("매물 글로 읽혔다: $text", NaverBlogParser.isListingPost(text))
        }
    }

    @Test
    fun `구체 단서가 없는 추상 문구만 있는 글은 뺀다`() {
        assertFalse(NaverBlogParser.isListingPost("좋은 집을 고르는 방법을 알려 드립니다"))
        assertFalse(NaverBlogParser.isListingPost(""))
    }

    @Test
    fun `최근 실제 매물 글은 통과한다`() {
        val cases = listOf(
            "매산동 오포대성 24평 6억 5,000만원 급매",
            "청라자이 34평 급매 9억 2,000만원 (문의 환영)",
            "송도더샵 3층 매물 올수리 완료, 연락 주세요",
            "수지래미안 59㎡ 매매 8억 8,000만원 공인중개"
        )
        for (text in cases) {
            assertTrue("매물 글로 보지 않았다: $text", NaverBlogParser.isListingPost(text))
        }
    }

    @Test
    fun `최근 30일 매물 글만 목록에 남는다`() {
        val snippets = listOf(
            snippet("청라자이 34평 급매 9억 2,000만원", postDate = "20261215"),
            snippet("청라자이 34평 급매 7억원", postDate = "20260901"),          // 3개월 전 글
            snippet("아파트 유동성 분석", postDate = "20261216"),                 // 칼럼
            snippet("청라자이 매물 34평 문의", postDate = "")                     // 작성일 없음
        )
        val kept = NaverBlogParser.listingSnippets(snippets, today)
        assertEquals(1, kept.size)
        assertEquals("20261215", kept.first().postDate)
    }

    @Test
    fun `호가와 그 금액을 적은 글을 함께 돌려준다`() {
        val recent = snippet(
            title = "청라자이 34평 급매 9억 2,000만원",
            desc = "문의 주세요",
            postDate = "20261215",
            link = "https://blog.naver.com/real/999"
        )
        val sources = NaverBlogParser.priceSources(listOf(recent), 84.97, 34)!!
        assertEquals(1, sources.size)
        assertEquals(920_000_000L, sources.first().priceWon)
        assertEquals("https://blog.naver.com/real/999", sources.first().snippet.link)
        // 기존 pricesForArea 도 같은 금액을 준다
        assertEquals(listOf(920_000_000L), NaverBlogParser.pricesForArea(listOf(recent), 84.97, 34))
    }
}
