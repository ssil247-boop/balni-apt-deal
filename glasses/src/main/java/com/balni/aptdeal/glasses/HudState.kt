package com.balni.aptdeal.glasses

import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.voice.VoiceCommand

/**
 * 안경 화면 상태 — 받은 급매 알림 큐와 현재 위치(순번), 상세 보기 여부.
 * 알림은 최신이 앞에 오고, 탭할 때마다 다음 알림으로 넘어간다.
 *
 * v1.2: 음성 제어 상태를 함께 담는다.
 *  · [voiceEnabled] — 폰에서 켜고 끈 `안경 음성 제어` 설정 (SPP `settings`)
 *  · [voiceState] / [voiceText] — 듣는 중 / 알아들음 / 실패를 화면에 겹쳐 보여 준다
 *  · [notice] — 안경 앱 펌업 진행률처럼 잠깐 보여 줄 안내
 *  · [applyVoiceCommand] — 음성으로 알아들은 동작(다음·상세·요약)을 화면에 적용한다
 */
data class HudState(
    val alerts: List<DealAlert> = emptyList(),
    val index: Int = 0,
    val detail: Boolean = false,
    val btConnected: Boolean = false,
    val status: ScanStatus = ScanStatus(),
    val batteryLevel: Int = -1,
    val closingMessage: String = "",
    val voiceEnabled: Boolean = false,
    val voiceState: String = "",
    val voiceText: String = "",
    val notice: String = ""
) {
    val current: DealAlert? get() = alerts.getOrNull(index)

    /** 새 알림 도착 — 가장 앞에 넣고 그 알림을 보여 준다 */
    fun withAlert(alert: DealAlert): HudState {
        val others = alerts.filter { it.id != alert.id }
        return copy(alerts = (listOf(alert) + others).take(MAX_ALERTS), index = 0, detail = false)
    }

    /** 한 번 탭 = 다음 알림 */
    fun next(): HudState {
        if (alerts.isEmpty()) return this
        return copy(index = (index + 1) % alerts.size, detail = false)
    }

    /** 길게 = 요약 ↔ 상세 */
    fun toggleDetail(): HudState = copy(detail = !detail)

    fun withStatus(status: ScanStatus): HudState = copy(status = status)

    /** 폰의 「연결 중지」 — 알림을 비우고 화면을 대기 상태로 돌린다 (TTS 도 함께 중지) */
    fun cleared(): HudState = copy(
        alerts = emptyList(),
        index = 0,
        detail = false,
        closingMessage = "",
        voiceState = "",
        voiceText = "",
        notice = ""
    )

    // ── v1.2: 음성 제어 ──────────────────────────────────────────────

    /** 폰에서 바뀐 `안경 음성 제어` 설정 적용 */
    fun withSettings(voiceEnabled: Boolean): HudState = copy(voiceEnabled = voiceEnabled)

    /** 듣는 중 표시 */
    fun withVoiceListening(text: String = "듣는 중..."): HudState =
        copy(voiceState = VoiceStatus.STATE_LISTENING, voiceText = text)

    /** 못 알아들음·오류 표시 */
    fun withVoiceError(text: String): HudState =
        copy(voiceState = VoiceStatus.STATE_ERROR, voiceText = text)

    fun clearVoice(): HudState = copy(voiceState = "", voiceText = "")

    /** 잠깐 보여 줄 안내 (안경 앱 펌업 진행률 등) */
    fun withNotice(text: String): HudState = copy(notice = text)

    /**
     * 음성으로 알아들은 동작을 화면에 적용한다.
     * 다음·상세·요약은 안경 화면 안에서 끝나고, 스캔·종료·업데이트는 폰이 처리한다.
     */
    fun applyVoiceCommand(command: VoiceCommand): HudState = when (command) {
        VoiceCommand.NEXT -> next()
        VoiceCommand.DETAIL -> copy(detail = true)
        VoiceCommand.SUMMARY -> copy(detail = false)
        else -> this
    }

    /** 폰이 보낸 음성 상태(`voice_status`) 한 건을 화면 상태로 */
    fun withVoiceStatus(status: VoiceStatus): HudState = when (status.state) {
        VoiceStatus.STATE_LISTENING -> withVoiceListening(status.text.ifBlank { "듣는 중..." })
        VoiceStatus.STATE_RECOGNIZED -> {
            val command = VoiceCommand.fromKey(status.command)
            applyVoiceCommand(command).copy(
                voiceState = VoiceStatus.STATE_RECOGNIZED,
                voiceText = status.text.ifBlank { command.label }
            )
        }
        VoiceStatus.STATE_ERROR -> withVoiceError(status.text.ifBlank { "다시 말씀해 주세요" })
        else -> clearVoice()
    }

    companion object {
        const val MAX_ALERTS = 20
    }
}
