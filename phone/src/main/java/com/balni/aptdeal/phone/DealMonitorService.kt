package com.balni.aptdeal.phone

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.protocol.DealAlert
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v1.16 — **폰 단독 앱**. 「지금 한 번 스캔」 같은 즉시 작업만 잠깐 `dataSync` 포그라운드로 실행하는 서비스.
 *
 *  · v1.16 에서 안경 연결(블루투스 SPP)·안경 음성 명령·안경 자동 펌업을 모두 삭제했다.
 *    → 블루투스/오디오 권한과 connectedDevice 포그라운드 타입, GlassesLink·VoiceController 호출이 없다.
 *  · 「매물 찾기」(주기 스캔)는 **v1.15 부터 WorkManager([ScanScheduler]·[DealScanWorker]) 가 맡는다.**
 *      대기 중에는 서비스도 포그라운드도 잡지 않고, 스캔하는 동안에만 잠깐 dataSync 알림이 보인다.
 *  · v1.15 의 안전장치는 그대로 유지한다: `Service.onTimeout` 안전 정리 + 다음 스캔 재예약,
 *    `ForegroundPolicy` 로 포그라운드 타입·실패 복구 판단, `CrashRecorder`(AptDealApp) 크래시 기록.
 *
 *  ## v1.15 — 시간 경과 후 비정상종료 수정
 *  · Android 15+ 의 `dataSync` 포그라운드 서비스는 24시간 중 6시간만 허용된다. 예전에는
 *    매물 찾기 티커(15초)가 하루 종일 `dataSync` 전경을 붙잡아 한도를 소진하고,
 *    `Service.onTimeout` 이 없어 `RemoteServiceException` 으로 강제 종료됐다.
 *  · 이제 dataSync 는 실제 작업 중에만 잠깐 얹고([ForegroundPolicy]), 시스템 타임아웃(`onTimeout`)이
 *    와도 크래시 없이 정리하고 주기 스캔 예약을 WorkManager 로 이어 간다.
 *  · 서비스는 `START_NOT_STICKY` — 빈 인텐트로 백그라운드 재시작돼 `startForeground` 를 시도하지 않는다.
 */
class DealMonitorService : Service() {

