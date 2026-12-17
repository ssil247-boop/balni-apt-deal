package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.protocol.ApkResult
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.GlassesVersion
import com.balni.aptdeal.shared.protocol.Protocol
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.voice.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2 — 음성 명령·설정·버전 교환 메시지의 JSON 왕복 검사.
 * 폰과 안경이 주고받는 한 줄짜리 메시지가 앱 버전과 무관하게 안전하게 읽혀야 한다.
 */
class VoiceProtocolTest {

    @Test
    fun `안경이 보내는 version_info 와 폰의 해석`() {
        val line = DealCodec.encodeVersionInfo(GlassesVersion(3, "1.2"))
        assertEquals(Protocol.MessageType.VERSION_INFO, DealCodec.typeOf(line))
        assertTrue(line.contains("\"ver\":3"))
        val decoded = DealCodec.decodeVersionInfo(line)
        assertNotNull(decoded)
        assertEquals(3, decoded!!.versionCode)
        assertEquals("1.2", decoded.versionName)
    }

    @Test
    fun `폰이 보내는 설정으로 안경 음성 제어를 켜고 끈다`() {
        val on = DealCodec.encodeSettings(SettingsMessage(voiceEnabled = true))
        assertEquals(Protocol.MessageType.SETTINGS, DealCodec.typeOf(on))
        assertTrue(on.contains("\"voiceOn\":true"))
        assertTrue(DealCodec.decodeSettings(on)!!.voiceEnabled)

        val off = DealCodec.encodeSettings(SettingsMessage(voiceEnabled = false))
        assertFalse(DealCodec.decodeSettings(off)!!.voiceEnabled)
    }

    @Test
    fun `음성 시작과 상태 메시지`() {
        val start = DealCodec.encodeVoiceStart()
        assertEquals(Protocol.MessageType.VOICE_START, DealCodec.typeOf(start))
        assertEquals("voice_start", DealCodec.typeOf(start))

        val listening = DealCodec.encodeVoiceStatus(VoiceStatus.listening())
        assertEquals("listening", DealCodec.decodeVoiceStatus(listening)!!.state)
        assertEquals("듣는 중...", DealCodec.decodeVoiceStatus(listening)!!.text)

        val recognized = DealCodec.encodeVoiceStatus(
            VoiceStatus.recognized(VoiceCommand.NEXT.key, VoiceCommand.NEXT.confirmation())
        )
        val decoded = DealCodec.decodeVoiceStatus(recognized)!!
        assertEquals(VoiceStatus.STATE_RECOGNIZED, decoded.state)
        assertEquals("next", decoded.command)
        assertEquals("다음 매물", decoded.text)

        val error = DealCodec.encodeVoiceStatus(VoiceStatus.error("다시 말씀해 주세요"))
        assertEquals(VoiceStatus.STATE_ERROR, DealCodec.decodeVoiceStatus(error)!!.state)
    }

    @Test
    fun `음성 상태에 특수문자가 있어도 깨지지 않는다`() {
        val text = "\"다음\" & '상세' · 줄바꿈\n포함"
        val line = DealCodec.encodeVoiceStatus(VoiceStatus.error(text))
        assertEquals(text, DealCodec.decodeVoiceStatus(line)!!.text)
        assertFalse(line.contains("\n"))
    }

    @Test
    fun `안경의 펌업 결과 왕복`() {
        val ok = DealCodec.encodeApkResult(ApkResult(true, "안경 앱 준비 완료 (7380814B)"))
        assertEquals(Protocol.MessageType.APK_RESULT, DealCodec.typeOf(ok))
        assertTrue(DealCodec.decodeApkResult(ok)!!.ok)
        assertEquals("안경 앱 준비 완료 (7380814B)", DealCodec.decodeApkResult(ok)!!.message)

        val fail = DealCodec.encodeApkResult(ApkResult(false, "SHA-256 불일치"))
        assertFalse(DealCodec.decodeApkResult(fail)!!.ok)
    }

    @Test
    fun `다른 종류의 메시지는 잘못 해석하지 않는다`() {
        val deal = DealCodec.encodeDeal(com.balni.aptdeal.shared.protocol.DealAlert.sample())
        assertNull(DealCodec.decodeSettings(deal))
        assertNull(DealCodec.decodeVoiceStatus(deal))
        assertNull(DealCodec.decodeVersionInfo(deal))
        assertNull(DealCodec.decodeApkResult(deal))
    }
}
