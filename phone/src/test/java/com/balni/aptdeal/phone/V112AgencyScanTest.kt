package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.12 — **블로그 매물 오탐** 실제 사례를 그대로 스캐너에 넣어 본다.
 *
 * 성실님 지적: 「과거 실거래된 가격을 매물로 등록하는 문제」 · 「작성자가 ㅇㅇ부동산에서 작성한 것만」 ·
 * 「10% 이상 급매는 오류일 가능성이 커」 · 「급매·급급매 키워드 글은 조금 더 확인」
 */
class V112AgencyScanTest {

    private val today = LocalDate.parse("2026-12-17")
    private val seohae = RegionCatalog.find("28275")!!      // 인천 서해구

    private fun record(name: String, manWon: Long, date: String, area: Double = 84.97) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        floor = 8,
        umdNm = "청라동",
        dealingGbn = "중개거래"
    )

    /** 기준가 10억 — 청라자이 */
    private fun trades() = mapOf(
        "28275:202612" to listOf(record("청라자이", 100_000, "2026-12-02")),
        "28275:202611" to listOf(record("청라자이", 101_000, "2026-11-05"))
    )

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>>) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> = data[query] ?: emptyList()
        override fun image(query: String): String = ""
    }

    private fun post(
        title: String,
        desc: String,
        blogger: String,
        postDate: String = "20261215",
        link: String = "https://blog.naver.com/balni/${title.hashCode()}"
    ) = BlogSnippet(title = title, description = desc, blogger = blogger, postDate = postDate, link = link)

    private fun blogs(vararg posts: BlogSnippet) = FakeBlogs(
        mapOf(
            "청라동 청라자이 급매 부동산" to posts.toList(),
            "청라동 청라자이 실거주 후기" to emptyList()
        )
    )

    private fun scan(posts: List<BlogSnippet>, threshold: Double = 5.0) =
        DealScanner(FakeTrades(trades()), blogs(*posts.toTypedArray()), today)
            .scan(listOf(seohae), 6, AreaBand.ALL, threshold)

    // ── 1. 과거 실거래가 소개 글 ────────────────────────────────────

    @Test
    fun `과거 실거래가를 매물처럼 소개한 글은 후보가 되지 않는다`() {
        val result = scan(
            listOf(
                post(
                    "청라자이 실거래가 정리 (2026년)",
                    "34평 실거래 내역 9억 5,000만원 · 9억 2,000만원 · 국토부 자료",
                    blogger = "청라대박부동산"
                )
            )
        )
        assertTrue(result.ok)
        assertTrue("과거 실거래가 글로 후보가 나왔다: ${result.alerts.map { it.askingWon }}", result.alerts.isEmpty())
        assertTrue(result.message.contains("실거래·급매 모음 글"))
    }

    @Test
    fun `여러 단지를 모아 소개한 급매 글은 후보가 되지 않는다`() {
        val result = scan(
            listOf(
                post(
                    "인천 서해구 이번 주 급매",
                    "청라자이 34평 8억 5,000만원 · 송도더샵 34평 7억 3,000만원 · 두산 25평 3억",
                    blogger = "청라대박부동산"
                )
            )
        )
        assertTrue("여러 단지 모음 글로 후보가 나왔다: ${result.alerts.map { it.askingWon }}", result.alerts.isEmpty())
    }

    @Test
    fun `일반 블로거의 시세 글은 빠지고 명확한 단일 매물 글은 v113부터 직거래로 통과한다`() {
        val result = scan(
            listOf(
                post(
                    "청라자이 34평 시세 정리",
                    "34평 8억 5,000만원이 요즘 시세입니다",
                    blogger = "부동산재테크"
                ),
                post(
                    "청라자이 34평 급매",
                    "34평 8억 5,000만원",
                    blogger = "청라주민",
                    link = "https://blog.naver.com/balni/direct"
                )
            )
        )
        // v1.13 — 개인 직거래 제한 해제: 단지명 + 평형 + 매매 호가 1건이 확인되면 통과한다
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals("", alert.agency)
        assertEquals("직거래", alert.platform)
        assertEquals("https://blog.naver.com/balni/direct", alert.sourceUrl)
        assertTrue(result.message.contains("실거래·급매 모음 글"))
    }

    // ── 2. 10% 이상 급매 오탐 vs 실제 단일 급매 ─────────────────────

    @Test
    fun `10퍼센트 넘는 급매는 시세 비교 글이면 버리고 실제 단일 매물이면 남긴다`() {
        val noisy = post(
            "청라자이 34평 12% 급매",
            "시세 10억 대비 8억 8,000만원. 지난달 실거래 9억 9,000만원보다 낮습니다",
            blogger = "청라대박부동산"
        )
        val real = post(
            "청라자이 34평 급매 8억 8,000만원",
            "3층 매매 급매입니다. 문의 주세요.",
            blogger = "청라대박부동산",
            link = "https://blog.naver.com/balni/real-880"
        )
        val result = scan(listOf(noisy, real))

        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        assertEquals(880_000_000L, alert.askingWon)
        assertEquals("https://blog.naver.com/balni/real-880", alert.sourceUrl)
        assertEquals("청라대박부동산", alert.agency)
        assertEquals(12.0, alert.diffPct, 0.01)
        assertTrue("무엇을 뺐는지 안 보임: ${result.message}", result.message.contains("제외"))
    }

    @Test
    fun `평형과 매매 표시가 없는 10퍼센트 급매 글은 버린다`() {
        val result = scan(
            listOf(
                post(
                    "청라자이 급매",
                    "8억 8,000만원",
                    blogger = "청라대박부동산"
                )
            )
        )
        assertTrue("평형·매매 표시 없는 글이 통과했다", result.alerts.isEmpty())
    }

    // ── 3. 급매·급급매 키워드 ──────────────────────────────────────

    @Test
    fun `급급매가 붙은 중개소 단일 매물 글은 실제 매물이라 통과한다`() {
        val result = scan(
            listOf(
                post(
                    "청라자이 34평 급급매 8억 9,000만원",
                    "3층 매매 급급매입니다. 문의 주세요.",
                    blogger = "행복공인중개사사무소"
                )
            )
        )
        assertEquals(1, result.alerts.size)
        assertEquals(890_000_000L, result.alerts.first().askingWon)
        assertEquals("행복공인중개사사무소", result.alerts.first().agency)
    }

    @Test
    fun `급매 모음 리스트 추천 글은 중개소가 써도 버린다`() {
        val baits = listOf(
            "전국 급매 모음 — 이번 주 10선" to "청라자이 34평 8억 5,000만원 외 9건",
            "급매 리스트 공유" to "청라자이 34평 8억 5,000만원",
            "이번 주 급매 추천" to "청라자이 34평 8억 5,000만원",
            "급급매 리스트 정리" to "청라자이 34평 8억 5,000만원"
        )
        for ((title, desc) in baits) {
            val result = scan(listOf(post(title, desc, blogger = "청라대박부동산")))
            assertTrue("낚시성 글이 통과했다: $title (${result.alerts.map { it.askingWon }})", result.alerts.isEmpty())
        }
    }

    // ── 4. 카드·결과줄 ────────────────────────────────────────────

    @Test
    fun `카드에 작성 중개소가 보이고 안경 JSON 왕복에도 남는다`() {
        val alert = scan(
            listOf(
                post(
                    "청라자이 34평 급매 8억 9,000만원",
                    "3층 매매 급매입니다",
                    blogger = "청라대박부동산",
                    link = "https://blog.naver.com/balni/890"
                )
            )
        ).alerts.first()

        assertEquals("청라대박부동산", alert.agency)
        assertEquals("청라대박부동산 작성 · 출처 글 2026.12.15 작성", DealCardTexts.source(alert))
        assertTrue(DealCardTexts.lines(alert).any { it.startsWith("청라대박부동산 작성") })
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("청라대박부동산", decoded.agency)
        assertEquals(alert.sourceLine(), decoded.sourceLine())
    }

    @Test
    fun `스캔 결과줄에 무엇을 왜 뺐는지 보인다`() {
        val result = scan(
            listOf(
                post("청라자이 실거래가 정리", "34평 9억 5,000만원", blogger = "청라대박부동산"),
                post("청라자이 34평 시세", "34평 9억 1,000만원", blogger = "부동산재테크")
            )
        )
        assertTrue("무엇이 단일 매물 글이 아닌지 안 보임: ${result.message}", result.message.contains("단일 매물 글 아님"))
        assertTrue(result.message.contains("실거래·급매 모음 글"))
        assertFalse(result.message.contains("10% 이상·급매 키워드 정밀검증 0건"))
    }

    @Test
    fun `급매 후보가 없을 때는 공인중개사·직거래 단일 매매 글을 찾는다는 안내를 준다`() {
        // 평형·층·동 표시가 없어 단일 매물 글로 인정되지 않는 개인 글
        val result = scan(listOf(post("청라자이 급매", "8억 5,000만원", blogger = "청라주민")))
        assertTrue(result.alerts.isEmpty())
        assertTrue(
            "안내 문구가 부정확: ${result.message}",
            result.message.contains("공인중개사·직거래 단일 매매 글이 없습니다")
        )
        assertEquals(0, result.quoteCount)
        assertEquals(DealMode.QUOTE, result.alerts.firstOrNull()?.mode ?: DealMode.QUOTE)
    }
}
