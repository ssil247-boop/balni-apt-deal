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
     * 거래유형 — 국토교통부 `dealingGbn` (`중개거래` / `직거래`). 모르면 빈 문자열. (v1.6)
     * 직거래는 친족·특수관계 거래가 섞여 시세와 크게 다르므로 [DealAnalyzer.usable] 에서 뺀다.
     */
    val dealingGbn: String = "",
    /**
     * 이 거래를 받아 온 선택 지역의 표시 이름 — 예: `인천 서해구` (v1.5).
     * 응답에는 시·구가 없어 스캐너가 월별 조회 때 붙여 준다. 모르면 빈 문자열.
     */
    val regionName: String = ""
) {
    val areaInfo: com.balni.aptdeal.shared.model.AreaInfo get() = AreaCalc.info(excluUseAr)

    /** 직거래인가 — `직거래` 표기만 본다(공백·대소문자 무시). (v1.6) */
    val isDirectDeal: Boolean get() = dealingGbn.isDirectDealLabel()
}

/** `직거래` 표기 판별 — API 는 보통 `중개거래`/`직거래` 를 주고, 모르면 빈 값이다. */
internal fun String.isDirectDealLabel(): Boolean =
    trim().replace(" ", "").equals("직거래", ignoreCase = true)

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

    /**
     * 단지+타입+**위치** 키 — 같은 이름이라도 동이 다르면 다른 단지다. (v1.7)
     * (`두산` 은 미추홀구 주안동에도, 서해구 청라동에도 있다.)
     */
    val key: String get() = "$location|$aptName|$areaKey"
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
    /** 이 호가를 적은 원문 글 주소 — 사용자가 출처를 바로 확인한다 (v1.10) */
    val sourceUrl: String = "",
    /** 그 글의 작성일 `YYYY.MM.DD` (v1.10) */
    val sourceDate: String = "",
    /**
     * 이 호가를 적은 **중개소 이름** — 예: `대박부동산` (v1.12).
     * v1.13 부터는 공인중개사 글이 아니면 당근부동산·직거래 단일 매물 글도 후보가 되므로,
     * 중개소가 아닌 글·실거래 급락 카드는 빈 문자열이다.
     */
    val agency: String = "",
    /**
     * v1.13 — 중개소명이 없을 때 카드 출처줄에 쓸 출처 표기 — `당근부동산`·`직거래` (모르면 빈 문자열).
     */
    val platform: String = "",
    val recentTrades: List<TradeRecord> = emptyList(),
    /** 어떻게 찾았는지 — 호가 비교 / 실거래 급락 */
    val mode: DealMode = DealMode.QUOTE,
    /** 실거래 급락 모드에서 '최근'으로 본 개월 수 (호가 모드는 0) */
    val dropMonths: Int = 0
) {
    val areaInfo get() = AreaCalc.info(excluUseAr)

    /**
     * 알림 중복 판정 id — **위치까지 포함**한다. (v1.7)
     * 위치가 빠지면 다른 동네 동명이인 단지의 같은 가격 후보가 같은 id 가 되어 한 건이 사라진다.
     */
    val id: String get() = DealAnalyzer.candidateId(aptName, excluUseAr, askingWon, mode, location)
}

object DealAnalyzer {

    /** 매물가가 기준가보다 이만큼(%) 낮으면 급매 후보로 본다. */
    const val DEFAULT_THRESHOLD_PCT: Double = 5.0

    /**
     * **비정상 이상치**로 보는 낙폭(%). (v1.6 → v1.8 25%)
     *
     * 같은 단지·타입의 중위 거래가보다 이만큼(**25% 이상**) 낮은 거래는 공유지분 매매·특수거래·전세·오타처럼
     * 시세를 대표하지 않는 거래로 보고 기준가·급락 판정에서 뺀다.
     * (성실님 스크린샷: 두산 25평 9억 8,357만원 대비 8,900만원 = 91% 낮음,
     *  공작아파트 20평 6억 7,789만원 대비 8,400만원 = 87.6% 낮음 — 진짜 급매를 가리고 있었다.)
     *
     * v1.8 — 성실님 지적 「실거래가 40%급락이 말이되니」: 40% 선은 실제 아파트 급매(3~25%)보다
     * 너무 넓어서 25~39% 짜리 10억→6억 같은 카드가 그대로 올라왔다. 상한을 25%로 내려
     * **25% 이상 낙폭은 호가·실거래 급락 모두에서 제외**한다(24%까지 통과, 25%부터 제외).
     */
    const val MAX_ABNORMAL_DROP_PCT: Double = 25.0

    /**
     * **상한 이상치**로 보는 상승폭(%). (v1.9)
     *
     * 같은 단지·타입의 중위 거래가보다 이만큼(**40% 이상**) 높은 거래는 특수관계·오타·면적 오인 같은
     * 비정상 거래로 보고 기준가·급락 판정에서 뺀다. v1.8 까지는 하한만 걸러서,
     * 8억짜리 단지에 딸린 12억 거래 하나가 기준가를 12억으로 끌어올려 "정상 8억 호가가 30% 급매"로 보이게 했다.
     * 경계 — 중위가의 139%까지는 남기고, 140%(40% 상승)부터 뺀다.
     */
    const val MAX_ABNORMAL_RISE_PCT: Double = 40.0

