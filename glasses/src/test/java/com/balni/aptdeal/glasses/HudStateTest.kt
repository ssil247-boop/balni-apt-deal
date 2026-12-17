package com.balni.aptdeal.glasses

import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.ScanStatus
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.voice.VoiceCommand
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

    // ── v1.2: 음성 제어 ──────────────────────────────────────────

    @Test
    fun `폰에서 음성 제어를 켜면 안경 한 번 탭이 음성 명령이 된다`() {
        assertFalse(HudState().voiceEnabled)
        val on = HudState().withSettings(voiceEnabled = true)
        assertTrue(on.voiceEnabled)
        assertFalse(on.withSettings(voiceEnabled = false).voiceEnabled)
    }

    @Test
    fun `음성 명령 다음은 다음 알림으로 넘어간다`() {
        var state = HudState()
            .withAlert(alert("a"))
            .withAlert(alert("b"))
            .withSettings(voiceEnabled = true)
        assertEquals("b", state.current?.id)
        state = state.applyVoiceCommand(VoiceCommand.NEXT)
        assertEquals("a", state.current?.id)
        // 알림이 하나뿐이면 그대로
        val single = HudState().withAlert(alert("a")).applyVoiceCommand(VoiceCommand.NEXT)
        assertEquals("a", single.current?.id)
    }

    @Test
    fun `음성 명령 상세와 요약은 화면 모드를 바꾼다`() {
        val state = HudState().withAlert(alert("a"))
        assertTrue(state.applyVoiceCommand(VoiceCommand.DETAIL).detail)
        assertFalse(state.applyVoiceCommand(VoiceCommand.DETAIL).applyVoiceCommand(VoiceCommand.SUMMARY).detail)
        // 스캔·종료는 폰이 처리하므로 안경 화면은 그대로
        assertEquals(state, state.applyVoiceCommand(VoiceCommand.SCAN))
    }

    @Test
    fun `듣는 중 표시가 뜨고 알아들으면 확인 문구와 동작이 함께 적용된다`() {
        var state = HudState().withAlert(alert("a")).withAlert(alert("b"))
        state = state.withVoiceStatus(VoiceStatus.listening())
        assertEquals(VoiceStatus.STATE_LISTENING, state.voiceState)
        assertEquals("듣는 중...", state.voiceText)

        state = state.withVoiceStatus(VoiceStatus.recognized(VoiceCommand.NEXT.key, "다음 매물"))
        assertEquals(VoiceStatus.STATE_RECOGNIZED, state.voiceState)
        assertEquals("다음 매물", state.voiceText)
        assertEquals("a", state.current?.id)

        state = state.clearVoice()
        assertEquals("", state.voiceText)
        assertEquals("", state.voiceState)
    }

    @Test
    fun `못 알아들으면 오류 문구를 보여 준다`() {
        val state = HudState().withVoiceStatus(VoiceStatus.error("다시 말씀해 주세요"))
        assertEquals(VoiceStatus.STATE_ERROR, state.voiceState)
        assertEquals("다시 말씀해 주세요", state.voiceText)
        // idle 을 받으면 지운다
        assertEquals("", state.withVoiceStatus(VoiceStatus.idle()).voiceText)
    }

    @Test
    fun `폰에서 켠 음성 제어 설정이 SPP 메시지로 안경에 전달된다`() {
        // 폰이 보내는 한 줄 → 안경이 읽어 화면 상태에 적용하는 전체 경로
        val fromPhone = DealCodec.encodeSettings(SettingsMessage(voiceEnabled = true))
        assertEquals("settings", DealCodec.typeOf(fromPhone))
        val settings = DealCodec.decodeSettings(fromPhone)!!
        assertTrue(settings.voiceEnabled)
        val state = HudState().withSettings(settings.voiceEnabled)
        assertTrue(state.voiceEnabled)

        val offLine = DealCodec.encodeSettings(SettingsMessage(voiceEnabled = false))
        assertFalse(HudState().withSettings(DealCodec.decodeSettings(offLine)!!.voiceEnabled).voiceEnabled)
    }

    @Test
    fun `펌업 진행률 안내는 notice 로 보여 준다`() {
        val state = HudState().withNotice("안경 앱 업데이트 중 45%")
        assertEquals("안경 앱 업데이트 중 45%", state.notice)
        // 연결 중지(clear)를 받으면 안내도 지운다
        assertEquals("", state.cleared().notice)
    }
}
