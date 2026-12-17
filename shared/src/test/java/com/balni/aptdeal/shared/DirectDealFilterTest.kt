package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealDropDetector
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.6 — **직거래·특수거래·비정상 이상치 자동 제외**.
 *
 * 성실님이 폰 앱(v1.5) 스크린샷으로 보여 준 두 사례가 재현·차단되는지 고정한다.
 *  1) 두산 25평형(59.94㎡) 최근 3개월 최저 8,900만원 — 직전 평균 9억 8,357만원 대비 91% 낮음
 *  2) 공작아파트 20평형(50.02㎡) 8,400만원 — 직전 평균 6억 7,789만원 대비 87.6% 낮음
 * 두 거래가 후보에서 빠지고, 같은 데이터에 있는 정상 5~24% 급락만 남아야 한다.
 * v1.8 — 낙폭 상한을 40% → 25% 로 강화(25% 이상 제외, 24%까지 통과).
 */
class DirectDealFilterTest {

    private val today = LocalDate.parse("2026-12-17")
    private val window = TradeWindow.of(today, 6)   // 2026-07 ~ 2026-12

    private fun record(
        name: String,
        area: Double,
        manWon: Long,
        date: String,
        dealingGbn: String = "중개거래",
        umdNm: String = "청라동"
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm,
        dealingGbn = dealingGbn
    )

    // ── 1. 파싱 ────────────────────────────────────────────────────

    @Test
    fun `XML 에서 거래유형 dealingGbn 을 읽는다`() {
        val xml = """
        <response><header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header>
        <body><items>
          <item><aptNm>두산</aptNm><excluUseAr>59.94</excluUseAr><dealAmount>8,900</dealAmount>
            <dealYear>2026</dealYear><dealMonth>11</dealMonth><dealDay>20</dealDay>
            <umdNm>청라동</umdNm><dealingGbn>직거래</dealingGbn></item>
          <item><aptNm>두산</aptNm><excluUseAr>59.94</excluUseAr><dealAmount>98,000</dealAmount>
            <dealYear>2026</dealYear><dealMonth>9</dealMonth><dealDay>5</dealDay>
            <umdNm>청라동</umdNm><dealingGbn>중개거래</dealingGbn></item>
          <item><aptNm>공작아파트</aptNm><excluUseAr>50.02</excluUseAr><dealAmount>67,500</dealAmount>
            <dealYear>2026</dealYear><dealMonth>8</dealMonth><dealDay>3</dealDay>
            <umdNm>청라동</umdNm></item>
        </items><totalCount>3</totalCount></body></response>
        """.trimIndent()
        val records = RtmsXmlParser.parse(xml).records
        assertEquals(3, records.size)
        assertEquals("직거래", records[0].dealingGbn)
        assertTrue(records[0].isDirectDeal)
        assertEquals(89_000_000L, records[0].dealAmountWon)
        assertEquals("중개거래", records[1].dealingGbn)
        assertFalse(records[1].isDirectDeal)
        // 거래유형이 없는 응답은 직거래로 보지 않는다 (옛 자료 호환)
        assertEquals("", records[2].dealingGbn)
        assertFalse(records[2].isDirectDeal)
    }

    @Test
    fun `JSON 에서도 거래유형을 읽는다`() {
        val json = """
        {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL"},
          "body":{"items":{"item":[
            {"aptNm":"두산","excluUseAr":"59.94","dealAmount":"8,900","dealYear":"2026","dealMonth":"11","dealDay":"20","umdNm":"청라동","dealingGbn":"직거래"},
            {"aptNm":"두산","excluUseAr":"59.94","dealAmount":"98,000","dealYear":"2026","dealMonth":"9","dealDay":"5","umdNm":"청라동","dealingGbn":"중개거래"}
          ]},"totalCount":2}}}
        """.trimIndent()
        val records = RtmsXmlParser.parse(json).records
        assertTrue(records[0].isDirectDeal)
        assertFalse(records[1].isDirectDeal)
    }

    @Test
    fun `직거래는 낙폭이 작아도 기준가에서 뺀다`() {
        val direct = record("두산", 59.94, 60_000, "2026-11-20", dealingGbn = "직거래")
        val normal = record("두산", 59.94, 63_000, "2026-09-05")
        val usable = DealAnalyzer.usable(listOf(direct, normal))
        assertEquals(1, usable.size)
        assertEquals(630_000_000L, usable.first().dealAmountWon)
    }

    // ── 2. 스크린샷 사례 ────────────────────────────────────────────

