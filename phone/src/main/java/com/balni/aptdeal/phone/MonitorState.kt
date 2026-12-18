package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.ScanInterval

/**
 * v1.1 — 「안경 연결」과 「매물 찾기」의 독립 상태.
 *
 *  · 안경 연결(블루투스 SPP 서버)만 켜고 끌 수 있다 — 매물 찾기는 꺼진 채로 안경만 연결 대기.
 *  · 매물 찾기(주기 스캔)만 켜고 끌 수 있다 — 안경이 미연결이어도 폰에서 스캔·후보 저장.
 *  · 둘 다 켜면 새 급매를 연결된 안경으로 자동 전송한다.
 *  · 전경 서비스는 둘 중 하나라도 켜져 있거나 임시 작업(지금 한 번 스캔·테스트 알림)이
 *    진행 중이면 살아 있고, 모두 꺼지면 정리 후 종료한다.
 */
data class MonitorState(
    val glassesLinkOn: Boolean = false,
    val glassesCount: Int = 0,
    val scanActive: Boolean = false,
    val scanning: Boolean = false,
    val oneShotPending: Int = 0
) {
    /** 전경 서비스가 필요한가 — 안경 연결·매물 찾기·임시 스캔 중 하나라도 있으면 true */
    val serviceNeeded: Boolean get() = glassesLinkOn || scanActive || oneShotPending > 0

    /**
     * v1.15 — 실제로 **포그라운드 서비스**를 잡아야 하는가.
     *
     * 주기 스캔(scanActive)만 켜져 있고 지금 스캔 중이 아니면 포그라운드를 잡지 않는다 —
     * 다음 스캔은 WorkManager 가 예약하고, 스캔할 때만 잠깐 포그라운드를 쓴다.
     * 안경 연결(connectedDevice)이나 진행 중인 스캔·임시 작업이 있을 때만 유지한다.
     */
    val foregroundNeeded: Boolean get() = glassesLinkOn || scanning || oneShotPending > 0

    /** 안경 연결 상태 문구 — 안경 미연결 / 안경 연결 대기 중 / 안경 연결됨 (1대) */
    val glassesLabel: String
        get() = when {
            !glassesLinkOn -> "안경 미연결"
            glassesCount > 0 -> "안경 연결됨 (${glassesCount}대)"
            else -> "안경 연결 대기 중"
        }

    /** 매물 찾기 상태 문구 (자동 스캔 간격 포함) — v1.4 부터 일 단위 */
    fun scanLabel(intervalDays: Int): String = when {
        !scanActive -> "매물 찾기 꺼짐"
        !ScanInterval.isEnabled(intervalDays) -> "매물 찾는 중 · 수동 스캔"
        else -> "매물 찾는 중 · ${ScanInterval.intervalLabel(intervalDays)}"
    }

    /** 폰 첫 화면 상태줄 — "안경 연결됨 (1대) · 매물 찾는 중 · 1일 간격" (v1.15 이하 호환) */
    fun statusLine(intervalDays: Int): String = "${glassesLabel} · ${scanLabel(intervalDays)}"

    /** v1.16 — 폰 단독 앱 첫 화면 상태줄: 안경 상태 없이 매물 찾기만 — "매물 찾는 중 · 1일 간격" / "매물 찾기 꺼짐" */
    fun scanStatusLine(intervalDays: Int): String = scanLabel(intervalDays)

    // ── 상태 전이 ────────────────────────────────────────────────────

    fun connectGlasses(): MonitorState =
        if (glassesLinkOn) this else copy(glassesLinkOn = true, glassesCount = 0)

    fun stopGlasses(): MonitorState =
        if (!glassesLinkOn) this.copy(glassesCount = 0) else copy(glassesLinkOn = false, glassesCount = 0)

    fun onClientCount(count: Int): MonitorState = copy(
        glassesCount = if (glassesLinkOn) count.coerceAtLeast(0) else 0
    )

    fun startScan(): MonitorState = if (scanActive) this else copy(scanActive = true)

    fun stopScan(): MonitorState = if (!scanActive) this else copy(scanActive = false)

    fun beginScanWork(): MonitorState = copy(scanning = true)

    fun endScanWork(): MonitorState = copy(scanning = false)

    fun beginOneShot(): MonitorState = copy(oneShotPending = oneShotPending + 1)

    fun endOneShot(): MonitorState = copy(oneShotPending = maxOf(0, oneShotPending - 1))

    /** 모두 정리 — 서비스 종료 시 */
    fun stopAll(): MonitorState = MonitorState()
}
