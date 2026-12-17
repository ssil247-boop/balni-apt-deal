package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.ScanInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.4 — 일 단위 자동 스캔 스케줄 시뮬레이션.
 *
 * [DealMonitorService] 티커가 15초마다 부르는 [ScanSchedule] 함수 그대로, 시계를 앞으로 돌려
 * 「하루·일주일·수동입력 N일·끄기」에서 스캔이 몇 번·얼마 간격으로 도는지 확인한다.
 */
class ScanScheduleSimulationTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    /** 가상 시계: 첫 스캔 지연(3초)부터 [horizonMs] 까지 15초 티커로 돌며 스캔한 시각들 */
    private fun simulate(days: Int, horizonMs: Long): List<Long> {
        val scans = ArrayList<Long>()
        var now = ScanSchedule.FIRST_SCAN_DELAY_MS
        var next = ScanSchedule.firstScanAt(0L)
        while (now <= horizonMs) {
            if (ScanSchedule.isDue(now, next, days)) {
                scans.add(now)
                next = ScanSchedule.nextScanAt(now, days)
            }
            now += ScanSchedule.TICK_MS
        }
        return scans
    }

    @Test
    fun `간격은 일 단위 밀리초로 계산한다`() {
        assertEquals(day, ScanSchedule.intervalMillis(1))
        assertEquals(7 * day, ScanSchedule.intervalMillis(7))
        assertEquals(3 * day, ScanSchedule.intervalMillis(3))
        assertEquals(30 * day, ScanSchedule.intervalMillis(30))
        assertEquals(365 * day, ScanSchedule.intervalMillis(365))
        assertEquals(0L, ScanSchedule.intervalMillis(0))
        // 시작 직후 3초 뒤 첫 스캔
        assertEquals(3_000L, ScanSchedule.firstScanAt(0L))
        assertEquals(1_003_000L, ScanSchedule.firstScanAt(1_000_000L))
    }

    @Test
    fun `하루 간격이면 10일 동안 10번 스캔한다`() {
        val scans = simulate(days = 1, horizonMs = 10 * day)
        assertEquals(10, scans.size)
        // 첫 스캔은 시작 직후, 이후 24시간마다 (± 티커 15초)
        assertEquals(3_000L, scans.first())
        for (i in 1 until scans.size) {
            val gap = scans[i] - scans[i - 1]
            assertTrue("${i}번째 간격 $gap", gap in day..(day + ScanSchedule.TICK_MS))
        }
    }

    @Test
    fun `일주일 간격이면 30일 동안 5번 스캔한다`() {
        val scans = simulate(days = 7, horizonMs = 30 * day)
        // 시작 직후 + 7·14·21·28일차
        assertEquals(5, scans.size)
        for (i in 1 until scans.size) {
            val gap = scans[i] - scans[i - 1]
            assertTrue("7일 간격 $gap", gap in 7 * day..(7 * day + ScanSchedule.TICK_MS))
        }
    }

    @Test
    fun `수동입력 3일 간격도 정확히 72시간마다 돈다`() {
        val scans = simulate(days = 3, horizonMs = 10 * day)
        // 시작 직후 + 3·6·9일차
        assertEquals(4, scans.size)
        assertEquals(3_000L, scans.first())
        for (i in 1 until scans.size) {
            val gap = scans[i] - scans[i - 1]
            assertTrue("3일 간격 $gap", gap in 3 * day..(3 * day + ScanSchedule.TICK_MS))
        }
    }

    @Test
    fun `365일 간격도 스케줄이 무너지지 않는다`() {
        val oneYear = 365 * day
        assertEquals(oneYear, ScanSchedule.intervalMillis(365))
        val scans = simulate(days = 365, horizonMs = 2 * oneYear)
        // 시작 직후 1번 + 365일 뒤 1번
        assertEquals(2, scans.size)
        val gap = scans[1] - scans[0]
        assertTrue("1년 간격 $gap", gap in oneYear..(oneYear + ScanSchedule.TICK_MS))
    }

    @Test
    fun `끄기 0일이면 자동 스캔이 한 번도 돌지 않는다`() {
        assertFalse(ScanSchedule.enabled(0))
        assertTrue(ScanSchedule.enabled(1))
        val scans = simulate(days = 0, horizonMs = 30 * day)
        assertTrue("끄기 상태에서 자동 스캔이 돌면 안 된다", scans.isEmpty())
        assertEquals(Long.MAX_VALUE, ScanSchedule.nextScanAt(0L, 0))
        assertFalse(ScanSchedule.isDue(100 * day, 0L, 0))
        // 음수도 끄기와 같다
        assertTrue(simulate(days = -5, horizonMs = 10 * day).isEmpty())
    }

    @Test
    fun `간격을 바꾸면 지금부터 새 간격으로 다시 잡는다`() {
        val now = 5 * day
        // 1일 → 7일로 바꾸면 다음 스캔은 지금부터 7일 뒤 (남은 1일을 기다리지 않는다)
        assertEquals(now + 7 * day, ScanSchedule.reschedule(now, 7))
        // 7일 → 1일로 바꾸면 1일 뒤
        assertEquals(now + day, ScanSchedule.reschedule(now, 1))
        // 끄기로 바꾸면 다시 오지 않는다
        assertEquals(Long.MAX_VALUE, ScanSchedule.reschedule(now, 0))
    }

    @Test
    fun `스캔 뒤 다음 시각은 스캔 시각 기준으로 쌓이지 않는다`() {
        // 스캔이 늦게 끝나도(티커가 늦게 돌아도) 다음 스캔은 '지금'부터 새 간격
        val scannedAt = 60 * day
        val next = ScanSchedule.nextScanAt(scannedAt, 1)
        assertEquals(scannedAt + day, next)
        assertFalse(ScanSchedule.isDue(scannedAt + day - 1, next, 1))
        assertTrue(ScanSchedule.isDue(scannedAt + day, next, 1))
    }

    @Test
    fun `간격 문구가 폰 상태줄과 같다`() {
        assertEquals("24시간마다", ScanSchedule.intervalText(1))
        assertEquals("168시간마다", ScanSchedule.intervalText(7))
        assertEquals("72시간마다", ScanSchedule.intervalText(3))
        assertEquals("자동 스캔 꺼짐", ScanSchedule.intervalText(0))
        // 폰 상태줄·안경 상태줄과 같은 문구 규칙을 쓴다
        assertEquals("7일 간격", ScanInterval.intervalLabel(7))
        assertEquals("1일", ScanInterval.label(1))
    }
}