    /** 두산 25평형 — 직전 평균 9억 8,357만원 vs 최근 8,900만원(91% 낮음), 직거래 */
    private val doosan = listOf(
        record("두산", 59.94, 98_000, "2026-08-12"),
        record("두산", 59.94, 98_714, "2026-09-05"),
        record("두산", 59.94, 8_900, "2026-11-20", dealingGbn = "직거래")
    )

    /** 공작아파트 20평형 — 직전 평균 6억 7,789만원 vs 최근 8,400만원(87.6% 낮음), 거래유형 표기는 중개거래 */
    private val gongjak = listOf(
        record("공작아파트", 50.02, 67_500, "2026-08-03"),
        record("공작아파트", 50.02, 68_078, "2026-09-18"),
        record("공작아파트", 50.02, 8_400, "2026-12-01")
    )

    @Test
    fun `두산 25평형 8,900만원 직거래는 급락 후보가 아니다`() {
        val found = DealDropDetector.detect(doosan, window, thresholdPct = 5.0)
        assertTrue(found.isEmpty())
        // 직거래를 빼면 최근 거래가 없어 판정 자체가 서지 않는다
        val stats = DealAnalyzer.filterStats(doosan)
        assertEquals(1, stats.directDeals)
        assertEquals("직거래 1건 제외", stats.note())
    }

    @Test
    fun `공작아파트 8,400만원은 거래유형이 중개거래여도 이상치로 뺀다`() {
        val found = DealDropDetector.detect(gongjak, window, thresholdPct = 5.0)
        assertTrue(found.isEmpty())
        val stats = DealAnalyzer.filterStats(gongjak)
        assertEquals(0, stats.directDeals)
        assertEquals(1, stats.outliers)
        assertEquals("이상치 1건 제외", stats.note())
    }

    @Test
    fun `스크린샷 두 사례와 정상 급락이 섞여 있으면 정상 급락만 남는다`() {
        val normalDrop = listOf(
            record("청라자이", 84.97, 64_000, "2026-08-10"),
            record("청라자이", 84.97, 63_200, "2026-09-28"),
            record("청라자이", 84.97, 60_000, "2026-12-02")     // 5.06% 낮음
        )
        val found = DealDropDetector.detect(doosan + gongjak + normalDrop, window, thresholdPct = 5.0)
        assertEquals(1, found.size)
        assertEquals("청라자이", found.first().group.aptName)
        assertEquals(600_000_000L, found.first().recentLowWon)
        assertEquals(5.66, found.first().dropPct, 0.02)

        val stats = DealAnalyzer.filterStats(doosan + gongjak + normalDrop)
        assertEquals(1, stats.directDeals)
        assertEquals(1, stats.outliers)
        assertEquals("직거래 1건·이상치 1건 제외", stats.note())
    }

    // ── 3. 정상 범위 ────────────────────────────────────────────────

    @Test
    fun `정상 5에서 24퍼센트 급락은 그대로 후보로 남는다`() {
        val records = listOf(
            // 5.2%
            record("A단지", 59.94, 50_000, "2026-08-10"),
            record("A단지", 59.94, 51_000, "2026-09-10"),
            record("A단지", 59.94, 47_860, "2026-12-02"),
            // 12%
            record("B단지", 84.97, 100_000, "2026-08-10"),
            record("B단지", 84.97, 100_000, "2026-09-10"),
            record("B단지", 84.97, 88_000, "2026-12-02"),
            // 24% — v1.8 상한 바로 안쪽
            record("C단지", 134.9, 200_000, "2026-08-10"),
            record("C단지", 134.9, 200_000, "2026-09-10"),
            record("C단지", 134.9, 152_000, "2026-12-02")
        )
        val found = DealDropDetector.detect(records, window, thresholdPct = 5.0)
        assertEquals(setOf("A단지", "B단지", "C단지"), found.map { it.group.aptName }.toSet())
        val byName = found.associateBy { it.group.aptName }
        assertEquals(5.2, byName.getValue("A단지").dropPct, 0.05)
        assertEquals(12.0, byName.getValue("B단지").dropPct, 0.01)
        assertEquals(24.0, byName.getValue("C단지").dropPct, 0.01)
        assertEquals("직전 평균 20억원 대비 4억 8,000만원(24%) 낮음", byName.getValue("C단지").summary())
        assertEquals(WonFormat.format(480_000_000L), WonFormat.format(byName.getValue("C단지").dropWon))
        assertEquals(1_520_000_000L, byName.getValue("C단지").recentLowWon)
        assertEquals(0, DealAnalyzer.filterStats(records).total)
    }

