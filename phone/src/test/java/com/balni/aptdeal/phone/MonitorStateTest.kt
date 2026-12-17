package com.balni.aptdeal.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1 — 안경 연결(SPP 서버)과 매물 찾기(주기 스캔)의 독립 상태 전이 검사.
 *  · 안경만 연결/중지
 *  · 매물 찾기만 시작/종료
 *  · 둘 다 켰을 때 한쪽만 꺼도 다른 쪽이 유지되는지
 *  · 모두 꺼졌을 때 서비스 정리(stopAll)까지 가는지
 */
class MonitorStateTest {

    @Test
    fun `처음에는 안경 미연결이고 매물 찾기도 꺼져 있다`() {
        val s = MonitorState()
        assertFalse(s.glassesLinkOn)
        assertFalse(s.scanActive)
        assertFalse(s.serviceNeeded)
        assertEquals("안경 미연결", s.glassesLabel)
        assertEquals("안경 미연결 · 매물 찾기 꺼짐", s.statusLine(15))
    }

    @Test
    fun `안경 연결만 켜면 매물 찾기는 꺼진 채로 연결 대기와 연결됨을 오간다`() {
        var s = MonitorState().connectGlasses()
        assertTrue(s.glassesLinkOn)
        assertFalse(s.scanActive)                 // 매물 찾기는 켜지지 않는다
        assertTrue(s.serviceNeeded)               // 안경 연결만으로 전경 서비스 유지
        assertEquals("안경 연결 대기 중", s.glassesLabel)
        assertEquals("안경 연결 대기 중 · 매물 찾기 꺼짐", s.statusLine(15))

        s = s.onClientCount(1)
        assertEquals("안경 연결됨 (1대)", s.glassesLabel)
        assertTrue(s.glassesLinkOn)

        // 연결 중지 → 안경 미연결, 남은 작업 없음 → 서비스 정리 조건
        s = s.stopGlasses()
        assertFalse(s.glassesLinkOn)
        assertEquals(0, s.glassesCount)
        assertEquals("안경 미연결", s.glassesLabel)
        assertFalse(s.serviceNeeded)
    }

    @Test
    fun `매물 찾기만 시작하면 안경 미연결 상태로 스캔만 돈다`() {
        var s = MonitorState().startScan()
        assertTrue(s.scanActive)
        assertFalse(s.glassesLinkOn)
        assertTrue(s.serviceNeeded)
        assertEquals("안경 미연결", s.glassesLabel)
        assertEquals("매물 찾는 중 · 15분 간격", s.scanLabel(15))
        assertEquals("안경 미연결 · 매물 찾는 중 · 15분 간격", s.statusLine(15))
        // 수동 스캔(간격 0)
        assertEquals("매물 찾는 중 · 수동 스캔", s.scanLabel(0))

        s = s.stopScan()
        assertFalse(s.scanActive)
        assertFalse(s.serviceNeeded)
        assertEquals("안경 미연결 · 매물 찾기 꺼짐", s.statusLine(15))
    }

    @Test
    fun `둘 다 켜면 한쪽만 꺼도 나머지는 유지된다`() {
        var s = MonitorState().connectGlasses().onClientCount(1).startScan()
        assertEquals("안경 연결됨 (1대) · 매물 찾는 중 · 15분 간격", s.statusLine(15))
        assertTrue(s.serviceNeeded)

        // 매물 찾기만 종료 → 안경 연결은 유지
        s = s.stopScan()
        assertFalse(s.scanActive)
        assertTrue(s.glassesLinkOn)
        assertEquals(1, s.glassesCount)
        assertTrue(s.serviceNeeded)
        assertEquals("안경 연결됨 (1대) · 매물 찾기 꺼짐", s.statusLine(15))

        // 다시 매물 찾기 시작 → 안경 연결 유지한 채 둘 다
        s = s.startScan()
        assertTrue(s.scanActive && s.glassesLinkOn)

        // 연결 중지만 → 매물 찾기는 계속
        s = s.stopGlasses()
        assertFalse(s.glassesLinkOn)
        assertTrue(s.scanActive)
        assertTrue(s.serviceNeeded)
        assertEquals("안경 미연결 · 매물 찾는 중 · 15분 간격", s.statusLine(15))
    }

    @Test
    fun `안경 연결이 꺼져 있으면 접속 대수는 0으로 본다`() {
        val s = MonitorState().onClientCount(3)
        assertEquals(0, s.glassesCount)
        assertEquals("안경 미연결", s.glassesLabel)
        // 연결된 뒤 여러 대가 붙으면 그 수를 표시
        val two = MonitorState().connectGlasses().onClientCount(2)
        assertEquals("안경 연결됨 (2대)", two.glassesLabel)
    }

    @Test
    fun `임시 작업은 서비스를 잠깐 살리고 끝나면 정리 조건으로 돌아간다`() {
        var s = MonitorState()
        s = s.beginOneShot()                      // 지금 한 번 스캔 / 테스트 알림
        assertTrue(s.serviceNeeded)
        assertFalse(s.scanActive)                 // 주기 스캔은 켜지지 않는다
        s = s.endOneShot()
        assertFalse(s.serviceNeeded)

        // 스캔 작업 중 표시는 서비스 유지 조건이 아니고, 정리 시 함께 내려간다
        s = s.beginScanWork()
        assertTrue(s.scanning)
        s = s.endScanWork()
        assertFalse(s.scanning)

        // begin/end 짝이 어긋나도 음수가 되지 않는다
        assertEquals(0, MonitorState().endOneShot().oneShotPending)
    }

    @Test
    fun `정리하면 안경 연결·매물 찾기·스캔 작업이 모두 꺼진다`() {
        val active = MonitorState()
            .connectGlasses()
            .onClientCount(1)
            .startScan()
            .beginScanWork()
            .beginOneShot()
        assertTrue(active.serviceNeeded)

        val cleared = active.stopAll()
        assertEquals(MonitorState(), cleared)
        assertFalse(cleared.glassesLinkOn)
        assertFalse(cleared.scanActive)
        assertFalse(cleared.scanning)
        assertEquals(0, cleared.glassesCount)
        assertEquals(0, cleared.oneShotPending)
        assertFalse(cleared.serviceNeeded)
        assertEquals("안경 미연결 · 매물 찾기 꺼짐", cleared.statusLine(15))
    }
}
