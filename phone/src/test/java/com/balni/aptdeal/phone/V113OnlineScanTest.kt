package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.KakaoSearchParser
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.13 — **블로그·웹(온라인 플랫폼) 중개소·직거래 단일 매물 검색**.
 *
 * 성실님 지시: 「네이버블로그만 제한하지말고 구글·당근 등 다른 온라인 플랫폼 게시글도 검색해서 찾아」
 *           「개인 직거래 제한도 두지마 — 당근부동산·직거래 단일 아파트 1건 매매글도 통과」
 *
 * 실제 카카오 블로그 응답 모양(`♣호반 다드림부동산`, `검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!`)을
 * 그대로 넣어 스캐너 끝까지(검색 → 파싱 → 필터 → 카드 → 안경 JSON) 확인한다.
 */
class V113OnlineScanTest {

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
    private val agencyKey = "당하동 호반써밋1차 매매 공인중개사"

    private fun snippet(
        title: String,
        desc: String = "",
        blogger: String = "♣호반 다드림부동산",
        postDate: String = "20261216",
        link: String = "https://blog.naver.com/dadream/1"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    /** 실제 카카오 블로그 응답 (reply 3건: 진짜 중개소 매물 + 경매 + 실거래 정리) */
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

    // ── 1. 실제 카카오 응답으로 끝까지 스캔 ─────────────────────────

    @Test
    fun `실제 카카오 블로그 응답의 34A 7점2억 급매 글을 후보로 찾는다`() {
        val snippets = KakaoSearchParser.parseBlog(kakaoBlogJson)
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to snippets))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("호반써밋1차", alert.aptName)
        assertEquals(720_000_000L, alert.askingWon)
        assertEquals(860_000_000L, alert.baseWon)
        assertEquals(16.3, alert.diffPct, 0.05)
        assertEquals("다드림부동산", alert.agency)
        assertEquals("", alert.platform)
        assertEquals("https://blog.naver.com/dadream/223456789012", alert.sourceUrl)
        assertEquals("2026.12.16", alert.sourceDate)
        assertEquals("인천 검단구 당하동", alert.location)
        assertEquals(35, alert.pyeong)
        assertTrue(alert.isLower)

        // 카드 문구·안경 JSON 왕복
        assertTrue(DealCardTexts.source(alert).startsWith("다드림부동산 작성 · 출처 글 2026.12.16 작성"))
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("다드림부동산", decoded.agency)
        assertEquals(alert.sourceLine(), decoded.sourceLine())

