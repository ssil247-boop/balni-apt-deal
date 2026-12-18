package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.protocol.DealAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.15 — 시간 경과 후 비정상종료(dataSync 포그라운드 6시간 타임아웃) 수정 검증.
 *
 *  · 안경 연결은 connectedDevice(시간 제한 없음) — 실제 스캔·업데이트 중에만 dataSync 를 잠깐 얹는다
 *  · `onTimeout` 이 오면 크래시 없이 정리하고, 주기 스캔은 WorkManager 예약으로 이어 간다
 *  · 매물 찾기 대기 중에는 포그라운드 서비스를 잡지 않는다
 *  · WorkManager 스캔 예약 지연(체인)이 하루·일주일 간격에서 끊기지 않는다
 *  · 예상치 못한 크래시 요약이 다음 실행 확인용으로 남는다
 */
class V115ForegroundTimeoutTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    // ── 1. 포그라운드 타입 정책 ───────────────────────────────────────

    @Test
    fun `안경 연결만 켜져 있으면 dataSync 없이 connectedDevice 타입만 쓴다`() {
        val d = ForegroundPolicy.decide(glassesLinkOn = true, bluetoothConnectGranted = true, dataSyncWork = false)
        assertTrue(d.hasConnectedDevice)
        assertFalse("안경 연결 대기 중에는 dataSync 6시간 한도를 쓰지 않는다", d.hasDataSync)
        assertEquals(ForegroundPolicy.CONNECTED_DEVICE, d.types)
        assertFalse(d.none)
    }

    @Test
    fun `실제 스캔이나 업데이트 중일 때만 dataSync 를 잠깐 얹는다`() {
        val linkAndScan = ForegroundPolicy.decide(true, true, true)
        assertEquals(ForegroundPolicy.CONNECTED_DEVICE or ForegroundPolicy.DATA_SYNC, linkAndScan.types)
        val scanOnly = ForegroundPolicy.decide(false, true, true)
        assertEquals(ForegroundPolicy.DATA_SYNC, scanOnly.types)
        assertFalse(scanOnly.hasConnectedDevice)
        val idle = ForegroundPolicy.decide(false, true, false)
        assertTrue(idle.none)
        assertEquals(ForegroundPolicy.NONE, idle.types)
    }

    @Test
    fun `BLUETOOTH_CONNECT 권한이 없으면 connectedDevice 타입을 쓰지 않는다`() {
        val noPerm = ForegroundPolicy.decide(glassesLinkOn = true, bluetoothConnectGranted = false, dataSyncWork = false)
        assertFalse(noPerm.hasConnectedDevice)
        assertTrue("권한이 없으면 안경 연결을 시작하지 않으므로 잡을 포그라운드도 없다", noPerm.none)
        assertTrue(noPerm.reason.contains("권한"))
    }

    @Test
    fun `connectedDevice 권한 오류 후에는 dataSync 만 남겨 재시도한다`() {
        val both = ForegroundPolicy.CONNECTED_DEVICE or ForegroundPolicy.DATA_SYNC
        assertEquals(ForegroundPolicy.DATA_SYNC, ForegroundPolicy.fallbackAfterSecurityFailure(both))
        assertEquals(ForegroundPolicy.NONE, ForegroundPolicy.fallbackAfterSecurityFailure(ForegroundPolicy.DATA_SYNC))
        assertEquals(ForegroundPolicy.NONE, ForegroundPolicy.fallbackAfterSecurityFailure(ForegroundPolicy.CONNECTED_DEVICE))
    }

    @Test
    fun `ForegroundServiceStartNotAllowedException 이면 재시도 없이 서비스를 안전 종료한다`() {
        val r = ForegroundPolicy.onStartForegroundFailure(
            ForegroundPolicy.DATA_SYNC, "ForegroundServiceStartNotAllowedException"
        )
        assertTrue(r.stopService)
        assertEquals(ForegroundPolicy.NONE, r.retryTypes)
        val link = ForegroundPolicy.onStartForegroundFailure(
            ForegroundPolicy.CONNECTED_DEVICE, "ForegroundServiceStartNotAllowedException"
        )
        assertTrue(link.stopService)
    }

    @Test
    fun `IllegalStateException 이면 재시도 없이 안전 종료한다`() {
        val r = ForegroundPolicy.onStartForegroundFailure(ForegroundPolicy.DATA_SYNC, "IllegalStateException")
        assertTrue(r.stopService)
        assertEquals(ForegroundPolicy.NONE, r.retryTypes)
    }

    @Test
    fun `SecurityException 이면 dataSync 로 한 번 재시도하고 그것도 실패하면 종료한다`() {
        val both = ForegroundPolicy.CONNECTED_DEVICE or ForegroundPolicy.DATA_SYNC
        val first = ForegroundPolicy.onStartForegroundFailure(both, "SecurityException")
        assertFalse(first.stopService)
        assertEquals(ForegroundPolicy.DATA_SYNC, first.retryTypes)
        val second = ForegroundPolicy.onStartForegroundFailure(ForegroundPolicy.DATA_SYNC, "SecurityException")
        assertTrue("dataSync 까지 실패하면 재시도하지 않고 정리", second.stopService)
        assertEquals(ForegroundPolicy.NONE, second.retryTypes)
    }

    // ── 2. 주기 스캔 대기 중에는 포그라운드를 잡지 않는다 ─────────────

    @Test
    fun `매물 찾기만 켜져 있고 스캔 중이 아니면 포그라운드 서비스가 필요 없다`() {
        val waiting = MonitorState().startScan()
        assertTrue("기존 serviceNeeded 의미는 유지", waiting.serviceNeeded)
        assertFalse("스캔 대기 중에는 dataSync 포그라운드를 붙잡지 않는다", waiting.foregroundNeeded)

        val scanning = waiting.beginScanWork()
        assertTrue("실제 스캔 중에는 잠깐 포그라운드를 쓴다", scanning.foregroundNeeded)
        assertFalse(scanning.endScanWork().foregroundNeeded)

        assertTrue(MonitorState().connectGlasses().foregroundNeeded)
        assertTrue(MonitorState().beginOneShot().foregroundNeeded)
    }

    // ── 3. onTimeout 처리 ─────────────────────────────────────────────

    @Test
    fun `dataSync 타임아웃이 오면 크래시 없이 정리하고 스캔 일정은 WorkManager 로 이어 간다`() {
        val now = 10 * day
        val state = MonitorState(scanActive = true, scanning = true)
        val out = ForegroundPolicy.onSystemTimeout(state, intervalDays = 1, lastScanAtMs = now - 5 * hour, nowMs = now)
        assertTrue(out.stopForeground)
        assertTrue(out.stopSelf)
        assertTrue(out.scanTimedOut)
        assertTrue("주기 스캔이 켜져 있었으면 다음 스캔 예약을 유지", out.rescheduleScan)
        assertEquals(19 * hour, out.nextDelayMs)   // 마지막 스캔 + 24시간까지 남은 19시간
        assertTrue(out.message.contains("이어"))
    }

    @Test
    fun `타임아웃 시점에 이미 스캔 예정 시각이 지났으면 곧바로 다시 잡는다`() {
        val now = 10 * day
        val state = MonitorState(scanActive = true, scanning = true)
        val out = ForegroundPolicy.onSystemTimeout(state, 1, lastScanAtMs = now - 30 * hour, nowMs = now)
        assertTrue(out.rescheduleScan)
        assertEquals(ScanSchedule.RETRY_DELAY_MS, out.nextDelayMs)
    }

    @Test
    fun `주기 스캔이 꺼져 있거나 수동 스캔이면 타임아웃 뒤 예약하지 않는다`() {
        val now = 10 * day
        val off = ForegroundPolicy.onSystemTimeout(MonitorState(glassesLinkOn = true), 1, now - hour, now)
        assertTrue(off.stopForeground && off.stopSelf)
        assertFalse(off.rescheduleScan)
        assertEquals(-1L, off.nextDelayMs)
        assertFalse(off.scanTimedOut)

        val manual = ForegroundPolicy.onSystemTimeout(MonitorState(scanActive = true), 0, now - hour, now)
        assertFalse("간격 0(수동)은 자동 예약이 없다", manual.rescheduleScan)
        assertEquals(-1L, manual.nextDelayMs)
    }

    // ── 4. WorkManager 스캔 예약 지연 ────────────────────────────────

    @Test
    fun `다음 스캔 지연은 마지막 스캔 더하기 간격이다`() {
        val now = 100 * day
        assertEquals(day, ScanSchedule.nextScanDelayMs(now, now, 1))
        assertEquals(7 * day, ScanSchedule.nextScanDelayMs(now, now, 7))
        assertEquals(3 * day, ScanSchedule.nextScanDelayMs(now, now, 3))
        assertEquals(12 * hour, ScanSchedule.nextScanDelayMs(now, now - 12 * hour, 1))
        assertEquals(ScanSchedule.RETRY_DELAY_MS, ScanSchedule.nextScanDelayMs(now, 0L, 1))
        assertEquals(ScanSchedule.RETRY_DELAY_MS, ScanSchedule.nextScanDelayMs(now, now - 25 * hour, 1))
        assertEquals(-1L, ScanSchedule.nextScanDelayMs(now, now, 0))
        assertEquals(ScanSchedule.FIRST_SCAN_DELAY_MS, ScanSchedule.firstScanDelayMs())
    }

    @Test
    fun `스캔이 실패하거나 설정이 비어 있어도 다음 예약은 10초 루프가 아니라 간격 뒤에 잡는다`() {
        assertEquals(day, ScanSchedule.delayAfterRun(1))
        assertEquals(7 * day, ScanSchedule.delayAfterRun(7))
        assertEquals(3 * day, ScanSchedule.delayAfterRun(3))
        assertEquals(-1L, ScanSchedule.delayAfterRun(0))
    }

    @Test
    fun `WorkManager 스캔 체인이 끊기지 않고 하루 간격으로 이어진다`() {
        // 「매물 찾기 시작」 → 첫 스캔(3초 뒤) → 끝나면 다음 스캔을 간격만큼 뒤로 예약 → 반복
        val scans = ArrayList<Long>()
        var now = 0L
        var delay = ScanSchedule.firstScanDelayMs()
        while (now + delay <= 7 * day + 60_000L) {
            now += delay
            scans.add(now)
            delay = ScanSchedule.nextScanDelayMs(now, now, 1)
        }
        assertEquals("7일 동안 첫 스캔 포함 8번", 8, scans.size)
        assertEquals(3_000L, scans.first())
        for (i in 1 until scans.size) {
            assertEquals(day, scans[i] - scans[i - 1])
        }
    }

    @Test
    fun `6시간 타임아웃이 중간에 나도 다음 스캔 예약이 이어져 스케줄이 끊기지 않는다`() {
        val first = ScanSchedule.firstScanDelayMs()
        // 첫 스캔 뒤 6시간에 dataSync 타임아웃 상황
        val timeoutAt = first + 6 * hour
        val out = ForegroundPolicy.onSystemTimeout(
            MonitorState(scanActive = true, scanning = true),
            intervalDays = 1,
            lastScanAtMs = first,
            nowMs = timeoutAt
        )
        assertTrue(out.rescheduleScan)
        val next = timeoutAt + out.nextDelayMs
        assertEquals("다음 스캔은 첫 스캔 + 24시간", first + day, next)
    }

    // ── 5. 크래시 기록 ────────────────────────────────────────────────

    @Test
    fun `치명 예외 요약에 시각 스레드 예외 클래스 메시지 스택이 담긴다`() {
        val error = IllegalStateException("Foreground service of type dataSync timed out")
        val summary = CrashRecorder.summarize("main", error, 1_797_000_000_000L)
        assertTrue(summary.contains("main"))
        assertTrue(summary.contains("IllegalStateException"))
        assertTrue(summary.contains("Foreground service of type dataSync timed out"))
        assertTrue(summary.contains("at "))
        assertTrue(summary.length <= CrashRecorder.MAX_CHARS)
        assertTrue(CrashRecorder.summarize("x", null, 0L).contains("알 수 없는 오류"))
    }

    @Test
    fun `치명 예외 요약은 원인 예외와 프레임 수를 줄여 담는다`() {
        val cause = RuntimeException("root cause")
        val error = IllegalStateException("wrapper", cause)
        val summary = CrashRecorder.summarize("DealMonitor", error, 0L)
        assertTrue(summary.contains("원인: RuntimeException: root cause"))
        val frameCount = summary.lines().count { it.trim().startsWith("at ") }
        assertTrue(frameCount <= CrashRecorder.MAX_FRAMES)
    }

    // ── 6. 스캔 결과 합치기 ───────────────────────────────────────────
    private fun alert(id: String, timeMs: Long) = DealAlert(
        id = id, aptName = "호반써밋1차", excluUseAr = 84.97, pyeong = 35, typeLabel = "34A",
        askingWon = 720_000_000, baseWon = 860_000_000, baseDate = "2026.12.05",
        diffWon = 140_000_000, diffPct = 16.3, timeMs = timeMs
    )

    @Test
    fun `스캔 결과 합치기는 중복을 합치고 최신순 20건까지만 남긴다`() {
        val old = (1..15).map { alert("old-$it", it.toLong()) }
        val new = (1..10).map { alert("new-$it", 100L + it) } + (1..10).map { alert("old-$it", it.toLong()) }
        val merged = ScanRunner.mergeAlerts(old, new)
        assertEquals(20, merged.size)
        assertEquals("new-10", merged.first().id)               // 가장 최근
        assertEquals(20, merged.map { it.id }.toSet().size)      // 중복 없음
        assertEquals(merged.map { it.timeMs }.sortedDescending(), merged.map { it.timeMs })
    }

    // ── 7. 7일 시뮬레이션: dataSync 한도(6시간)를 소진하지 않는다 ──────

    @Test
    fun `7일 동안 매물 찾기를 돌려도 dataSync 점유가 하루 6시간 한도와 무관하게 아주 짧다`() {
        val scanDuration = 2 * minute          // 스캔 한 번에 포그라운드로 잡는 시간 (넉넉히 2분)
        var t = ScanSchedule.firstScanDelayMs()
        var scans = 0
        var maxDailyDataSync = 0L
        while (t < 7 * day) {
            scans++
            // 스캔 중에만 dataSync 가 붙고, 그 사이 대기 구간에서는 dataSync 가 꺼져 있다
            val duringScan = ForegroundPolicy.decide(true, true, dataSyncWork = true)
            assertTrue(duringScan.hasDataSync && duringScan.hasConnectedDevice)
            val idle = ForegroundPolicy.decide(true, true, dataSyncWork = false)
            assertTrue(idle.hasConnectedDevice)
            assertFalse("스캔 사이 대기 중에는 dataSync 6시간 타이머가 돌지 않는다", idle.hasDataSync)
            // 매물 찾기만 켜고 안경을 연결하지 않았을 때: 스캔 중에만 dataSync, 대기 중에는 포그라운드 없음
            assertTrue(ForegroundPolicy.decide(false, true, true).hasDataSync)
            assertTrue(ForegroundPolicy.decide(false, true, false).none)
            maxDailyDataSync = maxOf(maxDailyDataSync, scanDuration)
            val scanEnd = t + scanDuration
            // WorkManager: 스캔이 끝나면 다음 스캔을 간격만큼 뒤로 예약한다
            t = scanEnd + ScanSchedule.nextScanDelayMs(scanEnd, scanEnd, 1)
        }
        assertEquals("7일 안에 7번 스캔", 7, scans)
        assertTrue("하루 dataSync 점유(2분)는 6시간(360분) 한도보다 훨씬 짧다", maxDailyDataSync < 6 * hour)
    }
}
