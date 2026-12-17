package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDate

/**
 * v1.7 — **동명이인 단지 분리**.
 *
 * 성실님 신고: 「넌 3억대 매물 급매라는데 네이버부동산 접속해서 보면 10억대잖아」.
 * `인천 미추홀구 주안동 두산`(3억대)과 `인천 서해구 청라동 두산`(10억대)이
 * `단지명|면적` 만으로 묶여 한 단지처럼 계산되던 것이 원인이었다.
 * v1.7 은 시·구(`regionName`)와 법정동(`umdNm`)을 묶음 키에 넣어 절대 섞지 않는다.
 */
class ComplexNameSplitTest {

    private val window = TradeWindow.of(LocalDate.parse("2026-12-17"), 6)

    private fun record(
        name: String,
        area: Double,
        manWon: Long,
        date: String,
        umdNm: String,
        regionName: String
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm,
        regionName = regionName
    )

    /** 주안동 두산 3억대 */
    private val juan = listOf(
        record("두산", 59.94, 31_000, "2026-12-01", "주안동", "인천 미추홀구"),
        record("두산", 59.94, 33_000, "2026-11-01", "주안동", "인천 미추홀구")
    )

    /** 청라동 두산 10억대 */
    private val cheongna = listOf(
        record("두산", 59.94, 104_000, "2026-12-02", "청라동", "인천 서해구"),
        record("두산", 59.94, 110_000, "2026-11-01", "청라동", "인천 서해구")
    )

    @Test
    fun `같은 이름 같은 평형이라도 동이 다르면 두 묶음으로 나뉜다`() {
        val groups = DealAnalyzer.group(juan + cheongna)

        assertEquals(2, groups.size)
        assertEquals(
            listOf("인천 미추홀구 주안동", "인천 서해구 청라동"),
            groups.map { it.location }
        )
        assertEquals(listOf(2, 2), groups.map { it.records.size })
        // 각 묶음은 자기 동네 거래만 갖는다
        assertEquals(setOf("주안동"), groups[0].records.map { it.umdNm }.toSet())
        assertEquals(setOf("청라동"), groups[1].records.map { it.umdNm }.toSet())
    }

    @Test
    fun `기준가는 자기 동네 거래로만 계산한다`() {
        val groups = DealAnalyzer.group(juan + cheongna)
        val juanGroup = groups.first { it.umdNm == "주안동" }
        val cheongnaGroup = groups.first { it.umdNm == "청라동" }

        val a = DealAnalyzer.benchmark(juanGroup.records)!!
        val b = DealAnalyzer.benchmark(cheongnaGroup.records)!!
        // v1.9 — 최근 3개월 중위값이 마지막 거래가와 3% 넘게 벌어지면 중위값을 쓴다
        //   주안동: 마지막 3억 1,000만원 vs 중위 3억 2,000만원 → 3.1% 벌어짐 → 중위값
        assertEquals(320_000_000L, a.priceWon)
        //   청라동: 마지막 10억 4,000만원 vs 중위 10억 7,000만원 → 2.8% → 실제 거래가 유지
        assertEquals(1_040_000_000L, b.priceWon)
        assertEquals(2, a.sampleCount)
        assertEquals(2, b.sampleCount)
    }

    @Test
    fun `3억대 주안동 매물이 10억대 청라동 기준가와 비교되지 않는다`() {
        val groups = DealAnalyzer.group(juan + cheongna)
        val juanGroup = groups.first { it.umdNm == "주안동" }

        val candidate = DealAnalyzer.candidate(juanGroup, 300_000_000L, 5.0)!!
        // 3억원은 3억 2,000만원(최근 3개월 중위) 대비 6.25% 낮음 — 10억대 기준가와는 비교되지 않는다
        assertEquals(320_000_000L, candidate.bargain.benchmark.priceWon)
        assertEquals(20_000_000L, candidate.bargain.diffWon)
        assertEquals(6.25, candidate.bargain.diffPct, 0.05)
        assertEquals("인천 미추홀구 주안동", candidate.location)
    }

    @Test
    fun `이상치 건수도 동별로 따로 센다`() {
        // 두 동네를 합쳐 세면 3억대 주안동 거래가 10억대 중위가 대비 '이상치 2건' 으로 잘못 잡힌다
        val stats = DealAnalyzer.filterStats(juan + cheongna)
        assertEquals(0, stats.directDeals)
        assertEquals(0, stats.outliers)
        assertEquals("", stats.note())
    }

    @Test
    fun `위치가 다르면 후보 id 도 다르다`() {
        val a = DealAnalyzer.candidateId("두산", 59.94, 300_000_000L, DealMode.QUOTE, "인천 미추홀구 주안동")
        val b = DealAnalyzer.candidateId("두산", 59.94, 300_000_000L, DealMode.QUOTE, "인천 서해구 청라동")
        val same = DealAnalyzer.candidateId("두산", 59.94, 300_000_000L, DealMode.QUOTE, "인천 미추홀구 주안동")
        assertNotEquals(a, b)
        assertEquals(a, same)
    }

    @Test
    fun `한 동네 안에서 기간 창을 적용해도 다른 동네는 섞이지 않는다`() {
        val old = record("두산", 59.94, 90_000, "2026-02-01", "청라동", "인천 서해구")
        val groups = DealAnalyzer.group(DealAnalyzer.withinWindow(juan + cheongna + old, window))
        assertEquals(2, groups.size)
        assertEquals(320_000_000L, DealAnalyzer.benchmark(groups.first { it.umdNm == "주안동" }.records)!!.priceWon)
        assertEquals(1_040_000_000L, DealAnalyzer.benchmark(groups.first { it.umdNm == "청라동" }.records)!!.priceWon)
    }
}
