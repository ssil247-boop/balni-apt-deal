package com.balni.aptdeal.shared.calc

import com.balni.aptdeal.shared.model.AreaBand
import java.time.LocalDate
import java.time.YearMonth

/**
 * **최근 실거래가 급락 자동 탐지** — 호가(매물) 검색 키가 하나도 없어도 동작하는 모드.
 *
 * 같은 단지·같은 타입(전용면적 0.1㎡)끼리 모아
 *   · 직전 기간(창의 앞부분) 실거래 **평균**을 기준으로 삼고
 *   · 최근 [recentMonths]개월 안에서 가장 낮게 거래된 금액과 비교한다
 * 기준보다 [thresholdPct]% 이상 낮으면 급락 후보로 만든다.
 *
 * 여기서 나온 후보는 [DealMode.TRADE_DROP] 으로 표시되고, 매물 사이트 링크(네이버부동산·호갱노노)는
 * 단지명 검색 주소만 만든다(사이트를 긁지 않는다).
 */
object DealDropDetector {

    /** 최근으로 볼 기간(개월). 이 기간의 거래를 '지금'으로 본다. */
    const val DEFAULT_RECENT_MONTHS = 3

    /** 직전 평균을 믿으려면 필요한 최소 거래 수 — 1건짜리 평균은 기준이 되지 않는다. */
    const val MIN_PREVIOUS_SAMPLES = 2

    /**
     * 급락 후보로 인정하는 **최대 낙폭**(%). 이보다 더 떨어진 거래는 공유지분·직거래·특수거래로 본다. (v1.6 → v1.8 25%)
     *
     * 성실님 스크린샷의 `두산 25평 8,900만원`(직전 평균 9억 8,357만원 대비 91% 낮음),
     * `공작아파트 20평 8,400만원`(6억 7,789만원 대비 87.6% 낮음) 같은 거래가 진짜 5~15% 급매를
     * 모두 묻어 버려서, 이 선을 넘는 거래는 후보에서 빼고 '이상치'로 센다.
     * v1.8 — 「실거래가 40%급락이 말이되니」: 상한을 25%로 내려 **25% 이상 낙폭은 제외**한다(24%까지 통과).
     */
    const val MAX_NORMAL_DROP_PCT: Double = DealAnalyzer.MAX_ABNORMAL_DROP_PCT

    /** 급락 판정 한 건 */
    data class Finding(
        val group: ComplexGroup,
        /** 직전 기간 평균 거래가(원) */
        val previousAvgWon: Long,
        /** 직전 기간 마지막 거래일 — "언제 기준의 평균인지" */
        val previousLastDate: LocalDate,
        val previousSamples: Int,
        /** 최근 기간에서 가장 낮은 거래 */
        val recentLowWon: Long,
        val recentLowDate: LocalDate,
        val recentSamples: Int,
        /** 평균 − 최근 최저 (양수면 낮음) */
        val dropWon: Long,
        /** 평균 대비 낮은 비율(%) */
        val dropPct: Double,
        val thresholdPct: Double,
        val recentMonths: Int
    ) {
        val isDrop: Boolean get() = dropWon > 0L && dropPct >= thresholdPct

        /** 폰 카드·HUD 공통 한 줄 — 예: "직전 3개월 평균 6억 1,000만원 대비 3,000만원(4.9%) 낮음" */
        fun summary(): String =
            "직전 평균 ${WonFormat.format(previousAvgWon)} 대비 " +
                "${WonFormat.format(dropWon)}(${Bargain.oneDecimal(dropPct)}%) 낮음"

        /** 후보로 바꾼다 — 기준가는 '직전 평균'이 된다. */
        fun toCandidate(): DealCandidate {
            val benchmark = Benchmark(
                priceWon = previousAvgWon,
                date = previousLastDate,
                sampleCount = previousSamples,
                medianWon = previousAvgWon
            )
            val bargain = Bargain(
                benchmark = benchmark,
                askingWon = recentLowWon,
                diffWon = dropWon,
                diffPct = dropPct,
                direction = PriceDirection.LOWER,
                thresholdPct = thresholdPct
            )
            return DealCandidate(
                aptName = group.aptName,
                excluUseAr = group.excluUseAr,
                askingWon = recentLowWon,
                location = group.location,
                bargain = bargain,
                mode = DealMode.TRADE_DROP,
                recentTrades = group.sortedDesc.take(5),
                dropMonths = recentMonths
            )
        }
    }

