package com.balni.aptdeal.shared.ui

import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.calc.TradePeriod
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region

/**
 * v1.17 — 메인 화면 상단에 한 줄로 가볍게 보여 주는 **현재 검색 조건 요약**.
 *
 * 검색 조건 카드(기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)는 v1.17 에서
 * ⚙ → 🔎 검색 조건([SettingsActivity]) 안으로 들어갔다. 메인에는 이 한 줄만 남는다.
 *
 * 예: `조건: 1년 · 인천/서울 25곳 · 30평대 · 5% · 1일 간격`
 *
 * 안드로이드 밖(shared)의 순수 함수라서 화면 없이도 단위 테스트로 문구를 고정한다.
 */
object ConditionSummary {

    /** 평형 칩 문구와 같은 짧은 이름 — 전체 · 20평대 · 30평대 · 40평+ */
    fun areaShort(band: AreaBand): String = when (band) {
        AreaBand.ALL -> "전체"
        AreaBand.UNDER_20 -> "20평미만"
        AreaBand.BAND_20 -> "20평대"
        AreaBand.BAND_30 -> "30평대"
        AreaBand.OVER_40 -> "40평+"
    }

    /**
     * 지역 부분 — `서울/인천 25곳`.
     * 시·도는 앱 전체와 같은 순서(서울 → 인천 → 경기)로 한 번씩만 쓰고, 뒤에 총 몇 곳인지 붙인다.
     * 선택한 지역이 없으면 `지역 없음`.
     */
    fun regionPart(regions: List<Region>): String {
        if (regions.isEmpty()) return "지역 없음"
        val names = regions.map { it.sido }.distinct().sortedBy { it.ordinal }
            .joinToString("/") { it.shortLabel }
        return "$names ${regions.size}곳"
    }

    /** 급매 기준 % — 정수면 `5%`, 소수면 `5.5%` */
    fun thresholdText(pct: Double): String {
        val whole = Math.round(pct * 10.0) / 10.0
        return if (whole == Math.floor(whole)) "${whole.toInt()}%" else "${whole}%"
    }

    /**
     * 한 줄 요약. 모든 조각이 비어 있지 않으면 항상 5조각으로:
     * `조건: <기간> · <지역 N곳> · <평형> · <기준 %> · <스캔 간격>`
     */
    fun line(
        period: TradePeriod,
        regions: List<Region>,
        band: AreaBand,
        thresholdPct: Double,
        intervalDays: Int
    ): String = "조건: " + listOf(
        period.label,
        regionPart(regions),
        areaShort(band),
        thresholdText(thresholdPct),
        ScanInterval.intervalLabel(intervalDays)
    ).joinToString(" · ")
}
