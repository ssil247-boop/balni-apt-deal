package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.parse.AgencyListingFilter
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.KakaoSearchParser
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
import java.time.LocalDate

/**
 * v1.13 — 네이버 블로그·티스토리·카페·중개소 홈페이지·당근부동산(daangn.com) 등
 * **온라인 플랫폼을 가리지 않고** 중개소·직거래 단일 매물을 찾되, 파싱과 검증은 더 정확하게.
 *
 *  · `34A`·`34B`·`84A`·`110A/84㎡` 같은 타입 표기와 `7.2억`·`6.7억` 소수점 억 파싱
 *  · 실제 카카오 블로그 응답(`♣호반 다드림부동산`, `검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!`)
 *  · 개인 직거래·당근부동산 단일 매물 허용 + 중개소 상호·단일 매물 검증 유지
 *  · 카드 출처줄 `직거래`·`당근부동산` 표기, 급락 카드 문구(키 유무) 구분
 */
class V113ParsingTest {

    private fun snippet(
        title: String,
        desc: String = "",
        blogger: String = "청라대박부동산",
        postDate: String = "20261215",
        link: String = "https://blog.naver.com/balni/1"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    /** 실제 카카오 블로그 검색 응답 모양 — `dapi.kakao.com/v2/search/blog` */
    private val kakaoBlogJson = """
        {"documents":[
          {"title":"<b>검단 호반써밋1차</b> 34A 정남향 인기동 <b>7.2억</b> 급매!",
           "contents":"검단 호반써밋1차 34A 정남향 인기동 7.2억 급매! 문의는 ♣호반 다드림부동산 으로 주세요.",
           "url":"https://blog.naver.com/dadream/223456789012",
           "blogname":"♣호반 다드림부동산",
           "datetime":"2026-12-16T10:30:00.000+09:00"},
          {"title":"[경매] 검단 호반써밋1차 34A 감정가 8억 경매물건",
           "contents":"대법원 경매 진행중. 감정평가액 8억원. 공매 상담.",
           "url":"https://auction.example.com/case/12345",
           "blogname":"경매정보뱅크",
           "datetime":"2026-12-15T09:00:00.000+09:00"},
          {"title":"검단 호반써밋1차 34A 실거래가 정리 2026",
           "contents":"국토부 실거래가 8억 6,000만원 · 8억 4,000만원 · 시세표",
           "url":"https://dadream.tistory.com/12",
           "blogname":"호반 다드림부동산",
           "datetime":"2026-12-14T08:00:00.000+09:00"}
        ],"meta":{"total_count":3,"pageable_count":3,"is_end":true}}
    """.trimIndent()

    // ── 1. 34A/84A 타입 표기 + 7.2억 소수점 억 ──────────────────────

    @Test
    fun `소수점 억 표기를 정확히 원으로 읽는다`() {
        assertEquals(listOf(720_000_000L), NaverBlogParser.extractPrices("7.2억").map { it.priceWon })
        assertEquals(listOf(670_000_000L), NaverBlogParser.extractPrices("6.7억").map { it.priceWon })
        assertEquals(listOf(850_000_000L), NaverBlogParser.extractPrices("8.5억").map { it.priceWon })
        // `7.2억` 을 `2억` 으로 잘못 잡지 않는다 (한 금액만 나온다)
        assertEquals(1, NaverBlogParser.priceSpans("검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!").size)
        val span = NaverBlogParser.priceSpans("검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!").first()
        assertEquals(720_000_000L, span.priceWon)
        assertEquals("7.2억", span.sourceText)
        // 기존 `7억 2,000만` 표기도 같은 값
        assertEquals(listOf(720_000_000L), NaverBlogParser.extractPrices("7억 2,000만원").map { it.priceWon })
    }

    @Test
    fun `소수점 억 금액도 급매 호가 문맥으로 단일 호가로 센다`() {
        val text = "검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!"
        val spans = NaverBlogParser.priceSpans(text)
        assertEquals(1, spans.size)
        assertEquals(AgencyListingFilter.PriceRole.ASKING, AgencyListingFilter.priceRole(text, spans.first()))
        assertEquals(listOf(720_000_000L), AgencyListingFilter.askingPrices(text))
        assertEquals(listOf(720_000_000L), AgencyListingFilter.listingPrices(text))
    }

    @Test
    fun `34A 34B 84A 110A 같은 타입 표기를 평형과 면적으로 인식한다`() {
        // 84.97㎡ → 35평형 (34평은 오차 ±1 안)
        assertTrue(NaverBlogParser.mentionsArea("검단 호반써밋1차 34A 정남향", 84.97, 35))
        assertTrue(NaverBlogParser.mentionsArea("호반써밋 34B 급매", 84.97, 35))
        assertTrue(NaverBlogParser.mentionsArea("84A 매물", 84.97, 35))
        // 110A/84㎡ — 84㎡ 표기와 110A 타입을 함께 인식
        assertTrue(NaverBlogParser.mentionsArea("110A/84㎡", 84.97, 35))
        assertTrue(NaverBlogParser.mentionsArea("110A", 110.0, 45))
        // 다른 평형 글은 걸러진다
        assertFalse(NaverBlogParser.mentionsArea("34A", 59.92, 24))
        assertFalse(NaverBlogParser.mentionsArea("84A", 59.92, 24))
        // 타입 표기도 '어떤 평형이든 언급된 글'로 본다
        assertTrue(NaverBlogParser.mentionsAnyArea("34A 7.2억"))
        assertTrue(NaverBlogParser.hasAreaTypeNotation("34B"))
        assertFalse(NaverBlogParser.hasAreaTypeNotation("2026년 12월"))
        // 평·㎡ 글자가 없어도 금액 앞 평형 표기로 호가 1건을 센다
        assertEquals(listOf(720_000_000L), AgencyListingFilter.listingPrices("34A 7.2억"))
        assertTrue(AgencyListingFilter.hasUnitSignal("34A 정남향", 84.97, 35))
    }

    // ── 2. 실제 카카오 블로그 응답 — ♣호반 다드림부동산 ─────────────

    @Test
    fun `실제 카카오 블로그 응답의 34A 7점2억 글을 중개소 단일 매물로 통과시킨다`() {
        val snippets = KakaoSearchParser.parseBlog(kakaoBlogJson)
        assertEquals(3, snippets.size)
        val real = snippets.first()
        assertEquals("검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!", real.title)
        assertEquals("♣호반 다드림부동산", real.blogger)
        assertEquals("20261216", real.postDate)
        assertEquals("https://blog.naver.com/dadream/223456789012", real.link)

        // ① 작성자 — ♣호반 다드림부동산 → 다드림부동산
        assertEquals("다드림부동산", AgencyListingFilter.agencyOf(real))
        assertTrue(AgencyListingFilter.isSingleSalePost(real, "호반써밋1차"))

        // ② 10% 이상이라도 정밀 검증 통과 — 단지명 + 34A + 급매 + 7.2억 1건
        val verdict = AgencyListingFilter.verifyPrice(
            snippet = real,
            aptName = "호반써밋1차",
            excluUseAr = 84.97,
            pyeong = 35,
            askingWon = 720_000_000L,
            strict = true
        )
        assertTrue("실제 중개소 급매 글이 막혔다: ${verdict.reason}", verdict.ok)
        assertEquals("다드림부동산", verdict.agency)
        assertEquals("", verdict.platform)

        // ③ 경매 글·실거래 정리 글은 여전히 탈락한다
        val auction = snippets[1]
        val history = snippets[2]
        assertEquals(
            AgencyListingFilter.Reason.HISTORY,
            AgencyListingFilter.checkSingleSalePost(auction, "호반써밋1차")
        )
        assertFalse(AgencyListingFilter.isSingleSalePost(auction, "호반써밋1차"))
        assertFalse(AgencyListingFilter.isSingleSalePost(history, "호반써밋1차"))
        assertEquals(
            AgencyListingFilter.Reason.HISTORY,
            AgencyListingFilter.checkSingleSalePost(history, "호반써밋1차")
        )
    }

    // ── 3. 온라인 플랫폼 제한 없음 + 당근부동산 + 개인 직거래 ────────

    @Test
    fun `네이버 블로그 티스토리 카페 중개소 홈페이지 등 플랫폼을 가리지 않고 받는다`() {
        val links = listOf(
            "https://blog.naver.com/dadream/1",
            "https://dadream.tistory.com/1",
            "https://cafe.daum.net/dadream/1",
            "https://cafe.kakao.com/dadream/1",
            "https://www.dadream-realty.co.kr/board/1",
            "https://blogspot.com/dadream/1",
            "https://www.daangn.com/articles/123"
        )
        for (link in links) {
            val s = snippet(
                title = "검단 호반써밋1차 34A 정남향 7.2억 급매",
                desc = "3층 매매 급매입니다. 문의 주세요.",
                blogger = "♣호반 다드림부동산",
                link = link
            )
            assertTrue("플랫폼 때문에 막혔다: $link", AgencyListingFilter.isSingleSalePost(s, "호반써밋1차"))
            val v = AgencyListingFilter.verifyPrice(s, "호반써밋1차", 84.97, 35, 720_000_000L, strict = true)
            assertTrue("정밀 검증에서 막혔다: $link (${v.reason})", v.ok)
            assertEquals("다드림부동산", v.agency)
        }
    }

    @Test
    fun `당근부동산 단일 매물은 중개소 상호가 없어도 직거래로 통과한다`() {
        val daangn = snippet(
            title = "검단 호반써밋1차 34A 정남향 인기동 7.2억 급매 직거래",
            desc = "3층 매매 직거래입니다. 문의 주세요.",
            blogger = "당근부동산",
            link = "https://www.daangn.com/articles/98765"
        )
        val source = AgencyListingFilter.sourceOf(daangn)
        assertEquals(AgencyListingFilter.SellerKind.DAANGN, source.kind)
        assertEquals("당근부동산", source.platform)
        assertEquals("", source.agency)

        assertTrue(AgencyListingFilter.isSingleSalePost(daangn, "호반써밋1차"))
        val verdict = AgencyListingFilter.verifyPrice(
            daangn, "호반써밋1차", 84.97, 35, 720_000_000L, strict = true
        )
        assertTrue("당근 단일 매물이 막혔다: ${verdict.reason}", verdict.ok)
        assertEquals("", verdict.agency)
        assertEquals(AgencyListingFilter.PLATFORM_DAANGN, verdict.platform)
    }

    @Test
    fun `당근 표기가 있어도 ㅇㅇ부동산 공인중개사 상호가 함께 있으면 중개소로 판정한다`() {
        val withAgency = snippet(
            title = "당근부동산 | 호반 다드림부동산 검단 호반써밋1차 34A 7.2억 급매",
            desc = "3층 매매 급매입니다. 호반 다드림부동산 문의.",
            blogger = "당근부동산",
            link = "https://www.daangn.com/articles/555"
        )
        assertEquals("다드림부동산", AgencyListingFilter.agencyOf(withAgency))
        val source = AgencyListingFilter.sourceOf(withAgency)
        assertEquals(AgencyListingFilter.SellerKind.AGENCY, source.kind)
        assertEquals("다드림부동산", source.agency)
        assertEquals("당근부동산", source.platform)
        val verdict = AgencyListingFilter.verifyPrice(
            withAgency, "호반써밋1차", 84.97, 35, 720_000_000L, strict = true
        )
        assertTrue("당근 표기의 중개소 글이 막혔다: ${verdict.reason}", verdict.ok)
        assertEquals("다드림부동산", verdict.agency)

        // 제목에 상호가 없으면 당근부동산 자체는 중개소 이름이 아니다
        val platformOnly = snippet(
            title = "검단 호반써밋1차 34A 7.2억 급매",
            desc = "3층 매매 직거래입니다",
            blogger = "당근부동산",
            link = "https://www.daangn.com/articles/556"
        )
        assertNull(AgencyListingFilter.agencyOf(platformOnly))
    }

    @Test
    fun `개인 직거래 단일 매물 글은 통과하고 개인 시세 경매 모음 글은 탈락한다`() {
        val direct = snippet(
            title = "청라자이 34A 정남향 7.2억 급매 직거래",
            desc = "3층 매매 직거래입니다. 문의 주세요.",
            blogger = "청라주민"
        )
        assertTrue(AgencyListingFilter.isSingleSalePost(direct, "청라자이"))
        val v = AgencyListingFilter.verifyPrice(direct, "청라자이", 84.97, 35, 720_000_000L, strict = true)
        assertTrue("개인 직거래 단일 매물이 막혔다: ${v.reason}", v.ok)
        assertEquals("", v.agency)
        assertEquals(AgencyListingFilter.PLATFORM_DIRECT, v.platform)

        val decoys = listOf(
            snippet("청라자이 34A 시세 7.2억", "34A 7.2억은 요즘 시세입니다", blogger = "청라주민"),
            snippet("청라자이 34A 경매 7.2억", "경매 매물 7.2억 급매", blogger = "청라주민"),
            snippet("청라자이 34A 재테크 7.2억", "재테크 관점 7.2억 급매", blogger = "청라주민"),
            snippet("청라자이 실거래가 정리", "34A 실거래 8억 6,000만원 급매", blogger = "청라주민"),
            snippet("인천 이번 주 급매", "청라자이 34A 7.2억 · 송도더샵 34A 8억", blogger = "청라주민"),
            snippet("청라자이 34A 7.2억 급매", "34A 7.2억 · 25평 5억 급매", blogger = "청라주민")
        )
        for (d in decoys) {
            assertFalse("낚시·시세 글이 통과했다: ${d.title}", AgencyListingFilter.isSingleSalePost(d, "청라자이"))
        }
    }

    // ── 4. 카드 출처줄·긴급 카드 문구·안경 JSON ────────────────────

    @Test
    fun `카드 출처줄에 직거래와 당근부동산 표기가 깔끔하게 보인다`() {
        val base = DealAlert.sample().copy(
            sourceUrl = "https://www.daangn.com/articles/1",
            sourceDate = "2026.12.16"
        )
        assertEquals("직거래 · 출처 글 2026.12.16 작성", DealCardTexts.source(base.copy(agency = "", platform = "직거래")))
        assertEquals(
            "당근부동산 · 출처 글 2026.12.16 작성",
            DealCardTexts.source(base.copy(agency = "", platform = "당근부동산"))
        )
        // 중개소가 있으면 예전처럼 `ㅇㅇ부동산 작성 · 출처 글 …`
        assertEquals(
            "다드림부동산 작성 · 출처 글 2026.12.16 작성",
            DealCardTexts.source(base.copy(agency = "다드림부동산", platform = "당근부동산"))
        )
        assertEquals("출처 글 2026.12.16 작성", DealCardTexts.source(base.copy(agency = "", platform = "")))

        // 안경 JSON 왕복에도 platform 이 남는다
        val alert = base.copy(agency = "", platform = "당근부동산")
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("당근부동산", decoded.platform)
        assertEquals("당근부동산 · 출처 글 2026.12.16 작성", DealCardTexts.source(decoded))
    }

    @Test
    fun `급락 카드 문구는 키가 있을 때와 없을 때를 구분한다`() {
        val drop = DealAlert.sampleDrop().copy(review = "")
        val withKeys = DealCardTexts.review(drop, hasQuoteKeys = true)
        assertTrue(withKeys.startsWith("실거래 급락(참고용 · 과거 거래 기준)"))
        assertFalse("키가 있는데 키 없음 문구가 떴다: $withKeys", withKeys.contains("키가 없어"))

        val noKeys = DealCardTexts.review(drop, hasQuoteKeys = false)
        assertTrue(noKeys.contains("호가·후기 키가 없어"))

        // 급매 카드에 후기가 없을 때도 키가 있으면 키 안내를 붙이지 않는다
        val quote = DealAlert.sample().copy(review = "", reviewDetail = "", mode = DealMode.QUOTE)
        assertEquals("실거주 후기 없음", DealCardTexts.review(quote, hasQuoteKeys = true))
        assertTrue(DealCardTexts.review(quote, hasQuoteKeys = false).contains("키를 넣으면"))
    }

    @Test
    fun `직거래 당근 단일 매물 카드도 10퍼센트 이상 캐시 정책을 통과한다`() {
        val base = DealAlert.sample().copy(diffPct = 12.0, agency = "", platform = "")
        assertFalse(AlertCachePolicy.keeps(base))
        assertTrue(AlertCachePolicy.keeps(base.copy(platform = "직거래")))
        assertTrue(AlertCachePolicy.keeps(base.copy(platform = "당근부동산")))
    }

    @Test
    fun `34A 7점2억 후보는 기준가 대비 16퍼센트 낮은 카드로 만들어진다`() {
        val records = listOf(
            TradeRecord(
                aptName = "호반써밋1차", excluUseAr = 84.97, dealAmountWon = 860_000_000L,
                dealDate = LocalDate.parse("2026-12-05"), floor = 9, umdNm = "당하동", dealingGbn = "중개거래"
            )
        )
        val group = DealAnalyzer.group(records).single()
        val candidate = DealAnalyzer.candidate(group, 720_000_000L, 5.0)!!
        assertEquals(720_000_000L, candidate.askingWon)
        assertEquals(140_000_000L, candidate.bargain.diffWon)
        assertEquals(16.3, candidate.bargain.diffPct, 0.05)
        assertTrue(candidate.bargain.isBargain)
    }
}
