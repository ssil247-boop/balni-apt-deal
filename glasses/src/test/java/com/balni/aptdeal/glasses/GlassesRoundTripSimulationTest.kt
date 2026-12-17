package com.balni.aptdeal.glasses

import com.balni.aptdeal.shared.hud.HudAlign
import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.hud.HudShade
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.ScanStatus
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.update.UpdatePolicy
import com.balni.aptdeal.shared.voice.VoiceCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2 — **안경 쪽 끝에서 끝까지 시뮬레이션**.
 *
 * 폰이 실제로 보내는 한 줄(DealCodec 으로 인코딩)을 안경이 받아 [HudState] 에 적용하는 경로를
 * 순서대로 돌린다: 연결 → 설정 → 급매 알림 → 음성 명령 → 펌업 진행률 → HUD 좌표 검사.
 */
class GlassesRoundTripSimulationTest {

    private fun alert(id: String, name: String = "단지$id") = DealAlert.sample().copy(id = id, aptName = name)

    /** 폰이 보낸 한 줄을 안경이 처리하는 것과 같은 순서 (BluetoothClient 의 분기) */
    private fun HudState.applyPhoneLine(line: String): HudState = when (DealCodec.typeOf(line)) {
        "deal" -> DealCodec.decodeDeal(line)?.let { withAlert(it) } ?: this
        "status" -> DealCodec.decodeStatus(line)?.let { withStatus(it) } ?: this
        "clear" -> cleared()
        "settings" -> DealCodec.decodeSettings(line)?.let { withSettings(it.voiceEnabled) } ?: this
        "voice_status" -> DealCodec.decodeVoiceStatus(line)?.let { withVoiceStatus(it) } ?: this
        else -> this
    }

    @Test
    fun `시뮬레이션 — 연결부터 음성 명령까지 안경 화면이 순서대로 바뀐다`() {
        var state = HudState().copy(btConnected = true)

        // 1) 폰이 상태를 보낸다
        state = state.applyPhoneLine(
            DealCodec.encodeStatus(ScanStatus(scanLabel = "1일", count = 2, message = "스캔 중"))
        )
        assertEquals("1일", state.status.scanLabel)

        // 2) 급매 알림 두 건
        state = state.applyPhoneLine(DealCodec.encodeDeal(alert("a")))
        state = state.applyPhoneLine(DealCodec.encodeDeal(alert("b")))
        assertEquals("b", state.current?.id)
        assertEquals(2, state.alerts.size)

        // 3) 폰에서 음성 제어 켬
        state = state.applyPhoneLine(DealCodec.encodeSettings(SettingsMessage(voiceEnabled = true)))
        assertTrue(state.voiceEnabled)

        // 4) 안경 한 번 탭 → 폰이 듣는 중
        state = state.applyPhoneLine(DealCodec.encodeVoiceStatus(VoiceStatus.listening()))
        assertEquals(VoiceStatus.STATE_LISTENING, state.voiceState)
        assertEquals("듣는 중...", state.voiceText)

        // 5) "상세" 로 알아들음 → 상세 화면 + 확인 문구
        state = state.applyPhoneLine(
            DealCodec.encodeVoiceStatus(VoiceStatus.recognized(VoiceCommand.DETAIL.key, VoiceCommand.DETAIL.confirmation()))
        )
        assertTrue(state.detail)
        assertEquals("상세 보기", state.voiceText)

        // 6) "요약" → 요약 화면
        state = state.applyPhoneLine(
            DealCodec.encodeVoiceStatus(VoiceStatus.recognized(VoiceCommand.SUMMARY.key, VoiceCommand.SUMMARY.confirmation()))
        )
        assertFalse(state.detail)

        // 7) "다음" → 다음 알림
        state = state.applyPhoneLine(
            DealCodec.encodeVoiceStatus(VoiceStatus.recognized(VoiceCommand.NEXT.key, VoiceCommand.NEXT.confirmation()))
        )
        assertEquals("a", state.current?.id)

        // 8) 못 알아들음 → 오류 문구
        state = state.applyPhoneLine(
            DealCodec.encodeVoiceStatus(VoiceStatus.error("다시 말씀해 주세요"))
        )
        assertEquals(VoiceStatus.STATE_ERROR, state.voiceState)
        state = state.clearVoice()
        assertEquals("", state.voiceText)

        // 9) 폰의 「연결 중지」 → 대기 화면
        state = state.applyPhoneLine(DealCodec.encodeClear())
        assertTrue(state.alerts.isEmpty())
        assertTrue(state.btConnected)
    }