        // 검색어는 `단지명 급매 부동산`
        assertTrue(blogs.blogQueries.contains(quoteKey))
        assertTrue(blogs.blogQueries.first().endsWith("급매 부동산"))
    }

    // ── 2. 검색어 개선 + 카카오 웹 검색 보조 ────────────────────────

    @Test
    fun `첫 검색어는 단지명 급매 부동산이고 보조 검색은 매매 공인중개사다`() {
        val blogs = FakeBlogs()
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue(result.ok)
        assertTrue(result.alerts.isEmpty())
        // 블로그 검색 → 웹 검색 보조 → `매매 공인중개사` 블로그 → 웹 보조 순으로 찾는다
        assertTrue(blogs.blogQueries.contains(quoteKey))
        assertTrue(blogs.blogQueries.contains(agencyKey))
        assertTrue(blogs.webQueries.contains(quoteKey))
        assertTrue(blogs.webQueries.contains(agencyKey))
        assertTrue(blogs.blogQueries.first().endsWith("급매 부동산"))
        assertTrue(blogs.blogQueries.any { it.endsWith("매매 공인중개사") })
    }

    @Test
    fun `블로그 상위가 경매 시세 글이어도 카카오 웹 검색으로 티스토리 중개소 글을 보완한다`() {
        val decoys = listOf(
            snippet(
                title = "검단 호반써밋1차 34A 경매물건 7.2억",
                desc = "경매·공매 물건입니다. 감정가 7.2억",
                blogger = "부동산재테크",
                link = "https://auction.example.com/1"
            ),
            snippet(
                title = "검단 호반써밋1차 34A 시세 분석",
                desc = "34A 7.2억 급매 시세 정리 — 요즘 시세입니다",
                blogger = "부동산시세연구소",
                link = "https://news.example.com/2"
            )
        )
        val tistory = snippet(
            title = "검단 호반써밋1차 34A 정남향 7.2억 급매",
            desc = "3층 매매 급매입니다. 문의 주세요.",
            blogger = "호반 다드림부동산",
            link = "https://dadream.tistory.com/12"
        )
        val blogs = FakeBlogs(
            blogData = mapOf(quoteKey to decoys),
            webData = mapOf(quoteKey to listOf(tistory))
        )
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(720_000_000L, alert.askingWon)
        assertEquals("다드림부동산", alert.agency)
        assertEquals("https://dadream.tistory.com/12", alert.sourceUrl)
        assertTrue(blogs.webQueries.contains(quoteKey))
        // 웹 검색에서 찾았으므로 `매매 공인중개사` 보조 검색까지 가지 않는다
        assertFalse(blogs.blogQueries.contains(agencyKey))
    }

    @Test
    fun `카카오 웹 검색 결과의 당근부동산 단일 매물도 직거래 표기로 후보가 된다`() {
        val daangnWebJson = """
            {"documents":[
              {"title":"검단 호반써밋1차 34A 정남향 인기동 7.2억 급매 직거래",
               "contents":"3층 매매 직거래입니다. 문의 주세요.",
               "url":"https://www.daangn.com/articles/987654321",
               "datetime":"2026-12-16T11:00:00.000+09:00"}
            ],"meta":{"total_count":1,"pageable_count":1,"is_end":true}}
        """.trimIndent()
        val webDocs = KakaoSearchParser.parseWeb(daangnWebJson)
        val blogs = FakeBlogs(webData = mapOf(quoteKey to webDocs))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(720_000_000L, alert.askingWon)
        assertEquals("", alert.agency)
        assertEquals("당근부동산", alert.platform)
        assertEquals("https://www.daangn.com/articles/987654321", alert.sourceUrl)
        assertEquals("당근부동산 · 출처 글 2026.12.16 작성", DealCardTexts.source(alert))
        assertTrue(DealCardTexts.lines(alert).contains("당근부동산 · 출처 글 2026.12.16 작성"))

        // 안경 JSON 왕복에도 당근부동산 표기가 남는다
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("당근부동산", decoded.platform)
        assertEquals("", decoded.agency)
        assertEquals("당근부동산 · 출처 글 2026.12.16 작성", decoded.sourceLine())
    }

    // ── 3. 플랫폼 제한 없음 + 개인 직거래 + 중개소 상호 우선 ────────

    @Test
    fun `티스토리 카카오카페 중개소 홈페이지 등 어떤 플랫폼 글도 도메인 제한 없이 받는다`() {
        val links = listOf(
            "https://blog.naver.com/dadream/1",
            "https://dadream.tistory.com/1",
            "https://cafe.daum.net/dadream/1",
            "https://cafe.kakao.com/dadream/1",
            "https://www.dadream-realty.co.kr/board/1",
            "https://dadream.blogspot.com/1"
        )
        for (link in links) {
            val post = snippet(
                title = "검단 호반써밋1차 34A 정남향 7.2억 급매",
                desc = "3층 매매 급매입니다. 문의 주세요.",
                blogger = "♣호반 다드림부동산",
                link = link
            )
            val blogs = FakeBlogs(blogData = mapOf(quoteKey to listOf(post)))
            val result = DealScanner(FakeTrades(trades()), blogs, today)
                .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)
            assertEquals("플랫폼 때문에 후보가 빠졌다: $link", 1, result.alerts.size)
            val alert = result.alerts.first()
            assertEquals("다드림부동산", alert.agency)
            assertEquals(link, alert.sourceUrl)
        }
    }

    @Test
    fun `중개소 상호가 없는 개인 단일 매물 글은 직거래로 후보가 된다`() {
        val personal = snippet(
            title = "검단 호반써밋1차 34A 정남향 7.2억 급매 직거래",
            desc = "3층 매매 직거래입니다. 문의 주세요.",
            blogger = "당하동주민",
            link = "https://dadream.tistory.com/99"
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to listOf(personal)))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("", alert.agency)
        assertEquals("직거래", alert.platform)
        assertEquals("직거래 · 출처 글 2026.12.16 작성", DealCardTexts.source(alert))
    }

    @Test
    fun `당근부동산 표기와 중개소 상호가 함께 있으면 중개소 이름으로 카드에 보인다`() {
        val withAgency = snippet(
            title = "당근부동산 | 호반 다드림부동산 검단 호반써밋1차 34A 7.2억 급매",
            desc = "3층 매매 급매입니다. 호반 다드림부동산 문의.",
            blogger = "당근부동산",
            link = "https://www.daangn.com/articles/555555"
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to listOf(withAgency)))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("다드림부동산", alert.agency)
        assertEquals("당근부동산", alert.platform)
        // 중개소명이 있으면 출처줄은 `다드림부동산 작성 · 출처 글 …`
        assertEquals("다드림부동산 작성 · 출처 글 2026.12.16 작성", DealCardTexts.source(alert))
    }

    // ── 4. 결과줄 필터 통계 ─────────────────────────────────────────

    @Test
    fun `경매 시세 같은 방해 글만 있으면 무엇을 왜 뺐는지 결과줄에 보인다`() {
        val posts = listOf(
            snippet(
                title = "검단 호반써밋1차 34A 경매물건 7.2억",
                desc = "경매·공매 물건입니다. 감정가 7.2억",
                blogger = "부동산재테크",
                link = "https://auction.example.com/1"
            ),
            snippet(
                title = "검단 호반써밋1차 34A 시세",
                desc = "34A 7.2억은 요즘 시세입니다",
                blogger = "당하동주민",
                link = "https://dadream.tistory.com/2"
            )
        )
        val blogs = FakeBlogs(blogData = mapOf(quoteKey to posts))
        val result = DealScanner(FakeTrades(trades()), blogs, today)
            .scan(listOf(geomdan), 6, AreaBand.ALL, 5.0)

        assertTrue(result.alerts.isEmpty())
        assertTrue("경매 글이 빠졌다는 안내가 없다: ${result.message}", result.message.contains("실거래·급매 모음 글 1건 제외"))
        assertTrue("시세 글이 빠졌다는 안내가 없다: ${result.message}", result.message.contains("단일 매물 글 아님 1건 제외"))
        assertTrue(
            "안내 문구가 부정확: ${result.message}",
            result.message.contains("공인중개사·직거래 단일 매매 글이 없습니다")
        )
    }
}
