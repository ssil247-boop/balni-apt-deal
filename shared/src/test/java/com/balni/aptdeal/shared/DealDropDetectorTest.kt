package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealDropDetector
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.model.AreaBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 실거래 급락 자동 탐지 — 호가(매물) 키가 없어도 실거래만으로 후보를 만들어 내는 경로.
 *  · 직전 기간 평균 vs 최근 3개월 최저
 *  · 표본이 부족하면 판정하지 않는다
 *  · 평형 필터·기준 비율이 그대로 적용된다
 */
class DealDropDetectorTest {

    private val today = LocalDate.parse("2026-12-17")
    private val window = TradeWindow.of(today, 6)   // 2026-07 ~ 2026-12

    private fun record(name: String, area: Double, manWon: Long, date: String) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date)
    )

    @Test
    fun `직전 평균보다 기준 이상 낮은 최근 거래를 찾는다`() {
        val records = listOf(
            record("청라자이", 84.97, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 63_200, "2026-09-28"),
            record("청라자이", 84.97, 61_500, "2026-11-11"),
            record("청라자이", 84.97, 60_000, "2026-12-02")
        )
        val found = DealDropDetector.detect(records, window, thresholdPct = 5.0)
        assertEquals(1, found.size)
        val f = found.first()
        assertEquals(636_000_000L, f.previousAvgWon)      // (64,000 + 63,200) / 2
        assertEquals(600_000_000L, f.recentLowWon)
        assertEquals(36_000_000L, f.dropWon)
        assertEquals(5.66, f.dropPct, 0.02)
        assertEquals(2, f.previousSamples)
        assertEquals(2, f.recentSamples)
        assertTrue(f.isDrop)
        assertEquals(LocalDate.parse("2026-09-28"), f.previousLastDate)

        val candidate = f.toCandidate()
        assertEquals(DealMode.TRADE_DROP, candidate.mode)
        assertEquals("청라자이", candidate.aptName)
        assertEquals(600_000_000L, candidate.askingWon)
        assertEquals(636_000_000L, candidate.bargain.benchmark.priceWon)
        assertTrue(candidate.bargain.isBargain)
        assertTrue(f.summary().contains("직전 평균"))
    }

    @Test
    fun `기준 비율에 못 미치면 후보가 아니다`() {
        val records = listOf(
            record("청라자이", 84.97, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 63_600, "2026-09-28"),
            record("청라자이", 84.97, 63_000, "2026-12-02")
        )
        // 63,800 → 63,000 = 1.25% 하락 — 3% 기준에도 못 미친다
        assertTrue(DealDropDetector.detect(records, window, thresholdPct = 3.0).isEmpty())
        // 기준을 1% 로 낮추면 잡힌다
        assertEquals(1, DealDropDetector.detect(records, window, thresholdPct = 1.0).size)
    }

    @Test
    fun `직전 거래가 1건뿐이면 평균을 기준으로 쓰지 않는다`() {
        val records = listOf(
            record("청라자이", 84.97, 90_000, "2026-08-10"),
            record("청라자이", 84.97, 60_000, "2026-12-02")
        )
        assertTrue(DealDropDetector.detect(records, window, thresholdPct = 3.0).isEmpty())
    }

    @Test
    fun `같은 단지라도 평형이 다르면 따로 본다`() {
        val records = listOf(
            record("청라자이", 84.97, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 63_000, "2026-09-10"),
            record("청라자이", 84.97, 58_000, "2026-12-02"),
            record("청라자이", 145.32, 90_000, "2026-08-10"),
            record("청라자이", 145.32, 89_000, "2026-09-10"),
            record("청라자이", 145.32, 88_500, "2026-12-02")   // 0.6% — 해당 없음
        )
        val found = DealDropDetector.detect(records, window, thresholdPct = 5.0)
        assertEquals(1, found.size)
        assertEquals(84.97, found.first().group.excluUseAr, 0.01)
    }

    @Test
    fun `평형 필터와 기간 밖 거래를 지킨다`() {
        val records = listOf(
            record("청라자이", 59.92, 50_000, "2026-08-10"),
            record("청라자이", 59.92, 49_000, "2026-09-10"),
            record("청라자이", 59.92, 40_000, "2026-12-02"),
            // 6개월 창(2026-07~12) 밖 — 계산에 끼면 안 된다
            record("청라자이", 59.92, 99_000, "2026-01-10")
        )
        val twenty = DealDropDetector.detect(records, window, thresholdPct = 5.0, band = AreaBand.BAND_20)
        assertEquals(1, twenty.size)
        assertEquals(495_000_000L, twenty.first().previousAvgWon)
        val thirty = DealDropDetector.detect(records, window, thresholdPct = 5.0, band = AreaBand.BAND_30)
        assertTrue(thirty.isEmpty())
    }

    @Test
    fun `해제된 거래와 0원 거래는 빼고 본다`() {
        val records = listOf(
            record("청라자이", 84.97, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 63_000, "2026-09-10").copy(canceled = true),
            record("청라자이", 84.97, 0, "2026-09-20"),
            record("청라자이", 84.97, 50_000, "2026-12-02")
        )
        // 정상 직전 거래가 1건뿐 → 판정하지 않는다
        assertTrue(DealDropDetector.detect(records, window, thresholdPct = 5.0).isEmpty())
    }

    @Test
    fun `최근 기간 시작일은 이번 달 포함 3개월 1일`() {
        assertEquals(LocalDate.parse("2026-10-01"), DealDropDetector.recentStartDate(window, 3))
        // 창(6개월)보다 긴 최근 기간은 창 시작일로 잘린다
        assertEquals(window.startDate(), DealDropDetector.recentStartDate(window, 12))
    }

    @Test
    fun `12개월 창에서도 동작한다`() {
        val year = TradeWindow.of(today, 12)
        val records = listOf(
            record("청라자이", 84.97, 70_000, "2026-02-10"),
            record("청라자이", 84.97, 68_000, "2026-05-10"),
            record("청라자이", 84.97, 60_000, "2026-12-02")
        )
        val found = DealDropDetector.detect(records, year, thresholdPct = 5.0)
        assertEquals(1, found.size)                      // 69,000 → 60,000 (13% 하락)
        assertFalse(found.first().previousLastDate.isAfter(today))
    }
}