    /** 기준가를 최근 몇 개월 중위값과 맞춰 볼지 — 네이버부동산 최근 실거래 범위와 같게 (v1.9) */
    const val BENCHMARK_RECENT_MONTHS: Int = 3

    /**
     * 최근 3개월 중위값과 마지막 거래가가 이만큼(%) 안이면 **마지막 실제 거래가**를 기준가로 쓴다. (v1.9)
     *
     * 중위값은 한 건짜리 이상 거래를 막아 주지만, 실제로 없던 금액을 "실거래"라고 보여 주면
     * 네이버부동산 최근 실거래와 어긋난다. 그래서 마지막 정상 거래가가 중위값에서 3% 안쪽이면
     * 실제 거래 금액·날짜를 그대로 기준가로 보여 주고, 3%를 넘게 벌어지면 중위값을 쓴다.
     */
    const val BENCHMARK_MEDIAN_TOLERANCE_PCT: Double = 3.0

    /**
     * 해제 거래·직거래·면적 0·금액 0 은 기준가 계산에서 뺀다.
     *
     * v1.6 부터 **직거래**(`dealingGbn == "직거래"`)도 뺀다 — 친족·특수관계 거래가 대부분이라
     * 급락·기준가를 왜곡한다.
     */
    fun usable(records: List<TradeRecord>): List<TradeRecord> =
        records.filter {
            !it.canceled && !it.isDirectDeal && it.excluUseAr > 0.0 && it.dealAmountWon > 0L
        }

    /**
     * 단지·타입 묶음 안에서 **양쪽 이상치**를 뺀다. (v1.6 → v1.9)
     *
     *  · 하한 — 중위 거래가보다 25% 이상 낮은 거래(공유지분·경매성·전세·오타)
     *  · 상한 — 중위 거래가보다 40% 이상 높은 거래(특수관계·면적 오인·오타)  ← v1.9 추가
     *
     * 직거래 표기가 없는 공유지분·특수관계 거래까지 막기 위한 방어선이다.
     * 표본이 1건이면 중위값이 기준이 될 수 없으므로 그대로 둔다.
     * 표본이 2건이면 **낮은 쪽만** 본다(두 값의 중간이 중위값이라 상한 규칙을 적용하면 둘 다 빠진다).
     * 상한 이상치는 표본이 3건 이상일 때부터 적용한다.
     * 경계 — 하한은 중위가의 75% 이하부터 빼고, 상한은 140%(40% 높음)부터 뺀다.
     */
    fun withoutAbnormalOutliers(records: List<TradeRecord>): List<TradeRecord> {
        if (records.size < 2) return records
        val median = medianOf(records.map { it.dealAmountWon })
        if (median <= 0L) return records
        val dropUpper = records.size >= 3
        // 금액×100 과 중위가×비율을 정수로 비교해 경계 반올림 오차를 없앤다
        return records.filter {
            val amount = it.dealAmountWon
            val notLow = amount * 100 > median * (100.0 - MAX_ABNORMAL_DROP_PCT).toLong()
            val notHigh = !dropUpper || amount * 100 < median * (100.0 + MAX_ABNORMAL_RISE_PCT).toLong()
            notLow && notHigh
        }
    }

    /** 중위값 — 거래가 홀수면 가운데 값, 짝수면 두 값의 평균. */
    fun medianOf(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val prices = values.sorted()
        return if (prices.size % 2 == 1) {
            prices[prices.size / 2]
        } else {
            (prices[prices.size / 2 - 1] + prices[prices.size / 2]) / 2
        }
    }


    /** 필터로 뺀 건수 — 화면에 `직거래 3건·이상치 1건 제외` 로 알려 주기 위한 값 (v1.6) */
    data class FilterStats(val directDeals: Int = 0, val outliers: Int = 0) {
        val total: Int get() = directDeals + outliers

        /** 폰 결과줄에 덧붙이는 한 줄 — 뺀 게 없으면 빈 문자열 */
        fun note(): String = when {
            total == 0 -> ""
            outliers == 0 -> "직거래 ${directDeals}건 제외"
            directDeals == 0 -> "이상치 ${outliers}건 제외"
            else -> "직거래 ${directDeals}건·이상치 ${outliers}건 제외"
        }
    }

    /** 이 거래 묶음에서 직거래·이상치로 빠진 건수를 센다. [group] 과 같은 규칙·같은 키를 쓴다. */
    fun filterStats(records: List<TradeRecord>): FilterStats {
        val cleaned = records.filter { it.excluUseAr > 0.0 && it.dealAmountWon > 0L }
        val direct = cleaned.count { !it.canceled && it.isDirectDeal }
        val outliers = cleaned
            .filter { !it.canceled && !it.isDirectDeal }
            .groupBy { groupKey(it) }
            .values
            .sumOf { list -> list.size - withoutAbnormalOutliers(list).size }
        return FilterStats(direct, outliers)
    }

