package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.TradePeriod
import com.balni.aptdeal.shared.calc.TradeWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TradeWindowTest {

    private fun window(period: TradePeriod, today: String = "2026-12-17") =
        TradeWindow.of(LocalDate.parse(today), period)

    @Test
    fun `6개월은 이번 달 포함 6개월`() {
        val w = window(TradePeriod.SIX)
        assertEquals(6, w.months.size)
        assertEquals("2026.07 ~ 2026.12 (6개월)", w.label())
        assertEquals(listOf("202612", "202611", "202610", "202609", "202608", "202607"), w.yearMonthParams())
    }

    @Test
    fun `9개월은 이번 달 포함 9개월`() {
        val w = window(TradePeriod.NINE)
        assertEquals(9, w.months.size)
        assertEquals("2026.04 ~ 2026.12 (9개월)", w.label())
        assertEquals("202604", w.yearMonthParams().last())
        assertEquals("202612", w.yearMonthParams().first())
    }

    @Test
    fun `1년은 12개월`() {
        val w = window(TradePeriod.TWELVE)
        assertEquals(12, w.months.size)
        assertEquals("2026.01 ~ 2026.12 (1년)", w.label())
        assertEquals("202601", w.yearMonthParams().last())
    }

    @Test
    fun `연도를 넘어가는 기간도 정확하다`() {
        val w = window(TradePeriod.SIX, today = "2026-02-15")
        assertEquals("2025.09 ~ 2026.02 (6개월)", w.label())
        assertEquals(LocalDate.parse("2025-09-01"), w.startDate())
        assertEquals(LocalDate.parse("2026-02-15"), w.endDate())
    }

    @Test
    fun `기간 안팎 판정`() {
        val w = window(TradePeriod.SIX)
        assertTrue(w.contains(LocalDate.parse("2026-12-01")))
        assertTrue(w.contains(LocalDate.parse("2026-07-01")))
        assertFalse(w.contains(LocalDate.parse("2026-06-30")))
        // 이번 달의 기준일 이후(미래 일자)는 조회 기간 밖
        assertFalse(w.contains(LocalDate.parse("2026-12-31")))
    }

    @Test
    fun `월 개수로 기간을 찾는다`() {
        assertEquals(TradePeriod.NINE, TradePeriod.fromMonths(9))
        assertEquals(TradePeriod.TWELVE, TradePeriod.fromMonths(24))
    }
}