    @Test
    fun `시뮬레이션 — 안경 앱 펌업 진행률과 완료 안내가 HUD 에 표시된다`() {
        var state = HudState().withAlert(alert("a"))
        val total = 2437
        for (sent in listOf(0, 20, 1097, 2437)) {
            state = state.withNotice(UpdatePolicy.transferProgressText(sent, total).removeSuffix("..."))
            assertTrue(state.notice.startsWith("안경 전송 중"))
        }
        assertEquals("안경 전송 중 100%", state.notice)
        state = state.withNotice("안경 앱 v3 준비 완료 — 설치 화면")
        assertTrue(state.notice.contains("설치 화면"))
        // 설치 뒤 연결이 끊겨 clear 를 받으면 안내도 사라진다
        state = state.applyPhoneLine(DealCodec.encodeClear())
        assertEquals("", state.notice)
    }

    @Test
    fun `시뮬레이션 — 음성 제어가 켜진 HUD 좌표가 화면을 넘지 않는다`() {
        val sizes = listOf(480 to 480, 512 to 512, 540 to 540, 640 to 640, 480 to 640)
        val longAlert = DealAlert.sample().copy(
            aptName = "인천 연수구 송도동 더샵센트럴파크2단지아파트",
            review = "역 5분·주차 넉넉, 관리 상태 좋고 단지가 조용하다는 실거주 후기가 많습니다.",
            reviewDetail = "지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다. 학군도 무난하다는 글이 많습니다."
        )
        for ((w, h) in sizes) {
            for (state in listOf(
                HudState(alerts = listOf(longAlert), voiceEnabled = true),
                HudState(alerts = listOf(longAlert), voiceEnabled = true, detail = true),
                HudState(voiceEnabled = true)
            )) {
                val frame = HudLayoutEngine.build(
                    alert = state.current,
                    status = state.status,
                    index = state.index,
                    total = state.alerts.size,
                    btConnected = true,
                    detail = state.detail,
                    voiceEnabled = state.voiceEnabled,
                    width = w,
                    height = h
                )
                val label = "${w}x$h detail=${state.detail} alerts=${state.alerts.size}"
                assertTrue("$label 글자가 있다", frame.texts.isNotEmpty())
                for (t in frame.texts) {
                    assertTrue("$label 위로: '${t.text}'", t.top >= 0f)
                    assertTrue("$label 아래로: '${t.text}'", t.bottom <= h)
                    if (t.align == HudAlign.RIGHT) {
                        assertTrue("$label 오른쪽: '${t.text}'", t.x <= w)
                    } else {
                        assertTrue("$label 폭: '${t.text}'", t.x + t.estimatedWidth <= w + 1f)
                    }
                    assertTrue("$label 상단바 침범: '${t.text}'", t.baseline <= HudLayoutEngine.STATUS_BASELINE + 1f || t.top >= HudLayoutEngine.STATUS_BASELINE - 1f)
                }
                // 상태줄은 항상 y=60
                assertTrue("$label 상태줄", frame.texts.any { it.baseline == HudLayoutEngine.STATUS_BASELINE })
                // 음성 제어가 켜져 있으면 바닥줄이 음성 명령 안내
                assertTrue(
                    "$label 음성 바닥줄",
                    frame.texts.any { it.shade == HudShade.DIM && it.text.contains("음성 명령") }
                )
            }
        }
    }

    @Test
    fun `v1_5 폰이 보낸 시·구·동이 안경 HUD 요약·상세에 모두 그려진다`() {
        val location = "경기 용인시 수지구 상현동"
        var state = HudState().copy(btConnected = true)
        state = state.applyPhoneLine(
            DealCodec.encodeDeal(DealAlert.sample().copy(aptName = "상현마을래미안", location = location))
        )
        assertEquals(location, state.current?.location)

        for ((w, h) in listOf(480 to 480, 480 to 640, 640 to 480)) {
            for (detail in listOf(false, true)) {
                val frame = HudLayoutEngine.build(
                    alert = state.current,
                    status = state.status,
                    index = state.index,
                    total = state.alerts.size,
                    btConnected = true,
                    detail = detail,
                    width = w,
                    height = h
                )
                val label = "${w}x$h detail=$detail"
                assertTrue("$label 위치줄 없음: ${frame.lines()}", frame.lines().any { it == "위치 $location" })
                for (t in frame.texts) {
                    assertTrue("$label 위로: '${t.text}'", t.top >= 0f)
                    assertTrue("$label 아래로: '${t.text}'", t.bottom <= h)
                    if (t.align == HudAlign.RIGHT) assertTrue("$label 오른쪽", t.x <= w)
                    else assertTrue("$label 폭: '${t.text}'", t.x + t.estimatedWidth <= w + 1f)
                }
            }
        }
        // TTS 도 위치를 먼저 읽는다
        assertTrue(state.current!!.speakText().contains(location))
    }

    @Test
    fun `시뮬레이션 — 음성 제어를 끄면 탭 안내가 다음 알림으로 돌아간다`() {
        val frame = HudLayoutEngine.build(
            alert = alert("a"),
            voiceEnabled = false,
            width = 480,
            height = 480
        )
        assertTrue(frame.texts.any { it.text.contains("탭: 다음") })
        assertFalse(frame.texts.any { it.text.contains("음성 명령") })
    }
}
