package com.balni.aptdeal.phone

/**
 * v1.15 — 포그라운드 서비스 타입·타임아웃 정책 (순수 로직, 안드로이드 의존 없음).
 *
 * Android 15(API 35)+ 에서는 `dataSync` 포그라운드 서비스가 24시간 동안 최대 **6시간**만
 * 유지된다. 한도를 넘기면 시스템이 `Service.onTimeout(startId, fgsType)` 을 부르고,
 * 곧바로 멈추지 않으면 `RemoteServiceException: Foreground service of type dataSync timed out`
 * 으로 앱이 강제 종료된다. (성실님 제보 — 「앱실행 시간경과후 꺼져」의 원인)
 *
 *  · 안경 연결(블루투스 SPP 서버)은 **connectedDevice** 타입 — 시간 제한이 없다.
 *    단, API 31+ 에서는 `BLUETOOTH_CONNECT` 런타임 권한이 있어야 이 타입을 쓸 수 있다.
 *  · 실제 스캔·업데이트 같은 네트워크 작업 중에만 **dataSync** 를 잠깐 얹었다가 내린다.
 *  · 주기 스캔 대기는 WorkManager 에 맡기고 포그라운드를 잡지 않는다.
 */
object ForegroundPolicy {

    /** 아무 포그라운드 타입 없음 */
    const val NONE = 0

    /** dataSync — Android 15+ 에서 24시간 중 6시간 한도가 있는 타입 */
    const val DATA_SYNC = 1

    /** connectedDevice — 블루투스 기기 연결. 시간 한도 없음 */
    const val CONNECTED_DEVICE = 2

    data class Decision(val types: Int, val reason: String) {
        val none: Boolean get() = types == NONE
        val hasDataSync: Boolean get() = types and DATA_SYNC != 0
        val hasConnectedDevice: Boolean get() = types and CONNECTED_DEVICE != 0
    }

    /**
     * 지금 서비스가 잡아야 할 포그라운드 타입.
     *
     * @param glassesLinkOn 안경 연결(SPP 서버)이 켜져 있는가
     * @param bluetoothConnectGranted `BLUETOOTH_CONNECT` 권한이 있는가 (API 31 미만은 true 로 본다)
     * @param dataSyncWork 실제 스캔·업데이트·음성 같은 작업이 진행 중인가
     */
    fun decide(glassesLinkOn: Boolean, bluetoothConnectGranted: Boolean, dataSyncWork: Boolean): Decision {
        var types = NONE
        if (glassesLinkOn && bluetoothConnectGranted) types = types or CONNECTED_DEVICE
        if (dataSyncWork) types = types or DATA_SYNC
        return Decision(types, reasonOf(glassesLinkOn, bluetoothConnectGranted, dataSyncWork))
    }

    private fun reasonOf(glassesLinkOn: Boolean, btGranted: Boolean, dataSyncWork: Boolean): String = when {
        glassesLinkOn && btGranted && dataSyncWork -> "안경 연결 + 스캔·전송 작업"
        glassesLinkOn && btGranted -> "안경 연결(connectedDevice — 시간 제한 없음)"
        dataSyncWork -> "스캔·업데이트 작업 중(dataSync 잠깐)"
        glassesLinkOn && !btGranted -> "블루투스 권한 없음 — 안경 연결에 connectedDevice 타입을 쓸 수 없음"
        else -> "진행 중인 포그라운드 작업 없음"
    }

    /**
     * connectedDevice 타입으로 startForeground 하다 SecurityException 이 나면
     * dataSync 만 남겨 다시 시도한다 (둘을 함께 썼을 때만). 그것도 없으면 [NONE].
     */
    fun fallbackAfterSecurityFailure(attempted: Int): Int =
        if (attempted and CONNECTED_DEVICE != 0 && attempted and DATA_SYNC != 0) DATA_SYNC else NONE

    /** startForeground 실패 뒤 할 일 — [retryTypes] 로 다시 시도하거나(stopService=false), 서비스를 정리한다 */
    data class StartFailureRecovery(val retryTypes: Int, val stopService: Boolean)

    /**
     * v1.15 — `startForeground` 가 예외를 던졌을 때의 복구 판단.
     *
     *  · SecurityException(connectedDevice 권한 문제) → dataSync 만 남겨 한 번 재시도
     *  · ForegroundServiceStartNotAllowedException(API 31+) · IllegalStateException 등
     *    → 재시도하지 않고 서비스를 안전하게 정리(stopUnstartable)해 앱이 죽지 않게 한다
     */
    fun onStartForegroundFailure(attemptedTypes: Int, exceptionClassName: String): StartFailureRecovery =
        if (exceptionClassName == "SecurityException") {
            val fallback = fallbackAfterSecurityFailure(attemptedTypes)
            if (fallback != NONE && fallback != attemptedTypes) StartFailureRecovery(fallback, stopService = false)
            else StartFailureRecovery(NONE, stopService = true)
        } else {
            StartFailureRecovery(NONE, stopService = true)
        }

    /** 시스템이 포그라운드 타임아웃을 알려 왔을 때 서비스가 할 일 */
    data class TimeoutOutcome(
        val stopForeground: Boolean,
        val stopSelf: Boolean,
        /** 주기 스캔이 켜져 있어 다음 스캔을 WorkManager 로 다시 잡아야 하는가 */
        val rescheduleScan: Boolean,
        /** 다음 스캔까지의 지연(ms). 다시 잡지 않으면 -1 */
        val nextDelayMs: Long,
        val message: String,
        val scanTimedOut: Boolean
    )

    /**
     * `onTimeout(startId, fgsType)` 이 왔을 때의 조치.
     *  · 진행 중인 스캔 표시를 내리고 포그라운드·서비스를 즉시 정리한다 (크래시 방지).
     *  · 주기 스캔(scanActive)이 켜져 있었다면 WorkManager 로 다음 스캔을 예약해
     *    "시간이 지나면 꺼짐" 이 아니라 스케줄이 끊기지 않게 한다.
     */
    fun onSystemTimeout(
        state: MonitorState,
        intervalDays: Int,
        lastScanAtMs: Long,
        nowMs: Long
    ): TimeoutOutcome {
        val keepSchedule = state.scanActive && ScanSchedule.enabled(intervalDays)
        val delay = if (keepSchedule) ScanSchedule.nextScanDelayMs(nowMs, lastScanAtMs, intervalDays) else -1L
        val message = when {
            keepSchedule -> "포그라운드 시간 한도 도달 — 스캔 일정은 백그라운드 작업으로 이어서 진행합니다"
            state.scanActive -> "포그라운드 시간 한도 도달 — 서비스를 정리했습니다 (자동 스캔 꺼짐 상태)"
            else -> "포그라운드 시간 한도 도달 — 서비스를 정리했습니다"
        }
        return TimeoutOutcome(
            stopForeground = true,
            stopSelf = true,
            rescheduleScan = keepSchedule,
            nextDelayMs = delay,
            message = message,
            scanTimedOut = state.scanning
        )
    }
}
