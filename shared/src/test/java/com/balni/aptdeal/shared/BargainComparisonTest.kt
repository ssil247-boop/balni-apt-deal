package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.Bargain
import com.balni.aptdeal.shared.calc.Benchmark
import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.PriceDirection
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.protocol.DealAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BargainComparisonTest {

    private fun record(
        name: String,
        area: Double,
        amountManWon: Long,
        date: String,
        canceled: Boolean = false
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = amountManWon * 10_000L,
        dealDate = LocalDate.parse(date),
        canceled = canceled
    )

    private val benchmark = Benchmark(priceWon = 900_000_000L, date = LocalDate.parse("2026-11-20"), sampleCount = 5)

    @Test
    fun `기준가보다 낮은 매물 - 금액과 비율`() {
        val b = DealAnalyzer.compare(askingWon = 850_000_000L, benchmark = benchmark)
        assertEquals(PriceDirection.LOWER, b.direction)
        assertEquals(50_000_000L, b.diffWon)
        assertEquals(5.5555, b.diffPct, 0.001)
        assertTrue(b.isBargain)   // 기본 기준 5% 이상
        assertEquals("5.6% 낮음", b.percentText())
        assertEquals("5,000만원 낮음", b.diffText())
        assertEquals("2026.11.20 실거래 9억원 대비 5,000만원(5.6%) 낮음", b.headline())
    }

    @Test
    fun `기준가와 같으면 같음`() {
        val b = DealAnalyzer.compare(900_000_000L, benchmark)
        assertEquals(PriceDirection.SAME, b.direction)
        assertEquals(0L, b.diffWon)
        assertEquals("기준가와 같음", b.percentText())
        assertFalse(b.isBargain)
    }

    @Test
    fun `기준가보다 비싸면 높음`() {
        val b = DealAnalyzer.compare(950_000_000L, benchmark)
        assertEquals(PriceDirection.HIGHER, b.direction)
        assertEquals(-50_000_000L, b.diffWon)
        assertEquals("5.6% 높음", b.percentText())
        assertEquals("5,000만원 높음", b.diffText())
        assertFalse(b.isBargain)
        assertEquals("2026.11.20 실거래 9억원 대비 5,000만원(5.6%) 높음", b.headline())
    }

    @Test
    fun `급매 기준 퍼센트를 바꾸면 판정이 바뀐다`() {
        val asking = 880_000_000L   // 2.2% 낮음
        assertFalse(DealAnalyzer.compare(asking, benchmark, thresholdPct = 5.0).isBargain)
        assertTrue(DealAnalyzer.compare(asking, benchmark, thresholdPct = 2.0).isBargain)
    }

    @Test
    fun `기준가는 가장 최근 정상 거래`() {
        val records = listOf(
            record("자이", 84.99, 84_000, "2026-08-10"),
            record("자이", 84.97, 86_000, "2026-11-18"),
            record("자이", 84.99, 83_000, "2026-10-02"),
            record("자이", 84.99, 70_000, "2026-12-01", canceled = true)
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(860_000_000L, bm.priceWon)
        assertEquals(LocalDate.parse("2026-11-18"), bm.date)
        assertEquals(3, bm.sampleCount)     // 해제 거래는 빠진다
        assertEquals(840_000_000L, bm.medianWon)
    }

    @Test
    fun `거래가 없으면 기준가 없음`() {
        assertNull(DealAnalyzer.benchmark(emptyList()))
        assertNull(DealAnalyzer.benchmark(listOf(record("자이", 84.99, 80_000, "2026-11-01", canceled = true))))
    }

    @Test
    fun `단지와 타입으로 묶고 면적 필터를 적용한다`() {
        val records = listOf(
            record("자이", 84.97, 86_000, "2026-11-18"),
            record("자이", 84.99, 85_000, "2026-09-01"),
            record("자이", 59.92, 62_000, "2026-10-11"),
            record("래미안", 84.9, 90_000, "2026-10-20")
        )
        val groups = DealAnalyzer.group(records)
        assertEquals(3, groups.size)
        val band30 = DealAnalyzer.select(groups, AreaBand.BAND_30)
        assertEquals(2, band30.size)   // 자이 84.99타입, 래미안 84.9
        val band20 = DealAnalyzer.select(groups, AreaBand.BAND_20)
        assertEquals(1, band20.size)
        assertEquals("자이", band20.first().aptName)
        val query = DealAnalyzer.select(groups, AreaBand.ALL, aptQuery = "래미안")
        assertEquals(1, query.size)
    }

    @Test
    fun `단지 후보 만들기`() {
        val records = listOf(
            record("자이", 84.97, 86_000, "2026-11-18"),
            record("자이", 84.99, 85_000, "2026-09-01")
        )
        val group = DealAnalyzer.group(records).first()
        val candidate: DealCandidate = DealAnalyzer.candidate(group, askingWon = 790_000_000L)!!
        assertEquals(860_000_000L, candidate.bargain.benchmark.priceWon)
        assertEquals(70_000_000L, candidate.bargain.diffWon)
        assertEquals(8.1395, candidate.bargain.diffPct, 0.001)
        assertTrue(candidate.bargain.isBargain)
        assertEquals(2, candidate.recentTrades.size)
    }

    @Test
    fun `후보 id 는 같은 후보면 같다`() {
        val a = DealAnalyzer.candidateId("자이", 84.97, 790_000_000L)
        val b = DealAnalyzer.candidateId("자이", 84.97, 790_000_000L)
        val c = DealAnalyzer.candidateId("자이", 84.97, 780_000_000L)
        assertEquals(a, b)
        assertTrue(a != c)
    }

    @Test
    fun `알림 메시지로 변환해도 같은 숫자`() {
        val records = listOf(record("자이", 84.97, 86_000, "2026-11-18"))
        val group = DealAnalyzer.group(records).first()
        val candidate = DealAnalyzer.candidate(group, 790_000_000L)!!
        val alert = DealAlert.fromCandidate(candidate)
        assertEquals("자이", alert.aptName)
        assertEquals(35, alert.pyeong)
        assertEquals("2026.11.18", alert.baseDate)
        assertEquals(70_000_000L, alert.diffWon)
        assertEquals("7억 9,000만원", alert.priceText())
        assertTrue(alert.comparisonLine().contains("8.1%"))
        assertTrue(alert.comparisonLine().contains("낮음"))
        assertEquals(1, alert.recentTrades.size)
    }

    @Test
    fun `원 표기`() {
        assertEquals("12억 3,000만원", WonFormat.format(1_230_000_000L))
        assertEquals("8,500만원", WonFormat.format(85_000_000L))
        assertEquals("5억원", WonFormat.format(500_000_000L))
        assertEquals("1억 2,300만원", WonFormat.format(123_000_000L))
        assertEquals("9,000원", WonFormat.format(9_000L))
        assertEquals("0원", WonFormat.format(0L))
        assertEquals("0원", WonFormat.format(0L))
        assertNotNull(Bargain.oneDecimal(5.5555))
        assertEquals("5.6", Bargain.oneDecimal(5.5555))
        assertEquals("5", Bargain.oneDecimal(5.0))
    }

    @Test
    fun `실거래가 문자열과 금액 문자열 파싱`() {
        assertEquals(123_000_000L, WonFormat.parseManWon("12,300"))
        assertEquals(85_000_000L, WonFormat.parseManWon("8,500"))
        assertNull(WonFormat.parseManWon(""))
        assertNull(WonFormat.parseManWon("-1"))
        assertEquals(850_000_000L, WonFormat.parseKoreanAmount("8억 5,000"))
        assertEquals(850_000_000L, WonFormat.parseKoreanAmount("8.5억"))
        assertEquals(800_000_000L, WonFormat.parseKoreanAmount("8억"))
        assertEquals(1_230_000_000L, WonFormat.parseWonInput("1,230,000,000"))
    }
}