    @Test
    fun `25퍼센트 경계 - 24는 남고 25와 26과 39는 빠진다`() {
        fun case(lowManWon: Long): List<TradeRecord> = listOf(
            record("D단지", 59.94, 100_000, "2026-08-10"),
            record("D단지", 59.94, 100_000, "2026-09-10"),
            record("D단지", 59.94, lowManWon, "2026-12-02")
        )
        assertEquals(1, DealDropDetector.detect(case(76_000), window, thresholdPct = 5.0).size)   // 24%
        assertTrue(DealDropDetector.detect(case(75_000), window, thresholdPct = 5.0).isEmpty())  // 25.0%
        assertTrue(DealDropDetector.detect(case(74_000), window, thresholdPct = 5.0).isEmpty())  // 26%
        assertTrue(DealDropDetector.detect(case(61_000), window, thresholdPct = 5.0).isEmpty())  // 39%
    }

    @Test
    fun `이상치 경계 - 중위가 대비 24퍼센트는 남고 25퍼센트는 뺀다`() {
        fun recordsAt(lowManWon: Long) = listOf(
            record("G단지", 59.94, 100_000, "2026-08-10"),
            record("G단지", 59.94, 100_000, "2026-09-10"),
            record("G단지", 59.94, lowManWon, "2026-12-02")
        )
        assertEquals(3, DealAnalyzer.withoutAbnormalOutliers(recordsAt(76_000)).size)  // 24% — 통과
        assertEquals(2, DealAnalyzer.withoutAbnormalOutliers(recordsAt(75_000)).size)  // 25.0% — 제외
        assertEquals(2, DealAnalyzer.withoutAbnormalOutliers(recordsAt(74_000)).size)  // 26% — 제외
    }

    @Test
    fun `이상치가 섞여도 그 아래 정상 급락이 대신 잡힌다`() {
        val records = listOf(
            record("E단지", 84.97, 60_000, "2026-08-10"),
            record("E단지", 84.97, 62_000, "2026-09-10"),
            // 공유지분으로 보이는 8,900만원 — 거래유형 표기는 중개거래
            record("E단지", 84.97, 8_900, "2026-11-01"),
            // 진짜 급매 — 5,000만원(8.2%) 낮음
            record("E단지", 84.97, 56_000, "2026-12-05")
        )
        val found = DealDropDetector.detect(records, window, thresholdPct = 5.0)
        assertEquals(1, found.size)
        assertEquals(560_000_000L, found.first().recentLowWon)
        assertEquals(LocalDate.parse("2026-12-05"), found.first().recentLowDate)
        assertEquals(1, found.first().recentSamples)
        assertEquals(8.19, found.first().dropPct, 0.02)
    }

    // ── 4. 기준가 방어 ──────────────────────────────────────────────

    @Test
    fun `가장 최근 거래가 25퍼센트 이상 이상치면 그 전 정상 거래를 기준가로 쓴다`() {
        val records = listOf(
            record("두산", 59.94, 99_000, "2026-09-01"),
            record("두산", 59.94, 98_000, "2026-11-01"),
            record("두산", 59.94, 8_900, "2026-12-01")
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(980_000_000L, bm.priceWon)
        assertEquals(LocalDate.parse("2026-11-01"), bm.date)
        assertEquals(2, bm.sampleCount)
        assertEquals(985_000_000L, bm.medianWon)
    }

    @Test
    fun `직거래는 호가 비교의 기준가에서도 빠진다`() {
        val records = listOf(
            record("두산", 59.94, 98_000, "2026-11-01"),
            record("두산", 59.94, 20_000, "2026-12-01", dealingGbn = "직거래")
        )
        val group = DealAnalyzer.group(records).first()
        val candidate = DealAnalyzer.candidate(group, askingWon = 930_000_000L)!!
        assertEquals(980_000_000L, candidate.bargain.benchmark.priceWon)
        assertEquals(50_000_000L, candidate.bargain.diffWon)
        assertEquals(1, candidate.recentTrades.size)
    }

    @Test
    fun `이상치 제거는 표본이 1건이면 아무것도 지우지 않는다`() {
        val one = listOf(record("F단지", 59.94, 8_900, "2026-12-01"))
        assertEquals(1, DealAnalyzer.withoutAbnormalOutliers(one).size)
        // 표본 2건 — 중위값(평균)에서 25% 넘게 떨어진 쪽만 빠진다
        val two = listOf(record("F단지", 59.94, 100_000, "2026-08-01"), record("F단지", 59.94, 40_000, "2026-12-01"))
        assertEquals(1, DealAnalyzer.withoutAbnormalOutliers(two).size)
        val gentle = listOf(record("F단지", 59.94, 100_000, "2026-08-01"), record("F단지", 59.94, 70_000, "2026-12-01"))
        assertEquals(2, DealAnalyzer.withoutAbnormalOutliers(gentle).size)
    }
}