    companion object {
        private const val TAG = "DealMonitor"
        const val ACTION_START = "com.balni.aptdeal.phone.START"                 // v1.0 호환 = 매물 찾기 시작
        const val ACTION_STOP = "com.balni.aptdeal.phone.STOP"                   // v1.0 호환 = 매물 찾기 종료
        const val ACTION_START_SCAN = "com.balni.aptdeal.phone.START_SCAN"
        const val ACTION_STOP_SCAN = "com.balni.aptdeal.phone.STOP_SCAN"
        const val ACTION_SCAN_NOW = "com.balni.aptdeal.phone.SCAN_NOW"
        const val ACTION_RESYNC_INTERVAL = "com.balni.aptdeal.phone.RESYNC_INTERVAL"
        const val ACTION_STATE = "com.balni.aptdeal.phone.STATE"

        private const val CHANNEL_ID = ScanNotifications.CHANNEL_ID
        private const val NOTIFICATION_ID = 4101

        /** 매물 찾기(주기 스캔)의 상태 (화면은 이 값을 읽는다) */
        @Volatile var state: MonitorState = MonitorState()
            private set

        @Volatile var lastMessage: String = ""
            private set

        /** 살아 있는 서비스 인스턴스 — WorkManager 스캔이 진행 문구를 알릴 때 쓴다 (같은 프로세스) */
        @Volatile private var instance: DealMonitorService? = null

        fun isScanRunning(): Boolean = state.scanActive
        fun isRunning(): Boolean = state.serviceNeeded

        /**
         * v1.15 — 앱을 열 때 프로세스 메모리 상태를 `Prefs.scanActive`(지속 저장) 와 맞춘다.
         * 서비스가 항상 살아 있지 않게 되어, 프로세스가 새로 떠도 「매물 찾기」 켜짐을 기억한다.
         */
        fun syncScanState(context: Context) {
            try {
                val on = Prefs(context).scanActive
                if (on != state.scanActive) state = if (on) state.startScan() else state.stopScan()
            } catch (e: Exception) {
                Log.w(TAG, "스캔 상태 동기화 실패: ${e.message}")
            }
        }

        /**
         * 「매물 찾기 시작」 — 주기 스캔을 켠다.
         * v1.15 부터는 서비스를 깨우지 않고 WorkManager 예약만 넣는다 (대기 중 포그라운드 없음).
         */
        fun startScan(context: Context) {
            val prefs = Prefs(context)
            prefs.scanActive = true
            if (!state.scanActive) state = state.startScan()
            ScanScheduler.start(context, prefs)
            lastMessage = "매물 찾기 시작 (${ScanInterval.intervalLabel(prefs.intervalDays)})"
            prefs.lastStatus = lastMessage
            broadcastStateTo(context)
            val svc = instance
            if (svc != null) {
                svc.handler.post { svc.onScanFlagChanged() }
            } else {
                Log.i(
                    TAG,
                    "매물 찾기 시작 — ${ScanInterval.intervalLabel(prefs.intervalDays)} / ${ScanSchedule.intervalText(prefs.intervalDays)} (WorkManager 예약)"
                )
            }
        }

        /** 「매물 찾기 종료」 — 주기 스캔 예약을 취소한다 */
        fun stopScan(context: Context) {
            val prefs = Prefs(context)
            val wasActive = state.scanActive || prefs.scanActive
            prefs.scanActive = false
            state = state.stopScan()
            ScanScheduler.stop(context)
            if (wasActive) {
                lastMessage = "매물 찾기 종료"
                prefs.lastStatus = lastMessage
            }
            broadcastStateTo(context)
            val svc = instance
            if (svc != null) {
                svc.handler.post { svc.onScanFlagChanged() }
            } else {
                Log.i(TAG, "매물 찾기 종료 — 예약된 스캔 작업 취소")
            }
        }

        // v1.0 이름 호환
        fun start(context: Context) = startScan(context)
        fun stop(context: Context) = stopScan(context)

        /** 「지금 한 번 스캔」 — 잠깐 dataSync 포그라운드로 한 번만 스캔한다 */
        fun scanNow(context: Context) {
            startForegroundish(context, ACTION_SCAN_NOW)
        }

        /**
         * v1.16 — 「테스트용 가상 급매 알림 보내기」: 안경이 없으니 폰 결과 목록에 가상 급매 카드를 넣는다.
         * (서비스·포그라운드를 깨우지 않는다 — 화면 목록 갱신만 하면 된다)
         */
        fun showTestAlert(context: Context) {
            val prefs = Prefs(context)
            val alert = DealAlert.sample()
            prefs.lastAlerts = ScanRunner.mergeAlerts(prefs.lastAlerts, listOf(alert))
            lastMessage = "테스트용 가상 급매 카드를 결과 목록에 넣었습니다"
            prefs.lastStatus = lastMessage
            broadcastStateTo(context)
        }

        /** v1.4 — 스캔 간격(일)을 바꿨을 때 다음 스캔 시각을 새 간격으로 다시 잡는다 (v1.15: WorkManager 예약 갱신) */
        fun rescheduleInterval(context: Context) {
            if (!state.scanActive && !Prefs(context).scanActive) return
            val prefs = Prefs(context)
            if (!state.scanActive) state = state.startScan()
            ScanScheduler.reschedule(context, prefs)
            val days = prefs.intervalDays
            lastMessage = if (ScanSchedule.enabled(days)) {
                "스캔 간격 변경 — ${ScanInterval.intervalLabel(days)} (${ScanSchedule.intervalText(days)})"
            } else {
                "자동 스캔 꺼짐 — 「지금 한 번 스캔」만 동작합니다"
            }
            prefs.lastStatus = lastMessage
            broadcastStateTo(context)
            val svc = instance
            if (svc != null) svc.handler.post { svc.onScanFlagChanged() }
        }

        // ── v1.15: WorkManager 스캔 작업 ↔ 화면 ────────────────────────

        /** WorkManager 스캔 작업이 진행 문구·결과를 화면 상태줄에 알린다 */
        fun publishFromWorker(context: Context, message: String) {
            lastMessage = message
            val svc = instance
            if (svc != null) {
                svc.handler.post {
                    svc.updateNotification()
                    svc.broadcastState()
                }
            } else {
                broadcastStateTo(context)
            }
        }

        private fun broadcastStateTo(context: Context) {
            try {
                context.sendBroadcast(Intent(ACTION_STATE).setPackage(context.packageName))
            } catch (_: Exception) {
            }
        }

        /** v1.15 — 서비스가 반드시 포그라운드로 시작해야 하는 동작 (화면에서만) */
        private fun startForegroundish(context: Context, action: String, extra: Intent.() -> Unit = {}) {
            val intent = Intent(context, DealMonitorService::class.java).setAction(action).apply(extra)
            if (!startServiceSafely(context, intent, foreground = true)) {
                // v1.15 — 포그라운드 시작이 막힌 상황(백그라운드 제한 등)이면 화면에 알 수 있게 기록
                Log.w(TAG, "포그라운드 서비스 시작 요청 실패 — $action")
            }
        }

        /** v1.15 — 어떤 상황에서도 서비스 시작 실패로 앱이 죽지 않게 한다 */
        fun startServiceSafely(context: Context, action: String): Boolean =
            startServiceSafely(context, Intent(context, DealMonitorService::class.java).setAction(action), foreground = false)

        private fun startServiceSafely(context: Context, intent: Intent, foreground: Boolean): Boolean {
            return try {
                if (foreground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (e: Exception) {
                // ForegroundServiceStartNotAllowedException(API 31+) · SecurityException · IllegalStateException 등
                val name = e.javaClass.simpleName
                Log.w(TAG, "서비스 시작 실패(${intent.action}): $name ${e.message}")
                try {
                    Prefs(context).lastServiceNote = "서비스 시작 실패(${intent.action}): $name ${e.message ?: ""}".take(200)
                } catch (_: Exception) {
                }
                false
            }
        }
    }

    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var scanThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var foregrounded = false
    private var foregroundTypes: Int = ForegroundPolicy.NONE

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        prefs.migrateAlertCache()   // v1.6 → v1.8 — 예전 캐시(위치 없음·이상치·25~39% 카드) 정리
        // v1.15 — 프로세스가 새로 떠도 「매물 찾기」 켜짐을 Prefs 에서 복원
        if (prefs.scanActive) state = state.startScan()
        ScanNotifications.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // v1.15 — START_NOT_STICKY 라 보통 오지 않지만, 빈 인텐트 재시작이 와도
            // 백그라운드에서 startForeground 를 시도하지 않고 조용히 정리한다
            handleNullIntentRestart()
            return START_NOT_STICKY
        }
        when (intent.action) {
            ACTION_START_SCAN, ACTION_START -> startScanInternal()
            ACTION_STOP_SCAN, ACTION_STOP -> stopScanInternal()
            ACTION_SCAN_NOW -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                runScan(auto = false, oneShot = true)
            }
            ACTION_RESYNC_INTERVAL -> rescheduleIntervalInternal()
            else -> startScanInternal()
        }
        // v1.15 — START_NOT_STICKY: 시스템이 프로세스를 죽인 뒤 빈 인텐트로 되살리지 않는다.
        // 주기 스캔은 WorkManager 예약(디스크에 남음)이 이어 간다.
        return START_NOT_STICKY
    }

    /** v1.15 — 빈 인텐트로 서비스가 다시 만들어졌을 때: 포그라운드 시작 없이 정리만 */
    private fun handleNullIntentRestart() {
        Log.w(TAG, "빈 인텐트로 서비스 재시작됨 — 포그라운드 없이 정리")
        if (!::prefs.isInitialized) {
            stopSelf()
            return
        }
        state = MonitorState(scanActive = prefs.scanActive)
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        foregroundTypes = ForegroundPolicy.NONE
        stopSelf()
    }

    // ── 매물 찾기 시작 / 종료 ─────────────────────────────────────────

    private fun startScanInternal() {
        if (!prefs.scanActive) prefs.scanActive = true
        if (!state.scanActive) state = state.startScan()
        ScanScheduler.start(this, prefs)
        lastMessage = "매물 찾기 시작 (${ScanInterval.intervalLabel(prefs.intervalDays)})"
        prefs.lastStatus = lastMessage
        Log.i(
            TAG,
            "매물 찾기 시작 — ${ScanInterval.intervalLabel(prefs.intervalDays)} / ${ScanSchedule.intervalText(prefs.intervalDays)} (WorkManager 예약)"
        )
        onScanFlagChanged()
    }

    /** v1.4 — 일 단위 간격이 바뀌었을 때 다음 스캔 시각을 새 간격으로 다시 잡는다 */
    private fun rescheduleIntervalInternal() {
        if (!prefs.scanActive && !state.scanActive) {
            stopIfIdle()
            return
        }
        if (!state.scanActive) state = state.startScan()
        val days = prefs.intervalDays
        ScanScheduler.reschedule(this, prefs)
        lastMessage = if (ScanSchedule.enabled(days)) {
            "스캔 간격 변경 — ${ScanInterval.intervalLabel(days)} (${ScanSchedule.intervalText(days)})"
        } else {
            "자동 스캔 꺼짐 — 「지금 한 번 스캔」만 동작합니다"
        }
        prefs.lastStatus = lastMessage
        Log.i(TAG, "스캔 간격 변경 → ${ScanInterval.intervalLabel(days)} (WorkManager 예약 갱신)")
        onScanFlagChanged()
    }

    private fun stopScanInternal() {
        val wasActive = state.scanActive || prefs.scanActive
        prefs.scanActive = false
        state = state.stopScan()
        ScanScheduler.stop(this)
        if (wasActive) {
            lastMessage = "매물 찾기 종료"
            prefs.lastStatus = lastMessage
        }
        onScanFlagChanged()
    }

    /** 스캔 켜짐/꺼짐이 바뀐 뒤 — 진행 중인 작업이 없으면 정리 */
    private fun onScanFlagChanged() {
        broadcastState()
        stopIfIdle()
    }

    private fun stopIfIdle() {
        if (state.foregroundNeeded) {
            // v1.15 — 남은 포그라운드 작업에 맞게 타입을 다시 계산한다 (dataSync — 실제 작업 중에만)
            if (ensureForeground(dataSyncWork = state.oneShotPending > 0)) return
            // 백그라운드 제한 등으로 포그라운드를 잡을 수 없으면 안전하게 정리한다
        }
        teardownAndStop()
    }

    /** 진행 중인 포그라운드 작업이 없을 때 — 스캔·알림·WakeLock 정리 후 종료 */
    private fun teardownAndStop() {
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        foregroundTypes = ForegroundPolicy.NONE
        // 주기 스캔 켜짐 상태는 Prefs 에 남아 WorkManager 예약이 이어 간다
        state = MonitorState(scanActive = prefs.scanActive)
        broadcastState()
        stopSelf()
        Log.i(TAG, "서비스 종료 — 스캔·알림 정리 완료 (주기 스캔 ${if (prefs.scanActive) "유지" else "꺼짐"})")
    }

    /** v1.15 — 포그라운드를 시작할 수 없을 때(권한·백그라운드 제한 등) 서비스를 안전하게 내린다 */
    private fun stopUnstartable(): Int {
        Log.w(TAG, "포그라운드를 시작할 수 없어 서비스를 정리합니다 (${prefs.lastServiceNote})")
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        foregroundTypes = ForegroundPolicy.NONE
        state = MonitorState(scanActive = prefs.scanActive)
        broadcastState()
        stopSelf()
        return START_NOT_STICKY
    }

    // ── 스캔 ───────────────────────────────────────────────────────────

    private fun runScan(auto: Boolean, oneShot: Boolean = false) {
        if (state.scanning) {
            if (oneShot) {
                state = state.endOneShot()
                stopIfIdle()
            }
            return
        }
        if (oneShot) state = state.beginOneShot()
        val problem = ScanRunner.validate(prefs)
        if (problem != null) {
            lastMessage = problem
            updateNotification()
            broadcastState()
            if (oneShot) {
                state = state.endOneShot()
                stopIfIdle()
            }
            return
        }
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        state = state.beginScanWork()
        lastMessage = ScanRunner.progressMessage(regions.size, oneShot)
        updateNotification()
        broadcastState()

        val thread = Thread {
            try {
                val outcome = ScanRunner.run(prefs)
                lastMessage = outcome.message
                Log.i(
                    TAG,
                    "스캔 완료(auto=$auto): ${outcome.message} (새 알림 ${outcome.fresh.size}, 후보 ${outcome.alerts.size}, 호출 ${outcome.apiCalls})"
                )
            } finally {
                handler.post {
                    state = state.endScanWork()
                    if (oneShot) state = state.endOneShot()
                    updateNotification()
                    broadcastState()
                    stopIfIdle()
                }
            }
        }
        scanThread = thread
        thread.start()
    }

    // ── v1.15: 시스템 포그라운드 타임아웃 ─────────────────────────────

    /**
     * API 35+ — `dataSync` 등 시간 제한 타입의 한도를 넘겼을 때 시스템이 부른다.
     * 아무것도 하지 않으면 `RemoteServiceException` 으로 앱이 강제 종료되므로
     * 곧바로 정리하고 주기 스캔은 WorkManager 로 이어 간다.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        handleSystemTimeout(fgsType)
    }

    /** API 34 shortService 타임아웃 — shortService 는 쓰지 않지만 안전하게 정리 */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onTimeout(startId: Int) {
        handleSystemTimeout(0)
    }

    private fun handleSystemTimeout(fgsType: Int) {
        val outcome = ForegroundPolicy.onSystemTimeout(
            state = state,
            intervalDays = prefs.intervalDays,
            lastScanAtMs = prefs.lastScanAt,
            nowMs = System.currentTimeMillis()
        )
        Log.w(TAG, "포그라운드 타임아웃(fgsType=$fgsType) — ${outcome.message}")
        prefs.lastServiceNote = "포그라운드 타임아웃(fgsType=$fgsType) — ${outcome.message}".take(200)

        // 1) 진행 중인 스캔 정리
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null

        // 2) 주기 스캔이 켜져 있었으면 다음 스캔을 WorkManager 로 다시 잡아 끊기지 않게 한다
        val keepScanOn = state.scanActive || prefs.scanActive
        prefs.scanActive = keepScanOn
        if (outcome.rescheduleScan) {
            ScanScheduler.rescheduleAfterTimeout(this, prefs)
        }

        // 3) 포그라운드 내리고 서비스 종료 (크래시 방지)
        releaseWakeLock()
        if (outcome.stopForeground) {
            stopForegroundCompat()
            foregrounded = false
            foregroundTypes = ForegroundPolicy.NONE
        }
        lastMessage = outcome.message
        prefs.lastStatus = outcome.message
        state = MonitorState(scanActive = keepScanOn)
        broadcastState()
        if (outcome.stopSelf) stopSelf()
    }

    // ── 알림 ────────────────────────────────────────────────────────────

    private fun notificationTitle(): String = when {
        state.scanActive -> "Balni 부동산 급매 · 매물 찾는 중"
        else -> "Balni 부동산 급매 · 잠깐 실행 중"
    }

    private fun notificationText(): String {
        val scan = state.scanLabel(prefs.intervalDays)
        val last = if (prefs.lastScanAt > 0 && state.scanActive) {
            " · 마지막 " + lastScanLabel(prefs.lastScanAt)
        } else ""
        val msg = lastMessage.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        return "$scan$last$msg"
    }

    /**
     * v1.4 — 스캔 간격이 하루 이상이라 "마지막 09:15" 만으로는 언제였는지 알 수 없다.
     * 오늘 스캔이면 `HH:mm`, 다른 날이면 `MM-dd HH:mm` 로 보여 준다.
     */
    private fun lastScanLabel(atMs: Long): String {
        val now = java.util.Calendar.getInstance()
        val then = java.util.Calendar.getInstance().apply { timeInMillis = atMs }
        val sameDay = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
            now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "HH:mm" else "MM-dd HH:mm"
        return SimpleDateFormat(pattern, Locale.KOREA).format(Date(atMs))
    }

    private fun buildNotification(text: String = notificationText()): Notification {
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle(notificationTitle())
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
        if (state.scanActive) {
            val stopScanIntent = PendingIntent.getService(
                this, 1, Intent(this, DealMonitorService::class.java).setAction(ACTION_STOP_SCAN),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "매물 찾기 종료", stopScanIntent)
        }
        return builder.build()
    }

    private fun updateNotification() {
        if (!foregrounded) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun broadcastState() {
        try {
            sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
        } catch (_: Exception) {
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null
    }

    // ── v1.15: 포그라운드 타입·예외 방어 ─────────────────────────────

    /**
     * v1.16 — 폰 단독 앱이라 포그라운드 타입은 **dataSync 하나**만 쓴다.
     *  · `ForegroundServiceStartNotAllowedException`(API 31+) · `SecurityException` · `IllegalStateException`
     *    이 나도 앱이 죽지 않고 false 를 돌려준다 — 부른 쪽은 서비스를 정리([stopUnstartable])한다.
     *  · `ForegroundPolicy` 판단 규칙은 v1.15 그대로 쓴다 (안경 연결 없음 → connectedDevice 없음).
     */
    private fun ensureForeground(dataSyncWork: Boolean = false): Boolean {
        val decision = ForegroundPolicy.decide(
            glassesLinkOn = false,
            bluetoothConnectGranted = false,
            dataSyncWork = dataSyncWork || state.scanning
        )
        if (decision.none) {
            if (foregrounded) {
                stopForegroundCompat()
                foregrounded = false
                foregroundTypes = ForegroundPolicy.NONE
            }
            return false
        }
        if (foregrounded && foregroundTypes == decision.types) {
            updateNotification()
            return true
        }
        return startForegroundWith(decision.types)
    }

    private fun startForegroundWith(types: Int): Boolean {
        var attempt = types
        while (true) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), androidForegroundType(attempt))
                foregrounded = true
                foregroundTypes = attempt
                return true
            } catch (e: Exception) {
                val name = e.javaClass.simpleName
                Log.w(TAG, "startForeground 실패(타입 $attempt): $name ${e.message}")
                try {
                    prefs.lastServiceNote = "포그라운드 시작 실패(타입 $attempt): $name ${e.message ?: ""}".take(200)
                } catch (_: Exception) {
                }
                // v1.15 — 권한 문제면 dataSync 로 한 번 재시도, 그 외(ForegroundServiceStartNotAllowedException 등)는 안전 종료
                val recovery = ForegroundPolicy.onStartForegroundFailure(attempt, name)
                if (!recovery.stopService && recovery.retryTypes != ForegroundPolicy.NONE && recovery.retryTypes != attempt) {
                    attempt = recovery.retryTypes
                    continue
                }
                foregrounded = false
                foregroundTypes = ForegroundPolicy.NONE
                return false
            }
        }
    }

    private fun androidForegroundType(bits: Int): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = 0
        if (bits and ForegroundPolicy.DATA_SYNC != 0) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        return type
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        foregroundTypes = ForegroundPolicy.NONE
        // 주기 스캔 켜짐 상태는 Prefs 에 남아 WorkManager 예약으로 이어진다
        val scanOn = if (::prefs.isInitialized) prefs.scanActive else state.scanActive
        state = MonitorState(scanActive = scanOn)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
