package com.balni.aptdeal.shared.calc

import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.AreaCalc
import com.balni.aptdeal.shared.model.DealLocation
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** 국토교통부 실거래가 한 건 */
data class TradeRecord(
    val aptName: String,
    /** 전용면적(㎡) — API `excluUseAr` */
    val excluUseAr: Double,
    /** 거래금액(원) — API `dealAmount`(만원) 를 원으로 환산해 담는다 */
    val dealAmountWon: Long,
    val dealDate: LocalDate,
    val floor: Int = 0,
    val umdNm: String = "",
    val buildYear: Int = 0,
    /** 해제된 거래(`cdealType`)면 true — 기준가에서 제외한다 */
    val canceled: Boolean = false,
    /**
     * 이 거래를 받아 온 선택 지역의 표시 이름 — 예: `인천 서해구` (v1.5).
     * 응답에는 시·구가 없어 스캐너가 월별 조회 때 붙여 준다. 모르면 빈 문자열.
     */
    val regionName: String = ""
) {
    val areaInfo: com.balni.aptdeal.shared.model.AreaInfo get() = AreaCalc.info(excluUseAr)
}

/** 같은 단지 + 같은 타입(전용면적 0.1㎡ 단위) 묶음 */
data class ComplexGroup(
    val aptName: String,
    val excluUseAr: Double,
    val records: List<TradeRecord>,
    /** 이 단지·타입 거래들의 선택 지역 이름 — 예: `인천 서해구` (v1.5) */
    val regionName: String = "",
    /** 법정동 — 예: `청라동` (v1.5) */
    val umdNm: String = ""
) {
    val areaKey: String get() = AreaCalc.areaKey(excluUseAr)
    val key: String get() = "$aptName|$areaKey"
    val areaInfo: com.balni.aptdeal.shared.model.AreaInfo get() = AreaCalc.info(excluUseAr)

    /** 화면·HUD 에 쓰는 한 줄 위치 — 예: `인천 서해구 청라동` (v1.5) */
    val location: String get() = DealLocation.format(regionName, umdNm)
    /** 최신 거래순 */
    val sortedDesc: List<TradeRecord> get() = records.sortedByDescending { it.dealDate }
}

/** 기준 실거래가 — 같은 단지·타입의 가장 최근 정상 거래 */
data class Benchmark(
    val priceWon: Long,
    val date: LocalDate,
    val sampleCount: Int,
    /** 기간 내 중위 거래가(참고용) */
    val medianWon: Long = 0L
)

enum class PriceDirection { LOWER, SAME, HIGHER }

/** 매물가 vs 기준 실거래가 비교 결과 */
data class Bargain(
    val benchmark: Benchmark,
    val askingWon: Long,
    /** 기준가 − 매물가 (양수면 매물이 싸다) */
    val diffWon: Long,
    /** 기준가 대비 낮은 비율(%). 매물이 비싸면 음수 */
    val diffPct: Double,
    val direction: PriceDirection,
    val thresholdPct: Double
) {
    val isBargain: Boolean get() = direction == PriceDirection.LOWER && diffPct >= thresholdPct

    /** 한 줄 결론 — 예: "6.1% 낮음" / "기준가와 같음" / "2.3% 높음" */
    fun percentText(): String = when (direction) {
        PriceDirection.LOWER -> "${oneDecimal(diffPct)}% 낮음"
        PriceDirection.SAME -> "기준가와 같음"
        PriceDirection.HIGHER -> "${oneDecimal(-diffPct)}% 높음"
    }

    fun diffText(): String = when (direction) {
        PriceDirection.LOWER -> "${WonFormat.format(diffWon)} 낮음"
        PriceDirection.SAME -> "차이 없음"
        PriceDirection.HIGHER -> "${WonFormat.format(-diffWon)} 높음"
    }

    /** HUD·폰 카드 공통 헤드라인 — 예: "2026.11.20 실거래 12억 3,000만원 대비 8,000만원(6.5%) 낮음" */
    fun headline(): String {
        val date = benchmark.date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
        return when (direction) {
            PriceDirection.LOWER ->
                "${date} 실거래 ${WonFormat.format(benchmark.priceWon)} 대비 ${WonFormat.format(diffWon)}(${oneDecimal(diffPct)}%) 낮음"
            PriceDirection.SAME ->
                "${date} 실거래 ${WonFormat.format(benchmark.priceWon)} 와 같음"
            PriceDirection.HIGHER ->
                "${date} 실거래 ${WonFormat.format(benchmark.priceWon)} 대비 ${WonFormat.format(-diffWon)}(${oneDecimal(-diffPct)}%) 높음"
        }
    }

    companion object {
        fun oneDecimal(v: Double): String {
            val r = (v * 10).roundToInt() / 10.0
            return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
        }
    }
}

/** 급매 후보 — 폰 카드 1장 + 안경 HUD 1건 */
data class DealCandidate(
    val aptName: String,
    val excluUseAr: Double,
    /** 호가 모드에서는 매물 호가, 실거래 급락 모드에서는 최근 최저 실거래가 */
    val askingWon: Long,
    /** 시·구·동 위치 — 예: `인천 서해구 청라동` (v1.5) */
    val location: String = "",
    val bargain: Bargain,
    /** 실거주 후기 한 줄 요약(없으면 빈 문자열) */
    val review: String = "",
    val reviewDetail: String = "",
    val blogLink: String = "",
    val imageLink: String = "",
    val recentTrades: List<TradeRecord> = emptyList(),
    /** 어떻게 찾았는지 — 호가 비교 / 실거래 급락 */
    val mode: DealMode = DealMode.QUOTE,
    /** 실거래 급락 모드에서 '최근'으로 본 개월 수 (호가 모드는 0) */
    val dropMonths: Int = 0
) {
    val areaInfo get() = AreaCalc.info(excluUseAr)
    val id: String get() = DealAnalyzer.candidateId(aptName, excluUseAr, askingWon, mode)
}

