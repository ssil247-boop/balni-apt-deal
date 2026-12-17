package com.balni.aptdeal.glasses

import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.ScanStatus

/**
 * 안경 화면 상태 — 받은 급매 알림 큐와 현재 위치(순번), 상세 보기 여부.
 * 알림은 최신이 앞에 오고, 탭할 때마다 다음 알림으로 넘어간다.
 */
data class HudState(
    val alerts: List<DealAlert> = emptyList(),
    val index: Int = 0,
    val detail: Boolean = false,
    val btConnected: Boolean = false,
    val status: ScanStatus = ScanStatus(),
    val batteryLevel: Int = -1,
    val closingMessage: String = ""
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
    fun cleared(): HudState = copy(alerts = emptyList(), index = 0, detail = false, closingMessage = "")

    companion object {
        const val MAX_ALERTS = 20
    }
}
