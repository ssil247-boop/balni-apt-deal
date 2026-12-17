package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.7 — **동명이인 단지 분리 · 전세 오인 차단** 을 스캔 파이프라인 끝까지 고정한다.
 *
 * 성실님 신고: 「넌 3억대 매물 급매라는데 네이버부동산 접속해서 보면 10억대잖아」.
 *  · `인천 미추홀구 주안동 두산`(3억대)과 `인천 서해구 청라동 두산`(10억대)이 한 단지로 합쳐져
 *    3억짜리 호가가 10억대 단지의 급매로 올라왔다.
 *  · 10억대 단지 글에 있던 `전세 3억`·`대출 2억` 을 매매 호가로 읽었다.
 *  · 호가 모드에는 낙폭 상한이 없었다(v1.7에서 40% → v1.8에서 25%로 강화).
 */
class DuplicateNameScanSimulationTest {

    private val today = LocalDate.parse("2026-12-17")
    private val michuhol = RegionCatalog.find("28177")!!   // 인천 미추홀구
    private val seohae = RegionCatalog.find("28275")!!     // 인천 서해구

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
        umdNm: String
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm,
        dealingGbn = "중개거래"
    )

    private fun snippet(title: String, desc: String) =
        BlogSnippet(title = title, description = desc, blogger = "청라대박부동산", postDate = "20261210", link = "https://blog.naver.com/x/1")

    /** 같은 이름 `두산` — 주안동은 3억대, 청라동은 10억대 */
    private val twoDongs = mapOf(
        "28177:202611" to listOf(record("두산", 59.94, 33_000, "2026-11-11", "주안동")),
        "28177:202612" to listOf(record("두산", 59.94, 31_000, "2026-12-01", "주안동")),
        "28275:202611" to listOf(record("두산", 59.94, 110_000, "2026-11-05", "청라동")),
        "28275:202612" to listOf(record("두산", 59.94, 104_000, "2026-12-02", "청라동"))
    )

    @Test
    fun `같은 이름 두 단지가 각자 급매로 따로 올라온다`() {
        val blogs = FakeBlogs(
            mapOf(
                "주안동 두산 급매 부동산" to listOf(snippet("주안동 두산 25평 급매", "25평 2억 9,000만원 급매입니다")),
                "청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평 급매", "25평 9억 8,000만원 급매입니다")),
                "주안동 두산 실거주 후기" to emptyList(),
                "청라동 두산 실거주 후기" to emptyList()
            )
        )
        val result = DealScanner(FakeTrades(twoDongs), blogs, today)
            .scan(listOf(michuhol, seohae), 6, AreaBand.ALL, 5.0)

        // 두 동네가 한 단지로 합쳐지면 후보가 1건만 나오고 3억짜리가 10억대 기준가와 비교된다
        assertEquals(2, result.alerts.size)
        val byLoc = result.alerts.associateBy { it.location }
        assertEquals(setOf("인천 미추홀구 주안동", "인천 서해구 청라동"), byLoc.keys)

        val juan = byLoc["인천 미추홀구 주안동"]!!
        assertEquals("두산", juan.aptName)
        assertEquals(290_000_000L, juan.askingWon)
        // v1.9 — 최근 3개월 중위값(3억 2,000만원)이 마지막 거래가(3억 1,000만원)와 3% 넘게 벌어져 중위값을 쓴다
        assertEquals(320_000_000L, juan.baseWon)
        assertEquals(9.4, juan.diffPct, 0.05)
        assertEquals(DealMode.QUOTE, juan.mode)

        val cheongna = byLoc["인천 서해구 청라동"]!!
        assertEquals(980_000_000L, cheongna.askingWon)
        assertEquals(1_040_000_000L, cheongna.baseWon)
        assertEquals(5.8, cheongna.diffPct, 0.05)
    }

    @Test
    fun `3억 주안동은 10억 청라동 기준가와 절대 비교되지 않는다`() {
        val blogs = FakeBlogs(
            mapOf(
                // 청라동 급매 글에는 3억짜리 호가가 없다 — 예전에는 주안동 글의 3억이 여기 붙었다
                "청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평", "25평 3억 급매")),
                "주안동 두산 급매 부동산" to listOf(snippet("주안동 두산 25평", "25평 2억 9,000만원 급매"))
            )
        )
        val result = DealScanner(FakeTrades(twoDongs), blogs, today)
            .scan(listOf(michuhol, seohae), 6, AreaBand.ALL, 5.0)

        // 청라동 쪽 3억은 70% 낙폭 → 다른 단지·전세·오타로 보고 버린다 (후보 없음)
        assertFalse(result.alerts.any { it.location == "인천 서해구 청라동" })
        val juan = result.alerts.first { it.location == "인천 미추홀구 주안동" }
        assertEquals(320_000_000L, juan.baseWon)
    }

    @Test
    fun `급매 후기 검색어에 법정동이 들어간다`() {
        val blogs = FakeBlogs(
            mapOf(
                "주안동 두산 급매 부동산" to listOf(snippet("주안동 두산 25평", "25평 2억 9,000만원 급매")),
                "청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평", "25평 9억 8,000만원 급매"))
            )
        )
        DealScanner(FakeTrades(twoDongs), blogs, today).scan(listOf(michuhol, seohae), 6, AreaBand.ALL, 5.0)

        // v1.13 — 검색어에 부동산이 붙는다 (`법정동 단지명 급매 부동산`)
        assertTrue(blogs.queries.contains("주안동 두산 급매 부동산"))
        assertTrue(blogs.queries.contains("청라동 두산 급매 부동산"))
        assertTrue(blogs.queries.contains("주안동 두산 실거주 후기"))
        // 동 이름 없이 단지명만 부르지 않는다
        assertFalse(blogs.queries.contains("두산 급매 부동산"))
    }

    // ── 호가 모드 25% 이상 낙폭 차단 (v1.8: 40% → 25%) ─────────────────────

    private val cheongnaOnly = mapOf(
        "28275:202611" to listOf(record("두산", 59.94, 110_000, "2026-11-05", "청라동")),
        "28275:202612" to listOf(record("두산", 59.94, 104_000, "2026-12-02", "청라동"))
    )

    @Test
    fun `10억 단지에 3억 호가가 잡히면 70퍼센트 낙폭이라 후보에서 뺀다`() {
        val blogs = FakeBlogs(
            mapOf("청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평 급매", "25평 3억 급매")))
        )
        val result = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertTrue(result.alerts.isEmpty())
        assertTrue(result.message.contains("없습니다"))
    }

    @Test
    fun `전세 대출 금액이 섞인 글은 매매가만 보고 판정한다`() {
        val blogs = FakeBlogs(
            mapOf(
                "청라동 두산 급매 부동산" to listOf(
                    snippet("청라동 두산 25평", "25평 10억 매매 / 전세 3억 / 대출 2억")
                )
            )
        )
        // 10억 매매는 기준 10억 4,000만원 대비 3.8% — 기준 5% 미달이라 후보가 아니다
        val strict = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertTrue(strict.alerts.isEmpty())

        // 기준을 낮추면 10억 기준으로 3.8% 후보가 잡힌다 — 3억(71%)이 아니라
        val loose = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 3.0)
        assertEquals(1, loose.alerts.size)
        assertEquals(1_000_000_000L, loose.alerts.first().askingWon)
        assertEquals(3.8, loose.alerts.first().diffPct, 0.05)
    }

    @Test
    fun `낙폭 24퍼센트까지는 후보로 남는다`() {
        // 10억 4,000만원 기준 7억 9,040만원 = 24.0% 낮음 (v1.8 상한 바로 안쪽)
        val blogs = FakeBlogs(
            mapOf("청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평", "25평 7억 9,040만원 급매")))
        )
        val result = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertEquals(1, result.alerts.size)
        assertEquals(790_400_000L, result.alerts.first().askingWon)
        assertEquals(24.0, result.alerts.first().diffPct, 0.01)
        assertTrue(result.alerts.first().diffPct < DealAnalyzer.MAX_ABNORMAL_DROP_PCT)
    }

    @Test
    fun `낙폭 25퍼센트와 26퍼센트와 39퍼센트 호가는 모두 제외한다`() {
        // 기준 10억 4,000만원 — 25%·26%·39% 모두 v1.8 상한(25%) 이상이라 후보가 아니다
        val cases = mapOf(
            "25%" to "25평 7억 8,000만원 급매",       // 780,000,000 = 25.0%
            "26%" to "25평 7억 6,960만원 급매",      // 769,600,000 = 26.0%
            "39%" to "25평 6억 3,440만원 급매"       // 634,400,000 = 39.0%
        )
        for ((label, desc) in cases) {
            val blogs = FakeBlogs(
                mapOf("청라동 두산 급매 부동산" to listOf(snippet("청라동 두산 25평 급매", desc)))
            )
            val result = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
                .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
            assertTrue("$label 낙폭은 제외되어야 한다", result.alerts.isEmpty())
        }
    }

    @Test
    fun `25퍼센트 이상 낮은 호가는 같은 글의 정상 호가보다 우선하지 않는다`() {
        // 같은 글에 3억(70%)과 9억(13.5%)이 있으면 9억으로 판정한다
        val blogs = FakeBlogs(
            mapOf(
                "청라동 두산 급매 부동산" to listOf(
                    snippet("청라동 두산 25평", "25평 9억 급매입니다. 급한 집주인은 3억 이야기도 합니다")
                )
            )
        )
        val result = DealScanner(FakeTrades(cheongnaOnly), blogs, today)
            .scan(listOf(seohae), 6, AreaBand.ALL, 5.0)
        assertEquals(1, result.alerts.size)
        assertEquals(900_000_000L, result.alerts.first().askingWon)
    }
}