    /**
     * 묶음 키 — **시·구(regionName)·법정동(umdNm)·단지명·전용면적(0.1㎡)**. (v1.7)
     *
     * 예전에는 `단지명|면적`만 써서 `인천 미추홀구 주안동 두산`(3억대)과
     * `인천 서해구 청라동 두산`(10억대)이 한 묶음으로 합쳐져, 3억짜리 호가가 10억대 단지의
     * 기준가와 비교되거나 그 반대가 됐다. 위치가 다르면 무조건 다른 묶음이다.
     */
    fun groupKey(r: TradeRecord): String =
        "${r.regionName.trim()}|${r.umdNm.trim()}|${r.aptName.trim()}|${AreaCalc.areaKey(r.excluUseAr)}"

    /**
     * 위치 + 단지명 + 전용면적(0.1㎡)으로 묶는다.
     * 같은 동네·같은 단지명이라도 면적이 다르면 다른 타입, 같은 이름이라도 동이 다르면 다른 단지.
     */
    fun group(records: List<TradeRecord>): List<ComplexGroup> =
        usable(records)
            .groupBy { groupKey(it) }
            .map { (_, list) ->
                val clean = withoutAbnormalOutliers(list)
                val head = clean.maxByOrNull { it.excluUseAr }!!
                ComplexGroup(
                    aptName = head.aptName.trim(),
                    excluUseAr = head.excluUseAr,
                    records = clean,
                    regionName = clean.firstOrNull { it.regionName.isNotBlank() }?.regionName.orEmpty(),
                    umdNm = clean.firstOrNull { it.umdNm.isNotBlank() }?.umdNm.orEmpty()
                )
            }
            .sortedWith(compareBy({ it.location }, { it.aptName }, { it.excluUseAr }))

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
     * 기준 실거래가 — 같은 단지·타입의 **정상 중개거래**로 만든 시세 기준. (v1.9)
     *
     * ① **2층 이상 정상 거래를 우선**한다. 1층·저층 한 건이 기준가를 끌어내리는 것을 막기 위해서다
     *    (2층 이상이 하나도 없으면 1층 거래를 그대로 쓴다).
     * ② 그중 **최근 [BENCHMARK_RECENT_MONTHS]개월 중위값**을 본다. 동떨어진 한 건(호가·급매·특수거래)에
     *    휘둘리지 않게 하기 위해서다. 마지막 정상 거래가가 그 중위값 ±3% 안이면 **실제 거래 금액**을 그대로 쓰고,
     *    3% 를 넘게 벗어나면 중위값을 쓴다(실제로 있지 않은 금액을 "실거래"라고 보여 주지 않기 위해).
     * ③ 날짜는 언제나 **마지막 정상 거래일**이다 — "언제 기준의 시세인지"를 카드에 보여 준다.
     */
    fun benchmark(records: List<TradeRecord>): Benchmark? {
        val list = withoutAbnormalOutliers(usable(records))
        if (list.isEmpty()) return null
        // ① 2층 이상 정상 거래 우선 — 층 정보가 없거나 모두 1층이면 전체를 쓴다
        val upperFloors = list.filter { it.floor >= 2 }
        val base = if (upperFloors.isNotEmpty()) upperFloors else list
        val latest = base.sortedWith(
            compareByDescending<TradeRecord> { it.dealDate }.thenByDescending { it.dealAmountWon }
        ).first()
        // ② 최근 3개월 중위값 — 마지막 거래일에서 3개월 전까지
        val recentStart = latest.dealDate.minusMonths(BENCHMARK_RECENT_MONTHS.toLong())
        val recent = base.filter { !it.dealDate.isBefore(recentStart) }
        val recentMedian = medianOf(recent.ifEmpty { listOf(latest) }.map { it.dealAmountWon })
        val useLatest = recentMedian <= 0L ||
            Math.abs(latest.dealAmountWon - recentMedian) * 100L <=
            (recentMedian * BENCHMARK_MEDIAN_TOLERANCE_PCT).toLong()
        val price = if (useLatest) latest.dealAmountWon else recentMedian
        return Benchmark(
            priceWon = price,
            date = latest.dealDate,
            sampleCount = base.size,
            medianWon = medianOf(list.map { it.dealAmountWon })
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
    fun candidateId(
        aptName: String,
        excluUseAr: Double,
        askingWon: Long,
        mode: DealMode = DealMode.QUOTE,
        location: String = ""
    ): String {
        val key = "$location|$aptName|${AreaCalc.areaKey(excluUseAr)}|$askingWon|${mode.code}"
        var hash = 1125899906842597L
        for (c in key) hash = 31 * hash + c.code
        return java.lang.Long.toHexString(hash)
    }
}