    /**
     * @param records 실거래가 (기간 창 안·밖이 섞여 있어도 된다 — [window] 로 거른다)
     * @param window 실거래가 비교 기간 (6/9/12개월)
     * @param recentMonths 최근으로 볼 개월 수
     */
    fun detect(
        records: List<TradeRecord>,
        window: TradeWindow,
        thresholdPct: Double = DealAnalyzer.DEFAULT_THRESHOLD_PCT,
        band: AreaBand = AreaBand.ALL,
        recentMonths: Int = DEFAULT_RECENT_MONTHS,
        maxResults: Int = 10
    ): List<Finding> {
        val usable = DealAnalyzer.usable(DealAnalyzer.withinWindow(records, window))
        if (usable.isEmpty()) return emptyList()
        val recentStart = recentStartDate(window, recentMonths)
        val findings = ArrayList<Finding>()
        for (group in DealAnalyzer.select(DealAnalyzer.group(usable), band)) {
            val previous = group.records.filter { it.dealDate.isBefore(recentStart) }
            val recent = group.records.filter { !it.dealDate.isBefore(recentStart) }
            if (previous.size < MIN_PREVIOUS_SAMPLES || recent.isEmpty()) continue
            val avg = previous.sumOf { it.dealAmountWon } / previous.size
            if (avg <= 0L) continue
            // v1.6 → v1.8 — 직전 평균 대비 25% 이상 떨어진 거래는 공유지분·특수거래로 보고 빼고,
            //        남은 최근 거래로 다시 최저가를 찾는다(진짜 3~24% 급매가 살아나게).
            val normalFloor = (avg * (100.0 - MAX_NORMAL_DROP_PCT) / 100.0).toLong()
            // 경계 — 24% 낙폭은 남기고, 25% 이상(금액 <= 평균의 75%)은 최근 거래에서도 뺀다
            val recentNormal = recent.filter { it.dealAmountWon > normalFloor }
            if (recentNormal.isEmpty()) continue
            val lowRecord = recentNormal.minByOrNull { it.dealAmountWon } ?: continue
            val low = lowRecord.dealAmountWon
            val drop = avg - low
            if (drop <= 0L) continue
            val pct = drop.toDouble() / avg.toDouble() * 100.0
            if (pct < thresholdPct) continue
            if (pct >= MAX_NORMAL_DROP_PCT) continue
            findings.add(
                Finding(
                    group = group,
                    previousAvgWon = avg,
                    previousLastDate = previous.maxOf { it.dealDate },
                    previousSamples = previous.size,
                    recentLowWon = low,
                    recentLowDate = lowRecord.dealDate,
                    recentSamples = recentNormal.size,
                    dropWon = drop,
                    dropPct = pct,
                    thresholdPct = thresholdPct,
                    recentMonths = recentMonths
                )
            )
        }
        return findings
            .sortedByDescending { it.dropPct }
            .take(maxResults)
    }

    /** 최근 기간 시작일 — "이번 달 포함 최근 N개월"의 1일 */
    fun recentStartDate(window: TradeWindow, recentMonths: Int): LocalDate {
        val end = YearMonth.from(window.endDate())
        val start = end.minusMonths((recentMonths - 1).toLong())
        val windowStart = window.startDate()
        val startDay = start.atDay(1)
        return if (startDay.isBefore(windowStart)) windowStart else startDay
    }
}
