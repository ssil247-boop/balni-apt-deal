package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.7 — **전세·보증금·대출 금액을 매매 호가로 읽지 않는다**.
 *
 * 성실님 신고: 「넌 3억대 매물 급매라는데 네이버부동산 접속해서 보면 10억대잖아」.
 * 10억대 단지 글에 `전세 3억`·`대출 2억` 이 같이 적혀 있고, 예전 파서가 그 3억을
 * 매물 호가로 집어 70% 급매인 것처럼 보여 주던 문제다.
 */
class PriceContextTest {

    private fun won(억: Long) = 억 * 100_000_000L

    private fun prices(text: String) = NaverBlogParser.extractPrices(text).map { it.priceWon }

    // ── 1. 전세·대출 등은 빠지고 매매가만 남는다 ─────────────────────────

    @Test
    fun `매매 10억 글의 전세 3억 대출 2억은 호가로 읽지 않는다`() {
        val text = "청라동 두산 59㎡ 10억 매매 / 전세 3억 / 대출 2억 있습니다"
        assertEquals(listOf(won(10)), prices(text))
    }

    @Test
    fun `매매가와 전세가가 한꺼번에 적혀도 매매가만 남는다`() {
        val text = "두산 25평 매매 8억 5,000만원 (전세 4억) 급매"
        assertEquals(listOf(850_000_000L), prices(text))
    }

    @Test
    fun `비매매 낱말이 붙은 금액은 모두 빠진다`() {
        val cases = mapOf(
            "전세 3억" to "전세 3억으로 나왔습니다",
            "반전세 3억" to "반전세 3억 5,000에 들어왔어요",
            "월세 3억" to "월세 3억 보증금 별도",
            "보증금 3억" to "보증금 3억에 월세 100만원",
            "보증 3억" to "보증 3억 잡혀 있습니다",
            "대출 2억" to "대출 2억 있는 매물",
            "융자 2억" to "융자 2억 있는 매물",
            "실투자 2억" to "실투자 2억이면 살 만합니다",
            "투자금 2억" to "투자금 2억 들어갑니다",
            "계약금 1억" to "계약금 1억에 잔금 9억",
            "중도금 2억" to "중도금 2억 납부했습니다",
            "관리비 1억" to "관리비 1억 예상",
            "분양권프리미엄 2억" to "분양권프리미엄 2억 붙었습니다"
        )
        for ((label, text) in cases) {
            assertTrue("$label 은 매매 호가가 아니다: $text", prices(text).isEmpty())
        }
    }

    @Test
    fun `낱말 뒤에 다른 금액이 있으면 그 낱말은 앞 금액의 것이다`() {
        // '대출 2억' 뒤에 나온 10억이 매매가다
        assertEquals(listOf(won(10)), prices("대출 2억 끼고 10억"))
        assertEquals(listOf(won(10)), prices("보증금 3억 / 월세 80 / 나머지 10억 매매"))
    }

    // ── 2. 매매가로 읽어야 하는 것은 그대로 남는다 ─────────────────────────

    @Test
    fun `급매 매매 시세가 붙은 금액은 남는다`() {
        assertEquals(listOf(won(8)), prices("급매 8억 나왔습니다"))
        assertEquals(listOf(won(9)), prices("시세 9억 대비 급매"))
        assertEquals(listOf(won(7)), prices("호가 7억에서 조정 가능"))
        assertEquals(listOf(won(10)), prices("매매가 10억"))
    }

    @Test
    fun `전세가 먼저 나온 글에서도 뒤의 매매가는 읽는다`() {
        // 더 가까운 낱말이 '매매' 이므로 매매가로 본다
        assertEquals(listOf(won(8)), prices("전세 4억 매매 8억"))
    }

    @Test
    fun `낱말이 없는 맨 금액은 예전처럼 호가로 읽는다`() {
        assertEquals(listOf(won(9)), prices("두산 25평 9억"))
    }

    // ── 3. 스캔이 쓰는 경로(글 → 이 평형 호가)에서도 같다 ──────────────────

    @Test
    fun `평형별 호가 추출에서도 전세는 빠진다`() {
        val snippets = listOf(
            BlogSnippet(
                title = "청라동 두산 59㎡ 매매 10억 / 전세 3억",
                description = "59㎡ 10억 매매, 전세 3억, 대출 2억. 급매 아닙니다."
            )
        )
        val prices = NaverBlogParser.pricesForArea(snippets, 59.94, 25)!!
        assertEquals(listOf(won(10)), prices)
        assertEquals(won(10), NaverBlogParser.lowestMentionedPrice(snippets))
        assertFalse(prices.contains(won(3)))
        assertFalse(prices.contains(won(2)))
    }

    @Test
    fun `여러 글이 섞여도 전세 글만 있는 경우 호가가 없다`() {
        val snippets = listOf(
            BlogSnippet(title = "두산 59㎡ 전세 3억", description = "전세 3억 5,000에 나왔습니다"),
            BlogSnippet(title = "두산 전세 알아보기", description = "보증금 3억 / 월세 80")
        )
        assertTrue(NaverBlogParser.pricesForArea(snippets, 59.94, 25)!!.isEmpty())
        assertEquals(null, NaverBlogParser.lowestMentionedPrice(snippets))
    }

    @Test
    fun `괄호 뒤 전세가는 앞 매매가의 문맥에 영향이 없다`() {
        val said = NaverBlogParser.isNonSaleAmount("매매 8억 5,000 (전세 4억)", 3)
        val jeonse = NaverBlogParser.isNonSaleAmount("매매 8억 5,000 (전세 4억)", 16)
        assertFalse(said)
        assertTrue(jeonse)
    }
}
