package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.TradeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.9 — **실거래가 정확도 근본 수정**을 고정하는 테스트.
 *
 * 성실님 지적: 「부동산앱 아직도 실거래가 틀려. 너 자꾸 왜그래?」
 *  · 1층·저층 한 건이 기준가를 끌어내림
 *  · 상한 이상치(특수관계·오타로 튀는 거래)를 안 걸러 기준가가 높아짐
 *  · 59.84㎡·59.93㎡ 같은 같은 타입이 0.1㎡ 단위로 쪼개져 표본이 부족
 *  · 한 건짜리 급매 거래가 그 달의 시세처럼 보임
 */
class V19AccuracyTest {

    private fun record(
        name: String,
        area: Double,
        manWon: Long,
        date: String,
        floor: Int = 5,
        canceled: Boolean = false,
        dealingGbn: String = "중개거래",
        umdNm: String = "청라동"
    ) = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        floor = floor,
        umdNm = umdNm,
        dealingGbn = dealingGbn,
        canceled = canceled
    )

    // ── 1. 양방향 이상치 ────────────────────────────────────────────

    @Test
    fun `중위가보다 40퍼센트 이상 높은 거래도 기준가에서 뺀다`() {
        val base = listOf(
            record("자이", 84.97, 90_000, "2026-08-10"),
            record("자이", 84.97, 91_000, "2026-09-10"),
            record("자이", 84.97, 92_000, "2026-10-10"),
            record("자이", 84.97, 93_000, "2026-11-10")
        )
        // 39% 높은 12억 8,000만원은 남고, 41% 높은 13억은 빠진다 (중위 9억 2,000만원)
        assertEquals(5, DealAnalyzer.withoutAbnormalOutliers(base + record("자이", 84.97, 128_000, "2026-11-20")).size)
        assertEquals(4, DealAnalyzer.withoutAbnormalOutliers(base + record("자이", 84.97, 130_000, "2026-11-20")).size)
    }

    @Test
    fun `상한 이상치는 표본이 2건이면 적용하지 않는다`() {
        // 두 값의 중간이 중위값이라 상한 규칙을 쓰면 정상 거래까지 빠진다
        val two = listOf(
            record("자이", 84.97, 100_000, "2026-09-01"),
            record("자이", 84.97, 130_000, "2026-11-01")
        )
        assertEquals(2, DealAnalyzer.withoutAbnormalOutliers(two).size)
    }

    // ── 2. 1층·저층 방어 ────────────────────────────────────────────

    @Test
    fun `1층 거래 한 건이 기준 실거래가를 끌어내리지 않는다`() {
        val records = listOf(
            record("자이", 84.97, 80_000, "2026-12-01", floor = 1),   // 1층 급처분
            record("자이", 84.97, 97_000, "2026-10-05", floor = 3),
            record("자이", 84.97, 98_000, "2026-11-18", floor = 10),
            record("자이", 84.97, 99_000, "2026-09-20", floor = 5)
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(980_000_000L, bm.priceWon)
        assertEquals(LocalDate.parse("2026-11-18"), bm.date)
        assertEquals(3, bm.sampleCount)          // 1층은 기준가 표본에서 빠진다
    }

    @Test
    fun `모두 1층이면 1층 거래를 그대로 쓴다`() {
        val records = listOf(
            record("자이", 84.97, 95_000, "2026-11-01", floor = 1),
            record("자이", 84.97, 96_000, "2026-12-01", floor = 1)
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(960_000_000L, bm.priceWon)
        assertEquals(LocalDate.parse("2026-12-01"), bm.date)
    }

    // ── 3. 최근 3개월 중위값 ───────────────────────────────────────

    @Test
    fun `마지막 한 건이 급매여도 최근 3개월 중위값을 기준가로 쓴다`() {
        val records = listOf(
            record("자이", 84.97, 100_000, "2026-10-01"),
            record("자이", 84.97, 100_000, "2026-11-01"),
            record("자이", 84.97, 85_000, "2026-12-01")   // 15% 급매 — 25% 상한 안이라 남는다
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(1_000_000_000L, bm.priceWon)          // 중위값
        assertEquals(LocalDate.parse("2026-12-01"), bm.date)   // 날짜는 마지막 정상 거래일
        assertEquals(1_000_000_000L, bm.medianWon)
    }

    @Test
    fun `마지막 거래가가 중위값 3퍼센트 안이면 실제 거래 금액을 쓴다`() {
        val records = listOf(
            record("자이", 84.97, 100_000, "2026-10-01"),
            record("자이", 84.97, 100_000, "2026-11-01"),
            record("자이", 84.97, 102_000, "2026-12-01")   // 2% 높음 — 반올림 오차 안
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(1_020_000_000L, bm.priceWon)
        assertEquals(LocalDate.parse("2026-12-01"), bm.date)
    }

    @Test
    fun `3개월 밖 거래는 중위값 계산에서 뺀다`() {
        val records = listOf(
            record("자이", 84.97, 98_000, "2026-05-01"),   // 7개월 전 — 최근 3개월 중위값에서 빠진다
            record("자이", 84.97, 99_000, "2026-10-01"),
            record("자이", 84.97, 100_000, "2026-11-01"),
            record("자이", 84.97, 101_000, "2026-12-01")
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(1_010_000_000L, bm.priceWon)
        // 참고용 기간 중위값은 이상치를 뺀 전체 거래로 계산한다 (98,000·99,000·100,000·101,000 → 99,500만원)
        assertEquals(995_000_000L, bm.medianWon)
    }

    // ── 4. 면적 1㎡ 묶음 ───────────────────────────────────────────

    @Test
    fun `59_84제곱미터와 59_93제곱미터는 같은 타입으로 묶인다`() {
        val records = listOf(
            record("자이", 59.84, 60_000, "2026-10-02"),
            record("자이", 59.93, 61_000, "2026-11-02"),
            record("자이", 84.97, 85_000, "2026-11-20")
        )
        val groups = DealAnalyzer.group(records)
        assertEquals(2, groups.size)                       // 59㎡대 하나 + 84㎡ 하나
        val small = groups.first { it.excluUseAr < 70.0 }
        assertEquals(2, small.records.size)
        // 6,000만원·6,100만원 — 마지막 거래가(6,100만원)와 중위값(6,050만원)이 1% 안이라 실제 거래가를 쓴다
        assertEquals(610_000_000L, DealAnalyzer.benchmark(small.records)!!.priceWon)
    }

    @Test
    fun `해제 거래와 직거래는 여전히 빠진다`() {
        val records = listOf(
            record("자이", 84.97, 100_000, "2026-11-01"),
            record("자이", 84.97, 8_900, "2026-11-20", canceled = true),
            record("자이", 84.97, 20_000, "2026-12-01", dealingGbn = "직거래")
        )
        val bm = DealAnalyzer.benchmark(records)!!
        assertEquals(1_000_000_000L, bm.priceWon)
        assertEquals(1, bm.sampleCount)
        assertFalse(DealAnalyzer.usable(records).any { it.canceled })
        assertTrue(DealAnalyzer.usable(records).none { it.isDirectDeal })
    }
}
