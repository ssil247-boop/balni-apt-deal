package com.balni.aptdeal.shared.calc

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * 실거래가 비교 기간 — 6개월 / 9개월 / 1년.
 *
 * "6개월" 은 **이번 달을 포함한 6개월**을 뜻한다(예: 기준일 2026-12-17 → 2026-07 ~ 2026-12).
 * 국토교통부 API 는 월 단위(`dealYmd=YYYYMM`)로 조회하므로 월 목록을 만든다.
 */
enum class TradePeriod(val months: Int, val label: String) {
    SIX(6, "6개월"),
    NINE(9, "9개월"),
    TWELVE(12, "1년");

    companion object {
        fun fromMonths(months: Int): TradePeriod =
            entries.firstOrNull { it.months == months } ?: TWELVE

        fun fromName(name: String?): TradePeriod =
            entries.firstOrNull { it.name == name } ?: SIX
    }
}

data class TradeWindow(
    val reference: LocalDate,
    val period: TradePeriod,
    /** 오래된 달 → 최신 달 순서 */
    val months: List<YearMonth>
) {
    /** API 요청용 `YYYYMM` 목록 (최신 달부터) */
    fun yearMonthParams(): List<String> =
        months.sortedDescending().map { it.format(DateTimeFormatter.ofPattern("yyyyMM")) }

    /** "2026.07 ~ 2026.12 (6개월)" */
    fun label(): String {
        if (months.isEmpty()) return period.label
        val first = months.first()
        val last = months.last()
        return "${first.year}.${pad(first.monthValue)} ~ ${last.year}.${pad(last.monthValue)} (${period.label})"
    }

    /** 조회 시작일 (그 달 1일) */
    fun startDate(): LocalDate = months.first().atDay(1)

    /** 조회 종료일 (기준일) */
    fun endDate(): LocalDate = reference

    fun contains(date: LocalDate): Boolean = !date.isBefore(startDate()) && !date.isAfter(endDate())

    companion object {
        private fun pad(v: Int) = if (v < 10) "0$v" else "$v"

        /**
         * 기준일과 기간으로 조회 월 목록을 만든다. 이번 달을 포함하며, 미래 달은 넣지 않는다.
         */
        fun of(reference: LocalDate, period: TradePeriod): TradeWindow {
            val end = YearMonth.from(reference)
            val start = end.minusMonths((period.months - 1).toLong())
            val months = ArrayList<YearMonth>(period.months)
            var cur = start
            while (!cur.isAfter(end)) {
                months.add(cur)
                cur = cur.plusMonths(1)
            }
            return TradeWindow(reference, period, months)
        }

        fun of(reference: LocalDate, months: Int): TradeWindow = of(reference, TradePeriod.fromMonths(months))
    }
}