object DealAnalyzer {

    /** 매물가가 기준가보다 이만큼(%) 낮으면 급매 후보로 본다. */
    const val DEFAULT_THRESHOLD_PCT: Double = 5.0

    /** 해제 거래·면적 0·금액 0 은 기준가 계산에서 뺀다. */
    fun usable(records: List<TradeRecord>): List<TradeRecord> =
        records.filter { !it.canceled && it.excluUseAr > 0.0 && it.dealAmountWon > 0L }

    /** 단지명 + 전용면적(0.1㎡)으로 묶는다. 단지명이 같아도 면적이 다르면 다른 타입. */
    fun group(records: List<TradeRecord>): List<ComplexGroup> =
        usable(records)
            .groupBy { "${it.aptName}|${AreaCalc.areaKey(it.excluUseAr)}" }
            .map { (_, list) ->
                val head = list.maxByOrNull { it.excluUseAr }!!
                ComplexGroup(
                    aptName = head.aptName.trim(),
                    excluUseAr = head.excluUseAr,
                    records = list,
                    regionName = list.firstOrNull { it.regionName.isNotBlank() }?.regionName.orEmpty(),
                    umdNm = list.firstOrNull { it.umdNm.isNotBlank() }?.umdNm.orEmpty()
                )
            }
            .sortedWith(compareBy({ it.aptName }, { it.excluUseAr }))

    /** 면적 필터 + 단지명 부분일치 필터 */
    fun select(
        groups: List<ComplexGroup>,
        band: AreaBand = AreaBand.ALL,
        aptQuery: String? = null
    ): List<ComplexGroup> {
        val query = aptQuery?.trim().orEmpty()
        return groups.filter { g ->
            band.matches(g.excluUseAr) && (query.isEmpty() || g.aptName.contains(query, ignoreCase = true))
        }
    }

    /**
     * 기준 실거래가: 같은 단지·타입의 **가장 최근 거래 1건**의 금액과 날짜.
     * 참고용으로 기간 내 중위 거래가를 함께 계산한다(거래가 홀수면 가운데 값, 짝수면 두 값의 평균).
     */
    fun benchmark(records: List<TradeRecord>): Benchmark? {
        val list = usable(records)
        if (list.isEmpty()) return null
        val latest = list.sortedWith(compareByDescending<TradeRecord> { it.dealDate }.thenByDescending { it.dealAmountWon }).first()
        val prices = list.map { it.dealAmountWon }.sorted()
        val median = if (prices.size % 2 == 1) {
            prices[prices.size / 2]
        } else {
            (prices[prices.size / 2 - 1] + prices[prices.size / 2]) / 2
        }
        return Benchmark(
            priceWon = latest.dealAmountWon,
            date = latest.dealDate,
            sampleCount = list.size,
            medianWon = median
        )
    }

    /** 매물가와 기준가 비교 — 낮은 금액·비율을 모두 계산한다. */
    fun compare(
        askingWon: Long,
        benchmark: Benchmark,
        thresholdPct: Double = DEFAULT_THRESHOLD_PCT
    ): Bargain {
        val diff = benchmark.priceWon - askingWon
        val pct = if (benchmark.priceWon > 0L) diff.toDouble() / benchmark.priceWon * 100.0 else 0.0
        val direction = when {
            abs(diff) < 10_000L -> PriceDirection.SAME  // 1만원 미만 차이는 같다고 본다
            diff > 0L -> PriceDirection.LOWER
            else -> PriceDirection.HIGHER
        }
        return Bargain(
            benchmark = benchmark,
            askingWon = askingWon,
            diffWon = diff,
            diffPct = pct,
            direction = direction,
            thresholdPct = thresholdPct
        )
    }

    /** 단지 하나의 후보 만들기 — 기준가가 없으면 null */
    fun candidate(
        group: ComplexGroup,
        askingWon: Long,
        thresholdPct: Double = DEFAULT_THRESHOLD_PCT
    ): DealCandidate? {
        val bm = benchmark(group.records) ?: return null
        return DealCandidate(
            aptName = group.aptName,
            excluUseAr = group.excluUseAr,
            askingWon = askingWon,
            location = group.location,
            bargain = compare(askingWon, bm, thresholdPct),
            recentTrades = group.sortedDesc.take(5)
        )
    }

    /** 기간(월)에 속하는 거래만 남긴다. */
    fun withinWindow(records: List<TradeRecord>, window: com.balni.aptdeal.shared.calc.TradeWindow): List<TradeRecord> =
        records.filter { window.contains(it.dealDate) }

    /**
     * 단지명+타입+매물가를 묶는 안정적인 id — 같은 후보를 두 번 알리지 않기 위해 쓴다.
     * (문자열 hashCode 는 JVM 마다 같으므로 기기 간에도 동일하다.)
     */
    fun candidateId(aptName: String, excluUseAr: Double, askingWon: Long, mode: DealMode = DealMode.QUOTE): String {
        val key = "$aptName|${AreaCalc.areaKey(excluUseAr)}|$askingWon|${mode.code}"
        var hash = 1125899906842597L
        for (c in key) hash = 31 * hash + c.code
        return java.lang.Long.toHexString(hash)
    }
}
