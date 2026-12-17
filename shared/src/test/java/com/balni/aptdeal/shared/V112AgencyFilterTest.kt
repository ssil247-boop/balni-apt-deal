package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.parse.AgencyListingFilter
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.12 — **공인중개사가 쓴 단일 아파트 매매글만** 급매 호가로 인정한다.
 *
 * 성실님 지적: 「과거 실거래된 가격을 매물로 등록하는 문제」 + 「작성자가 ㅇㅇ부동산에서 작성한 것만」 +
 * 「10% 이상 급매는 오류일 가능성이 크니 더 확인」 + 「급매·급급매 키워드 글도 조금 더 확인」.
 */
class V112AgencyFilterTest {

    private fun snippet(
        title: String,
        desc: String = "",
        blogger: String = "청라대박부동산",
        postDate: String = "20261210",
        link: String = "https://blog.naver.com/balni/1"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    // ── ① 작성자(중개소) ──────────────────────────────────────────

    @Test
    fun `중개소 이름이 블로그명에 있는 글만 통과한다`() {
        val agencies = listOf(
            "청라대박부동산",
            "행복공인중개사사무소",
            "신화중개법인",
            "우리부동산중개",
            "김철수공인중개사",
            "인천 서해구 청라대박부동산"
        )
        for (name in agencies) {
            assertTrue("중개소로 보지 않았다: $name", AgencyListingFilter.isAgencyAuthor(name))
        }
        val notAgencies = listOf(
            "테스터", "", "부동산", "인천부동산", "네이버부동산",
            "부동산재테크", "부동산 시세분석", "부동산투자노트", "부동산칼럼",
            "공인중개사시험합격", "부동산공부방", "오늘의부동산뉴스", "청라주민",
            "부동산중개 최민수"
        )
        for (name in notAgencies) {
            assertFalse("중개소로 읽혔다: $name", AgencyListingFilter.isAgencyAuthor(name))
        }
        assertNull(AgencyListingFilter.agencyName("중개사무소"))
    }

    @Test
    fun `카드에는 중개소 이름만 보여 준다`() {
        assertEquals("청라대박부동산", AgencyListingFilter.agencyName("청라대박부동산"))
        assertEquals("대박부동산", AgencyListingFilter.agencyName("청라 대박 부동산"))
        assertEquals("청라대박부동산", AgencyListingFilter.agencyName("인천 서해구 청라대박부동산"))
        assertEquals("행복공인중개사사무소", AgencyListingFilter.agencyName("인천 행복 공인중개사사무소"))
        assertEquals("신화중개법인", AgencyListingFilter.agencyName("신화중개법인"))
    }

    @Test
    fun `블로그명이 비면 제목에서 중개소를 찾는다`() {
        val web = snippet("청라자이 34평 급매 문의 대박부동산", "3층 8억 8,000만원 매매", blogger = "")
        assertEquals("대박부동산", AgencyListingFilter.agencyOf(web))
        // 블로그명이 있는데 개인 블로거면 제목에 부동산이 있어도 중개소가 아니다
        val personal = snippet("청라자이 34평 급매 문의 대박부동산", "3층 8억 8,000만원", blogger = "청라주민")
        assertNull(AgencyListingFilter.agencyOf(personal))
    }

    // ── ② 과거 실거래·목록 글 ──────────────────────────────────────

    @Test
    fun `과거 실거래가 정리 글은 매물 글이 아니다`() {
        val cases = listOf(
            "청라자이 실거래가 총정리 2026",
            "인천 서해구 아파트 실거래 내역 정리",
            "국토부 실거래가로 본 청라자이",
            "청라자이 매매 동향 — 최근 거래 완료",
            "청라자이 시세표 59㎡ 84㎡",
            "2026년 아파트 급매 TOP 10",
            "청라동 아파트 매물 리스트"
        )
        for (title in cases) {
            val s = snippet(title, "청라자이 34평 9억")
            assertFalse("과거 실거래·목록 글로 통과했다: $title", AgencyListingFilter.isSingleSalePost(s, "청라자이"))
            assertFalse(
                "정밀 검증을 통과했다: $title",
                AgencyListingFilter.verifyPrice(s, "청라자이", 84.97, 35, 900_000_000L, strict = true).ok
            )
        }
    }

    @Test
    fun `여러 단지가 함께 나온 급매 모음 글은 탈락한다`() {
        val s = snippet(
            "인천 서해구 이번 주 급매",
            "청라자이 34평 8억 · 송도더샵 34평 7억 · 두산 25평 3억",
            blogger = "청라대박부동산"
        )
        assertEquals(listOf("송도더샵"), AgencyListingFilter.otherComplexNames(s.text, "청라자이"))
        assertFalse(AgencyListingFilter.isSingleSalePost(s, "청라자이"))
        assertEquals(
            AgencyListingFilter.Reason.MANY_COMPLEXES,
            AgencyListingFilter.verifyPrice(s, "청라자이", 84.97, 35, 800_000_000L, strict = true).reason
        )
    }

    @Test
    fun `매매 호가가 2건 나열된 글은 단일 매물 글이 아니다`() {
        val s = snippet("청라자이 급매 두 건", "34평 8억 5,000만원 급매 / 25평 6억 3,000만원 급매")
        assertFalse(AgencyListingFilter.isSingleSalePost(s, "청라자이"))
        assertEquals(
            AgencyListingFilter.Reason.MANY_PRICES,
            AgencyListingFilter.verifyPrice(s, "청라자이", 84.97, 35, 850_000_000L, strict = true).reason
        )
    }

    // ── ③ 금액 문맥 ──────────────────────────────────────────────

    @Test
    fun `실거래가 시세 전세 대출 금액은 매매 호가가 아니다`() {
        val cases = listOf(
            "청라자이 34평 실거래 10억" to 1_000_000_000L,
            "청라자이 34평 시세 10억" to 1_000_000_000L,
            "청라자이 34평 신고가 11억" to 1_100_000_000L,
            "청라자이 34평 직전가 10억 5,000만원" to 1_050_000_000L,
            "청라자이 34평 평균가 9억" to 900_000_000L
        )
        for ((text, won) in cases) {
            val s = snippet("청라자이 34평", text.substringAfter(' '))
            assertEquals(
                "매매 호가로 읽혔다: $text",
                AgencyListingFilter.PriceRole.NON_ASKING,
                AgencyListingFilter.priceRole(s.text, NaverBlogParser.priceSpans(s.text).first { it.priceWon == won })
            )
            assertFalse(
                "정밀 검증을 통과했다: $text",
                AgencyListingFilter.verifyPrice(s, "청라자이", 84.97, 35, won, strict = true).ok
            )
        }
    }

    @Test
    fun `매매 급매 호가 문맥의 금액은 호가로 읽는다`() {
        val s = snippet("청라자이 34평 급매", "3층 8억 8,000만원 매매")
        val spans = NaverBlogParser.priceSpans(s.text)
        assertEquals(1, spans.size)
        assertEquals(880_000_000L, spans.first().priceWon)
        assertEquals(AgencyListingFilter.PriceRole.ASKING, AgencyListingFilter.priceRole(s.text, spans.first()))
    }

    @Test
    fun `시세와 급매가 한 글에 있어도 급매 금액만 호가로 센다`() {
        val text = "청라자이 34평 시세 10억 · 급매 8억 6,000만원"
        assertEquals(listOf(860_000_000L), AgencyListingFilter.askingPrices(text))
        // 같은 금액이 제목·본문에 두 번 나와도 1건으로 센다
        val s = snippet("청라자이 34평 급매 8억 6,000만원", "청라자이 3층 급매 8억 6,000만원 매매")
        assertTrue(AgencyListingFilter.isSingleSalePost(s, "청라자이"))
        assertTrue(AgencyListingFilter.verifyPrice(s, "청라자이", 84.97, 35, 860_000_000L, strict = true).ok)
    }

    // ── ④ 급매·급급매 키워드 ──────────────────────────────────────

    @Test
    fun `급매와 급급매 키워드를 구분해 찾는다`() {
        assertEquals("급급매", AgencyListingFilter.urgentKeyword("청라자이 급급매 8억"))
        assertEquals("급매", AgencyListingFilter.urgentKeyword("청라자이 급매 8억"))
        assertEquals("", AgencyListingFilter.urgentKeyword("청라자이 8억 매매"))
        assertTrue(AgencyListingFilter.hasUrgentKeyword("급급매 매물"))
        assertFalse(AgencyListingFilter.hasUrgentKeyword("청라자이 34평 8억"))
    }

    @Test
    fun `급매 모음 리스트 추천 글은 낚시성 글로 본다`() {
        val baits = listOf(
            "전국 급매 모음",
            "급매 리스트 공유합니다",
            "이번 주 급매 추천 단지",
            "급급매 리스트",
            "급매만 모은 자료",
            "급매 총집합"
        )
        for (text in baits) {
            assertTrue("낚시성 글로 보지 않았다: $text", AgencyListingFilter.isUrgentBaitPost(text))
        }
        // 실제 매물 글은 낚시성 글이 아니다
        assertFalse(AgencyListingFilter.isUrgentBaitPost("청라자이 34평 급급매 8억 8,000만원 매매"))
        assertFalse(AgencyListingFilter.isUrgentBaitPost("청라자이 34평 급매 8억 8,000만원"))
    }

    @Test
    fun `급매가 붙어도 중개소 단일 매물 글이면 통과한다`() {
        val real = snippet(
            "청라자이 34평 급급매 8억 8,000만원",
            "3층 매매 급매입니다. 문의 주세요.",
            blogger = "행복공인중개사사무소"
        )
        assertTrue(AgencyListingFilter.isSingleSalePost(real, "청라자이"))
        val verdict = AgencyListingFilter.verifyPrice(real, "청라자이", 84.97, 35, 880_000_000L, strict = true)
        assertTrue("급매 단일 매물 글이 막혔다: ${verdict.reason}", verdict.ok)
        assertEquals("행복공인중개사사무소", verdict.agency)
    }

    // ── ⑤ 10% 이상 정밀 검증 ─────────────────────────────────────

    @Test
    fun `10퍼센트 이상 급매는 단지명 평형 매매 표시가 모두 있어야 통과한다`() {
        // 평형·층·동이 없으면 2차 검증에서 탈락
        val noUnit = snippet("청라자이 급매", "8억 8,000만원 매매")
        assertEquals(
            AgencyListingFilter.Reason.NO_UNIT,
            AgencyListingFilter.verifyPrice(noUnit, "청라자이", 84.97, 35, 880_000_000L, strict = true).reason
        )
        // 매매한다는 표시가 없으면 탈락
        val noIntent = snippet("청라자이 34평", "8억 8,000만원")
        assertEquals(
            AgencyListingFilter.Reason.NO_SALE_INTENT,
            AgencyListingFilter.verifyPrice(noIntent, "청라자이", 84.97, 35, 880_000_000L, strict = true).reason
        )
        // 시세·분석 낱말이 있으면 탈락
        val indexWord = snippet("청라자이 34평 급매", "시세 대비 12% 낮은 8억 8,000만원 매매")
        assertEquals(
            AgencyListingFilter.Reason.STRICT_WORD,
            AgencyListingFilter.verifyPrice(indexWord, "청라자이", 84.97, 35, 880_000_000L, strict = true).reason
        )
    }

    @Test
    fun `실제 공인중개사 단일 급매 글은 10퍼센트 이상도 통과한다`() {
        val real = snippet(
            "청라자이 34평 급매 8억 8,000만원",
            "3층 매매 급매입니다. 문의 주세요.",
            blogger = "청라대박부동산"
        )
        val verdict = AgencyListingFilter.verifyPrice(real, "청라자이", 84.97, 35, 880_000_000L, strict = true)
        assertTrue("실제 급매 글이 막혔다: ${verdict.reason}", verdict.ok)
        assertTrue(AgencyListingFilter.STRICT_DISCOUNT_PCT <= 10.0)
    }

    @Test
    fun `v113부터 일반 블로거의 명확한 단일 매매 글은 직거래로 통과하고 모호한 개인 글은 탈락한다`() {
        // v1.13 — 사용자 지시로 개인 직거래 제한을 풀었다: 단지명 + 평형/층/동 + 호가 1건이 확인되면 통과
        val personal = snippet(
            "청라자이 34평 급매 8억 8,000만원",
            "3층 매매 급매입니다",
            blogger = "청라주민"
        )
        val verdict = AgencyListingFilter.verifyPrice(personal, "청라자이", 84.97, 35, 880_000_000L, strict = true)
        assertTrue("명확한 개인 직거래 글이 막혔다: ${verdict.reason}", verdict.ok)
        assertEquals("", verdict.agency)
        assertEquals(AgencyListingFilter.PLATFORM_DIRECT, verdict.platform)
        // 평형·층·동 표시가 없는 개인 글은 여전히 단일 매물 글로 인정하지 않는다
        val vague = snippet("청라자이 8억 8,000만원", "문의 주세요", blogger = "청라주민")
        assertFalse(AgencyListingFilter.isSingleSalePost(vague, "청라자이"))
        assertFalse(AgencyListingFilter.verifyPrice(vague, "청라자이", 84.97, 35, 880_000_000L, strict = true).ok)
    }

    // ── ⑥ 캐시·카드·안경 JSON ────────────────────────────────────

    @Test
    fun `10퍼센트 이상인데 중개소도 직거래 표기도 없는 호가 카드는 캐시에서도 내보내지 않는다`() {
        val old = DealAlert.sample().copy(id = "old-12", diffPct = 12.0, agency = "", platform = "")
        assertFalse(AlertCachePolicy.keeps(old))
        val verified = old.copy(id = "new-12", agency = "대박부동산")
        assertTrue(AlertCachePolicy.keeps(verified))
        // v1.13 — 당근부동산·직거래로 검증된 단일 매물 카드는 통과
        assertTrue(AlertCachePolicy.keeps(old.copy(id = "direct-12", platform = "직거래")))
        assertTrue(AlertCachePolicy.keeps(old.copy(id = "daangn-12", platform = "당근부동산")))
        // 급락 카드는 중개소가 없어도 옵션을 켜면 보여 준다
        val drop = DealAlert.sampleDrop().copy(id = "drop-12", diffPct = 12.0, agency = "")
        assertTrue(AlertCachePolicy.keeps(drop, allowTradeDrops = true))
    }

    @Test
    fun `카드 출처줄에 작성 중개소가 함께 보인다`() {
        val alert = DealAlert.sample().copy(
            agency = "대박부동산",
            sourceUrl = "https://blog.naver.com/real/1",
            sourceDate = "2026.12.10"
        )
        assertEquals("대박부동산 작성 · 출처 글 2026.12.10 작성", DealCardTexts.source(alert))
        assertTrue(DealCardTexts.lines(alert).contains("대박부동산 작성 · 출처 글 2026.12.10 작성"))
        // 중개소가 없으면 예전 그대로
        assertEquals("출처 글 2026.12.10 작성", DealCardTexts.source(alert.copy(agency = "")))
    }

    @Test
    fun `안경 JSON 왕복에도 중개소가 남는다`() {
        val alert = DealAlert.sample().copy(agency = "행복공인중개사사무소")
        val line = DealCodec.encodeDeal(alert)
        assertTrue(line.contains("\"agency\":\"행복공인중개사사무소\""))
        assertEquals("행복공인중개사사무소", DealCodec.decodeDeal(line)!!.agency)
        // 예전 메시지(agency 키 없음)도 깨지지 않는다
        assertEquals("", DealAlert.sample().copy(mode = DealMode.QUOTE).agency)
    }
}
