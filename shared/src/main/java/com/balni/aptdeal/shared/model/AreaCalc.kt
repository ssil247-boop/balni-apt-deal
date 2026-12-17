package com.balni.aptdeal.shared.model

import kotlin.math.roundToInt

/**
 * 전용면적(㎡) → 평형·타입 계산.
 *
 * 국토교통부 실거래가의 `excluUseAr`(전용면적 ㎡)만으로 한국에서 통용되는 "○○평형"을 만든다.
 * 한국 부동산에서 말하는 평형은 **공급면적** 기준이므로, 전용률 74%를 가정해
 *   공급면적 ≈ 전용면적 ÷ 0.74
 * 로 환산한 뒤 3.3058㎡/평으로 나눈다.
 *   예) 59.92㎡ → 24.5평형(20평대), 84.99㎡ → 34.7평형(30평대), 101.2㎡ → 41.4평형(40평대 이상)
 * 화면에는 전용면적과 환산 평형을 **함께** 보여 준다(가정값임을 숨기지 않는다).
 */
object AreaCalc {

    /** 1평 = 3.305785㎡ */
    const val M2_PER_PYEONG: Double = 3.305785

    /** 전용률 가정값 — 공급면적 = 전용면적 / 0.74 */
    const val SUPPLY_RATIO: Double = 0.74

    /** 전용면적(㎡) → 공급면적 환산 평수 */
    fun pyeong(excluUseAr: Double): Double {
        if (excluUseAr <= 0.0) return 0.0
        return excluUseAr / SUPPLY_RATIO / M2_PER_PYEONG
    }

    fun bandOf(excluUseAr: Double): AreaBand = bandOfPyeong(pyeong(excluUseAr))

    fun bandOfPyeong(pyeong: Double): AreaBand = when {
        pyeong <= 0.0 -> AreaBand.ALL
        pyeong < 20.0 -> AreaBand.UNDER_20
        pyeong < 30.0 -> AreaBand.BAND_20
        pyeong < 40.0 -> AreaBand.BAND_30
        else -> AreaBand.OVER_40
    }

    /** 예: "24평형" */
    fun pyeongLabel(excluUseAr: Double): String {
        val p = pyeong(excluUseAr)
        if (p <= 0.0) return "면적미상"
        return "${p.roundToInt()}평형"
    }

    /** 예: "59.92㎡ · 24평형" */
    fun areaText(excluUseAr: Double): String {
        if (excluUseAr <= 0.0) return "전용면적 미상"
        return "${formatM2(excluUseAr)}㎡ · ${pyeongLabel(excluUseAr)}"
    }

    /** 예: "59.92" — 소수 둘째 자리까지, 뒤쪽 0은 남기지 않는다. */
    fun formatM2(excluUseAr: Double): String {
        val rounded = (excluUseAr * 100).roundToInt() / 100.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
        else rounded.toString().trimEnd('0').trimEnd('.')
    }

    /**
     * 같은 단지·같은 타입을 묶는 키 — 전용면적 **1㎡ 단위** 반올림. (v1.9)
     *
     * 0.1㎡ 단위로 묶으면 `59.84㎡` 와 `59.93㎡`(같은 24~25평형)가 "59.8"·"59.9" 로 쪼개져
     * 한 달에 한두 건씩만 있는 표본이 2~3건으로 흩어지고, 기준 실거래가가 그 한 건에 끌려갔다.
     * 1㎡ 로 묶으면 같은 전용면적 타입이 정상 합산되고, 84㎡와 59㎡처럼 실제로 다른 타입은 그대로 분리된다.
     */
    fun areaKey(excluUseAr: Double): String {
        if (excluUseAr <= 0.0) return "0"
        return Math.round(excluUseAr).toString()
    }

    fun info(excluUseAr: Double): AreaInfo = AreaInfo(
        excluUseAr = excluUseAr,
        pyeong = pyeong(excluUseAr),
        pyeongLabel = pyeongLabel(excluUseAr),
        areaText = areaText(excluUseAr),
        band = bandOf(excluUseAr),
        typeLabel = typeLabel(excluUseAr)
    )

    /** 안경 HUD·폰 카드에 쓰는 타입 표기 — 예: "59.92㎡ · 24평형(20평대)" */
    fun typeLabel(excluUseAr: Double): String {
        if (excluUseAr <= 0.0) return "면적미상"
        val band = bandOf(excluUseAr)
        return "${pyeongLabel(excluUseAr)}(${band.label})"
    }
}

/** 면적 계산 결과 묶음 */
data class AreaInfo(
    val excluUseAr: Double,
    val pyeong: Double,
    val pyeongLabel: String,
    val areaText: String,
    val band: AreaBand,
    val typeLabel: String
)

enum class AreaBand(val label: String, val shortLabel: String) {
    ALL("전체 면적", "전체"),
    UNDER_20("20평 미만", "20평미만"),
    BAND_20("20평대", "20평대"),
    BAND_30("30평대", "30평대"),
    OVER_40("40평대 이상", "40평이상");

    fun matches(excluUseAr: Double): Boolean =
        this == ALL || AreaCalc.bandOf(excluUseAr) == this
}
