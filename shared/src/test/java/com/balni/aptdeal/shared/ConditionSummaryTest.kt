package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.calc.TradePeriod
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.ui.ConditionSummary
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v1.17 — 메인 화면 1줄 검색 조건 요약 문구 고정.
 * 예: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`
 */
class ConditionSummaryTest {

    private fun taken(vararg sidos: Sido): List<Region> =
        sidos.flatMap { RegionCatalog.of(it) }

    @Test
    fun `예시 문구 그대로 - 1년 서울인천 25곳 30평대 5퍼센트 1일 간격`() {
        // 서울 25곳 중 21곳 + 인천 4곳 = 25곳 (시·도 순서는 서울 → 인천 → 경기)
        val regions = RegionCatalog.of(Sido.SEOUL).take(21) + RegionCatalog.of(Sido.INCHEON).take(4)
        val line = ConditionSummary.line(
            period = TradePeriod.TWELVE,
            regions = regions,
            band = AreaBand.BAND_30,
            thresholdPct = 5.0,
            intervalDays = 1
        )
        assertEquals("조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격", line)
    }

    @Test
    fun `시도 순서 - 서울 인천 경기 순으로 한 번씩만`() {
        // 순서가 뒤섞여 들어와도 서울 → 인천 → 경기 순
        val mixed = RegionCatalog.of(Sido.GYEONGGI).take(2) + RegionCatalog.of(Sido.INCHEON).take(1) +
            RegionCatalog.of(Sido.SEOUL).take(1)
        assertEquals("서울/인천/경기 4곳", ConditionSummary.regionPart(mixed))
        assertEquals("인천 11곳", ConditionSummary.regionPart(RegionCatalog.of(Sido.INCHEON)))
        assertEquals("경기 1곳", ConditionSummary.regionPart(RegionCatalog.of(Sido.GYEONGGI).take(1)))
    }

    @Test
    fun `지역을 고르지 않으면 지역 없음`() {
        assertEquals("지역 없음", ConditionSummary.regionPart(emptyList()))
        assertEquals(
            "조건: 6개월 · 지역 없음 · 전체 · 5% · 1일 간격",
            ConditionSummary.line(TradePeriod.SIX, emptyList(), AreaBand.ALL, 5.0, 1)
        )
    }

    @Test
    fun `기간 평형 기준 퍼센트 간격 조각`() {
        assertEquals("20평대", ConditionSummary.areaShort(AreaBand.BAND_20))
        assertEquals("30평대", ConditionSummary.areaShort(AreaBand.BAND_30))
        assertEquals("40평+", ConditionSummary.areaShort(AreaBand.OVER_40))
        assertEquals("전체", ConditionSummary.areaShort(AreaBand.ALL))
        assertEquals("20평미만", ConditionSummary.areaShort(AreaBand.UNDER_20))

        assertEquals("3%", ConditionSummary.thresholdText(3.0))
        assertEquals("5%", ConditionSummary.thresholdText(5.0))
        assertEquals("7%", ConditionSummary.thresholdText(7.0))
        assertEquals("10%", ConditionSummary.thresholdText(10.0))
        assertEquals("5.5%", ConditionSummary.thresholdText(5.5))

        assertEquals("6개월", TradePeriod.SIX.label)
        assertEquals("9개월", TradePeriod.NINE.label)
        assertEquals("1년", TradePeriod.TWELVE.label)

        assertEquals("1일 간격", ScanInterval.intervalLabel(1))
        assertEquals("7일 간격", ScanInterval.intervalLabel(7))
        assertEquals("14일 간격", ScanInterval.intervalLabel(14))
        assertEquals("수동 스캔", ScanInterval.intervalLabel(0))
    }

    @Test
    fun `일주일 끄기 조합도 한 줄에 다 나온다`() {
        val regions = RegionCatalog.of(Sido.SEOUL)
        assertEquals(
            "조건: 9개월 · 서울 25곳 · 40평+ · 10% · 7일 간격",
            ConditionSummary.line(TradePeriod.NINE, regions, AreaBand.OVER_40, 10.0, 7)
        )
        assertEquals(
            "조건: 6개월 · 서울 25곳 · 전체 · 3% · 수동 스캔",
            ConditionSummary.line(TradePeriod.SIX, regions, AreaBand.ALL, 3.0, ScanInterval.OFF)
        )
    }

    @Test
    fun `한 줄은 항상 다섯 조각으로 고정된다`() {
        val line = ConditionSummary.line(TradePeriod.TWELVE, taken(Sido.INCHEON), AreaBand.BAND_30, 5.0, 1)
        val head = line.removePrefix("조건: ")
        assertEquals(5, head.split(" · ").size)
        assertEquals("1년", head.split(" · ")[0])
        assertEquals("인천 11곳", head.split(" · ")[1])
        assertEquals("30평대", head.split(" · ")[2])
        assertEquals("5%", head.split(" · ")[3])
        assertEquals("1일 간격", head.split(" · ")[4])
    }
}
