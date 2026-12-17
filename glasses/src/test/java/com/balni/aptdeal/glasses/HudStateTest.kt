package com.balni.aptdeal.glasses

import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HudStateTest {

    private fun alert(id: String, name: String = "단지$id") =
        DealAlert.sample().copy(id = id, aptName = name)

    @Test
    fun `새 알림이 오면 맨 앞에 서고 그 알림을 보여 준다`() {
        var state = HudState()
        state = state.withAlert(alert("a"))
        state = state.withAlert(alert("b"))
        assertEquals(2, state.alerts.size)
        assertEquals("b", state.current?.id)
        assertEquals(0, state.index)
        assertFalse(state.detail)
    }

    @Test
    fun `같은 알림이 다시 와도 중복되지 않는다`() {
        var state = HudState().withAlert(alert("a")).withAlert(alert("b"))
        state = state.withAlert(alert("a"))
        assertEquals(2, state.alerts.size)
        assertEquals("a", state.current?.id)
    }

    @Test
    fun `한 번 탭은 다음 알림으로 돌고 마지막에서 처음으로 돌아온다`() {
        var state = HudState().withAlert(alert("a")).withAlert(alert("b")).withAlert(alert("c"))
        assertEquals("c", state.current?.id)
        state = state.next()
        assertEquals("b", state.current?.id)
        state = state.next().next()
        assertEquals("c", state.current?.id)
        // 알림이 없으면 아무 일도 없다
        val empty = HudState().next()
        assertEquals(0, empty.alerts.size)
    }

    @Test
    fun `길게 누르면 요약과 상세를 오간다`() {
        var state = HudState().withAlert(alert("a"))
        assertFalse(state.detail)
        state = state.toggleDetail()
        assertTrue(state.detail)
        state = state.toggleDetail()
        assertFalse(state.detail)
    }

    @Test
    fun `알림은 최대 20건까지만 보관한다`() {
        var state = HudState()
        for (i in 1..25) state = state.withAlert(alert("id$i"))
        assertEquals(HudState.MAX_ALERTS, state.alerts.size)
        assertEquals("id25", state.current?.id)
    }

    @Test
    fun `스캔 상태와 연결 상태를 반영한다`() {
        val state = HudState().withStatus(ScanStatus(scanLabel = "15분", count = 2)).copy(btConnected = true)
        assertEquals("15분", state.status.scanLabel)
        assertTrue(state.btConnected)
        // 알림이 없으면 화면은 대기 상태
        assertEquals(null, state.current)
    }

    @Test
    fun `폰의 연결 중지 clear 를 받으면 알림을 비우고 대기 화면으로 돌아간다`() {
        var state = HudState()
            .withAlert(alert("a"))
            .withAlert(alert("b"))
            .withStatus(ScanStatus(scanLabel = "15분", count = 2))
            .copy(btConnected = true)
        state = state.toggleDetail()
        assertTrue(state.detail)

        state = state.cleared()
        assertTrue(state.alerts.isEmpty())
        assertEquals(0, state.index)
        assertFalse(state.detail)
        assertEquals("", state.closingMessage)
        // 연결·상태 정보는 그대로 두고 알림만 비운다
        assertTrue(state.btConnected)
        assertEquals("15분", state.status.scanLabel)
        assertEquals(null, state.current)
    }
}
