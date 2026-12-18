package com.balni.aptdeal.phone

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.core.content.ContextCompat
import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.protocol.ApkStartInfo
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.update.ApkTransfer
import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.UpdatePolicy
import com.balni.aptdeal.shared.voice.VoiceCommand
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「안경 연결」·「매물 찾기」·「안경 펌업」·「음성 명령」을 관리하는 전경 서비스.
 *
 *  · 안경 연결(블루투스 SPP 서버): 매물 찾기를 끄고도 안경 연결을 유지한다.
 *  · 매물 찾기(주기 스캔): **v1.15 부터 WorkManager([ScanScheduler]·[DealScanWorker]) 가 맡는다.**
 *      서비스는 스캔 대기 중 포그라운드를 붙잡지 않고, 실제 스캔·업로드·음성 같은 작업 중에만 잠깐 유지한다.
 *  · v1.2 안경 펌업: 연결된 안경에 안경 앱 APK 를 조각내어 보내고 진행률(%)을 보여 준다.
 *      연결 시 자동 펌업(기본 켜짐) 또는 사용자가 「안경 자동 펌업」을 누를 때 실행한다.
 *  · v1.2 음성 명령: 안경 한 번 탭(`voice_start`)이나 폰의 `🎤 음성 명령` 으로 듣기 시작,
 *      알아들으면 안경 HUD 상태로 돌려주고 해당 동작(다음·상세·요약·스캔·종료·업데이트)을 실행한다.
 *
 *  ## v1.15 — 시간 경과 후 비정상종료 수정
 *  · Android 15+ 의 `dataSync` 포그라운드 서비스는 24시간 중 6시간만 허용된다. 예전에는
 *    매물 찾기 티커(15초)가 하루 종일 `dataSync` 전경을 붙잡아 한도를 소진하고,
 *    `Service.onTimeout` 이 없어 `RemoteServiceException` 으로 강제 종료됐다.
 *  · 이제 안경 연결은 시간 제한이 없는 **connectedDevice** 타입(권한 있을 때)으로 유지하고,
 *    dataSync 는 실제 작업 중에만 잠깐 얹는다([ForegroundPolicy]).
 *  · 시스템 타임아웃(`onTimeout`)이 와도 크래시 없이 정리하고 주기 스캔 예약을 WorkManager 로 이어 간다.
 *  · 서비스는 `START_NOT_STICKY` — 빈 인텐트로 백그라운드 재시작돼 `startForeground` 를 시도하지 않는다.
 */
class DealMonitorService : Service() {

    companion object {
        private const val TAG = "DealMonitor"
        const val ACTION_START = "com.balni.aptdeal.phone.START"                 // v1.0 호환 = 매물 찾기 시작
        const val ACTION_STOP = "com.balni.aptdeal.phone.STOP"                   // v1.0 호환 = 매물 찾기 종료
        const val ACTION_START_SCAN = "com.balni.aptdeal.phone.START_SCAN"
        const val ACTION_STOP_SCAN = "com.balni.aptdeal.phone.STOP_SCAN"
        const val ACTION_GLASSES_CONNECT = "com.balni.aptdeal.phone.GLASSES_CONNECT"
        const val ACTION_GLASSES_STOP = "com.balni.aptdeal.phone.GLASSES_STOP"
        const val ACTION_SCAN_NOW = "com.balni.aptdeal.phone.SCAN_NOW"
        const val ACTION_TEST_ALERT = "com.balni.aptdeal.phone.TEST_ALERT"
        const val ACTION_PUSH_ALERT = "com.balni.aptdeal.phone.PUSH_ALERT"
        const val ACTION_CHECK_UPDATE = "com.balni.aptdeal.phone.CHECK_UPDATE"
        const val ACTION_UPDATE_GLASSES = "com.balni.aptdeal.phone.UPDATE_GLASSES"
        const val ACTION_VOICE_START = "com.balni.aptdeal.phone.VOICE_START"
        const val ACTION_VOICE_CANCEL = "com.balni.aptdeal.phone.VOICE_CANCEL"
        const val ACTION_SYNC_SETTINGS = "com.balni.aptdeal.phone.SYNC_SETTINGS"
        const val ACTION_RESYNC_INTERVAL = "com.balni.aptdeal.phone.RESYNC_INTERVAL"
        const val EXTRA_ALERT = "alertJson"
        const val ACTION_STATE = "com.balni.aptdeal.phone.STATE"

        private const val CHANNEL_ID = ScanNotifications.CHANNEL_ID
        private const val NOTIFICATION_ID = 4101
        private const val AUTO_PUSH_GRACE_MS = 2_500L

        /** 안경 연결·매물 찾기·펌업의 독립 상태 (화면은 이 값을 읽는다) */
        @Volatile var state: MonitorState = MonitorState()
            private set

        @Volatile var lastMessage: String = ""
            private set

        /** 안경 펌업 진행 중인가 (화면에서 버튼 비활성 표시에 쓴다) */
        @Volatile var isGlassesUpdating: Boolean = false
            private set

        /** 살아 있는 서비스 인스턴스 — WorkManager 스캔이 안경으로 결과를 보낼 때 쓴다 (같은 프로세스) */
        @Volatile private var instance: DealMonitorService? = null

        val glassesCount: Int get() = state.glassesCount

        fun isScanRunning(): Boolean = state.scanActive
        fun isGlassesLinkOn(): Boolean = state.glassesLinkOn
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

        /** 「안경 연결」 — SPP 서버를 열어 안경 접속을 기다린다 (매물 찾기는 별개) */
        fun connectGlasses(context: Context) {
            startForegroundish(context, ACTION_GLASSES_CONNECT)
        }

        /** 「연결 중지」 — 안경 세션·SPP 서버를 정리한다 (매물 찾기는 켜진 채로 둘 수 있다) */
        fun stopGlasses(context: Context) {
            startServiceSafely(context, ACTION_GLASSES_STOP)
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

        fun scanNow(context: Context) {
            startForegroundish(context, ACTION_SCAN_NOW)
        }

        /** 테스트용 가상 급매 알림 — 서비스가 꺼져 있으면 잠깐 켜서 보낸다 */
        fun sendTestAlert(context: Context) {
            startForegroundish(context, ACTION_TEST_ALERT)
        }

        /** 폰 카드에서 「이 후보를 안경으로 보내기」 — 알림 JSON 을 그대로 전달 */
        fun pushAlert(context: Context, alertJson: String) {
            startForegroundish(context, ACTION_PUSH_ALERT) { putExtra(EXTRA_ALERT, alertJson) }
        }

        /** v1.2 「업데이트 확인 · 자동 펌업」 — 최신 릴리스 확인 후 필요하면 안경까지 펌업 */
        fun checkUpdate(context: Context) {
            startForegroundish(context, ACTION_CHECK_UPDATE)
        }

        /** v1.2 「안경 자동 펌업」 — 안경 앱 APK 를 내려받아 블루투스로 보낸다 */
        fun updateGlasses(context: Context) {
            startForegroundish(context, ACTION_UPDATE_GLASSES)
        }

        /** v1.2 `🎤 음성 명령` — 폰에서 듣기 시작 */
        fun startVoice(context: Context) {
            startForegroundish(context, ACTION_VOICE_START)
        }

        fun cancelVoice(context: Context) {
            startServiceSafely(context, ACTION_VOICE_CANCEL)
        }

        /** 폰에서 안경 음성 제어를 켜고 끈 것을 연결된 안경에 바로 알린다 */
        fun syncSettings(context: Context) {
            if (!state.glassesLinkOn) return
            startServiceSafely(context, ACTION_SYNC_SETTINGS)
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

        // ── v1.15: WorkManager 스캔 작업 ↔ 화면·안경 ────────────────────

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

        /** 예약 스캔이 찾은 새 급매 — 안경 연결 서비스가 살아 있고 안경이 붙어 있으면 SPP 로 보낸다 */
        fun deliverAlertsFromWorker(context: Context, fresh: List<DealAlert>) {
            val svc = instance ?: return
            if (fresh.isEmpty()) return
            svc.handler.post {
                if (!state.glassesLinkOn) return@post
                try {
                    for (alert in fresh) svc.link.broadcast(DealCodec.encodeDeal(alert))
                    svc.link.broadcastStatus(svc.prefs.scanStatus.copy(message = lastMessage.ifBlank { svc.prefs.lastStatus }))
                    svc.updateNotification()
                } catch (e: Exception) {
                    Log.w(TAG, "예약 스캔 결과 안경 전송 실패: ${e.message}")
                }
            }
        }

        private fun broadcastStateTo(context: Context) {
            try {
                context.sendBroadcast(Intent(ACTION_STATE).setPackage(context.packageName))
            } catch (_: Exception) {
            }
        }

        /** v1.15 — 서비스가 반드시 포그라운드로 시작해야 하는 동작 (Activity·음성에서만) */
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
    private lateinit var link: GlassesLink
    private lateinit var updater: UpdateManager
    private lateinit var voice: VoiceController
    private val handler = Handler(Looper.getMainLooper())
    private var scanThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var foregrounded = false
    private var foregroundTypes: Int = ForegroundPolicy.NONE

    // v1.2 — 안경 펌업·음성
    private var apkPushThread: Thread? = null
    @Volatile private var apkPushRunning = false
    @Volatile private var lastAutoPushCheckAt = 0L
    private var voiceOneShot = false

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        prefs.migrateAlertCache()   // v1.6 → v1.8 — 예전 캐시(위치 없음·이상치·25~39% 카드) 정리
        // v1.15 — 프로세스가 새로 떠도 「매물 찾기」 켜짐을 Prefs 에서 복원
        if (prefs.scanActive) state = state.startScan()
        updater = UpdateManager(this, prefs)
        link = GlassesLink(
            context = this,
            onClientChanged = {
                handler.post { onClientsChanged() }
            },
            onMessage = { line -> handler.post { handleGlassesMessage(line) } }
        )
        voice = VoiceController(
            context = this,
            onStatus = { status -> handler.post { onVoiceStatus(status) } },
            onCommand = { command, heard -> handler.post { onVoiceCommand(command, heard) } }
        )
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
            ACTION_GLASSES_CONNECT -> connectGlassesInternal()
            ACTION_GLASSES_STOP -> disconnectGlassesInternal()
            ACTION_START_SCAN, ACTION_START -> startScanInternal()
            ACTION_STOP_SCAN, ACTION_STOP -> stopScanInternal()
            ACTION_SCAN_NOW -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                runScan(auto = false, oneShot = true)
            }
            ACTION_TEST_ALERT -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                state = state.beginOneShot()
                try {
                    sendTestAlert()
                } finally {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            ACTION_PUSH_ALERT -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                state = state.beginOneShot()
                try {
                    val json = intent.getStringExtra(EXTRA_ALERT)
                    val sent = if (json.isNullOrBlank()) 0 else link.broadcastAlert(json)
                    lastMessage = if (sent > 0) "안경 ${sent}대에 알림 전송" else "안경 연결 대기 — 앱을 켜면 표시됩니다"
                    updateNotification()
                    broadcastState()
                } finally {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            ACTION_CHECK_UPDATE -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                state = state.beginOneShot()
                runUpdateCheck(thenPush = true) {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            ACTION_UPDATE_GLASSES -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                startGlassesUpdate(manual = true)
            }
            ACTION_VOICE_START -> {
                if (!ensureForeground(dataSyncWork = true)) return stopUnstartable()
                beginVoiceListen()
            }
            ACTION_VOICE_CANCEL -> {
                voice.cancel()
                endVoiceOneShot()
            }
            ACTION_SYNC_SETTINGS -> {
                sendSettings()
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

    // ── 안경 연결 / 연결 중지 ──────────────────────────────────────────

    private fun connectGlassesInternal() {
        if (state.glassesLinkOn) {
            updateNotification()
            broadcastState()
            return
        }
        // v1.15 — connectedDevice 포그라운드 타입은 BLUETOOTH_CONNECT 권한이 있어야 쓸 수 있고,
        // 이 권한 없이는 SPP 서버(BluetoothAdapter.listen…)도 열 수 없다
        if (!hasBluetoothConnectPermission()) {
            lastMessage = "블루투스 권한(BLUETOOTH_CONNECT)을 허용해야 안경에 연결할 수 있습니다"
            prefs.lastServiceNote = lastMessage
            broadcastState()
            stopIfIdle()
            return
        }
        state = state.connectGlasses()
        if (!ensureForeground(dataSyncWork = false)) {
            state = state.stopGlasses()
            stopUnstartable()
            return
        }
        link.start()
        lastMessage = "안경 연결 대기 중"
        updateNotification()
        broadcastState()
        Log.i(TAG, "안경 연결 모드 시작 — SPP 서버 대기 (매물 찾기 ${if (state.scanActive) "켜짐" else "꺼짐"})")
    }

    private fun disconnectGlassesInternal() {
        if (!state.glassesLinkOn) {
            stopIfIdle()
            return
        }
        // 1) 안경의 TTS/오디오를 먼저 멈추게 clear 를 보낸다
        try { link.broadcast(DealCodec.encodeClear()) } catch (_: Exception) {}
        // 2) SPP 서버·세션 정리
        link.stop()
        state = state.stopGlasses()
        lastMessage = "안경 연결 중지"
        broadcastState()
        // 남은 작업(스캔·펌업 등)이 있으면 dataSync 타입만으로 다시 잡고, 없으면 정리한다
        stopIfIdle()
        Log.i(TAG, "안경 연결 중지 — SPP 서버·세션 정리")
    }

    private fun onClientsChanged() {
        val count = link.clientCount
        state = state.onClientCount(count)
        if (state.glassesLinkOn && count > 0) {
            link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage.ifBlank { prefs.lastStatus }))
            prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
            sendSettings()
            scheduleAutoPushCheck()
        }
        updateNotification()
        broadcastState()
    }

    /** 연결 직후 안경이 version_info 를 보낼 시간을 조금 준 뒤 자동 펌업 여부를 본다 */
    private fun scheduleAutoPushCheck() {
        handler.removeCallbacks(autoPushCheck)
        handler.postDelayed(autoPushCheck, AUTO_PUSH_GRACE_MS)
    }

    private val autoPushCheck = Runnable { maybeAutoPushGlasses("안경 연결") }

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
        if (state.glassesLinkOn) {
            Log.i(TAG, "매물 찾기 종료 — 안경 연결은 유지")
        }
        onScanFlagChanged()
    }

    /** 스캔 켜짐/꺼짐이 바뀐 뒤 — 안경 연결로 살아 있는 서비스만 갱신하고, 할 일 없으면 정리 */
    private fun onScanFlagChanged() {
        if (state.glassesLinkOn) {
            updateNotification()
            broadcastState()
        } else {
            broadcastState()
            stopIfIdle()
        }
    }

    private fun stopIfIdle() {
        if (state.foregroundNeeded) {
            // v1.15 — 남은 포그라운드 작업에 맞게 타입을 다시 계산한다
            //   (안경 연결만 남으면 connectedDevice — dataSync 타입은 실제 작업 중에만 얹는다)
            if (ensureForeground(dataSyncWork = state.oneShotPending > 0)) return
            // 블루투스 권한 회수 등으로 포그라운드를 잡을 수 없으면 안전하게 정리한다
        }
        teardownAndStop()
    }

    /** 진행 중인 포그라운드 작업이 없을 때 — 스캔·SPP·세션·알림·WakeLock 정리 후 종료 */
    private fun teardownAndStop() {
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
        apkPushThread?.interrupt()
        apkPushThread = null
        apkPushRunning = false
        isGlassesUpdating = false
        voice.release()
        voiceOneShot = false
        link.stop()
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        foregroundTypes = ForegroundPolicy.NONE
        // 주기 스캔 켜짐 상태는 Prefs 에 남아 WorkManager 예약이 이어 간다
        state = MonitorState(scanActive = prefs.scanActive)
        broadcastState()
        stopSelf()
        Log.i(TAG, "서비스 종료 — 스캔·SPP·세션·알림 정리 완료 (주기 스캔 ${if (prefs.scanActive) "유지" else "꺼짐"})")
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
            link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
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
                // 새 급매만 안경으로 — 안경이 연결돼 있을 때만 전송된다
                if (state.glassesLinkOn) {
                    for (alert in outcome.fresh) {
                        link.broadcast(DealCodec.encodeDeal(alert))
                    }
                    link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
                }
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

    private fun sendTestAlert() {
        val alert = DealAlert.sample()
        val sent = link.broadcastAlert(DealCodec.encodeDeal(alert))
        prefs.lastAlerts = ScanRunner.mergeAlerts(prefs.lastAlerts, listOf(alert))
        lastMessage = if (sent > 0) {
            "테스트 알림을 안경 ${sent}대에 보냈습니다"
        } else {
            "테스트 알림 준비 완료 — 안경 앱을 켜면 이 알림이 표시됩니다"
        }
        prefs.lastStatus = lastMessage
        updateNotification()
        broadcastState()
    }

    // ── 안경에서 온 메시지 ────────────────────────────────────────────

    private fun handleGlassesMessage(line: String) {
        when (DealCodec.typeOf(line)) {
            "hello" -> {
                link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage.ifBlank { prefs.lastStatus }))
                prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
                sendSettings()
                scheduleAutoPushCheck()
            }
            "next" -> {
                prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
            }
            "version_info" -> {
                val version = DealCodec.decodeVersionInfo(line) ?: return
                prefs.glassesVersionCode = version.versionCode
                prefs.glassesVersionName = version.versionName
                Log.i(TAG, "안경 앱 버전: ${version.versionCode} (${version.versionName})")
                sendSettings()
                maybeAutoPushGlasses("안경 버전 보고")
            }
            "voice_start" -> {
                if (ensureForeground(dataSyncWork = true)) beginVoiceListen()
            }
            "apk_result" -> {
                val result = DealCodec.decodeApkResult(line) ?: return
                lastMessage = if (result.ok) {
                    val v = prefs.lastPushedGlassesVersionCode
                    "안경 앱 도착 — 안경 화면에서 설치를 확인하세요" + if (v > 0) " (v$v)" else ""
                } else {
                    "안경 앱 확인 실패: ${result.message.ifBlank { "다시 시도해 주세요" }}"
                }
                prefs.lastStatus = lastMessage
                publish()
            }
            else -> Unit
        }
    }

    private fun sendSettings() {
        link.broadcast(DealCodec.encodeSettings(SettingsMessage(voiceEnabled = prefs.voiceControlEnabled)))
    }

    // ── v1.2: 안경 앱 펌업 (APK 조각 전송) ────────────────────────────

    private fun maybeAutoPushGlasses(reason: String) {
        if (apkPushRunning) return
        if (!prefs.autoPushGlasses) return
        if (!state.glassesLinkOn || link.clientCount <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastAutoPushCheckAt < 60_000L) return
        lastAutoPushCheckAt = now
        Thread {
            val release = updater.fetchReleaseBlocking() ?: return@Thread
            val should = UpdatePolicy.shouldPushGlasses(
                glassesVersionCode = prefs.glassesVersionCode,
                remoteVersionCode = release.versionCode,
                autoPushEnabled = prefs.autoPushGlasses,
                glassesConnected = link.clientCount > 0,
                alreadyPushedVersionCode = prefs.lastPushedGlassesVersionCode
            )
            Log.i(
                TAG,
                "자동 펌업 판단($reason): 안경=${prefs.glassesVersionCode} 원격=${release.versionCode} " +
                    "이미보냄=${prefs.lastPushedGlassesVersionCode} → $should"
            )
            if (should) handler.post { startGlassesUpdate(manual = false) }
        }.start()
    }

    /**
     * 안경 앱 APK 를 준비(필요하면 내려받기)해 블루투스 SPP 로 조각내어 보낸다.
     * 진행률은 `안경 전송 중 45%...` 로 알림·폰 상태줄에 표시된다.
     */
    private fun startGlassesUpdate(manual: Boolean) {
        if (apkPushRunning) {
            lastMessage = "이미 안경 앱을 보내는 중입니다"
            publish()
            return
        }
        if (!state.glassesLinkOn || link.clientCount <= 0) {
            lastMessage = "안경이 연결되지 않았습니다 — 안경 연결을 먼저 켜세요"
            publish()
            // 전경 서비스만 켜 둔 채 남지 않게 정리한다 (안경 연결·스캔이 없으면 종료)
            stopIfIdle()
            return
        }
        apkPushRunning = true
        isGlassesUpdating = true
        state = state.beginOneShot()
        if (!ensureForeground(dataSyncWork = true)) {
            apkPushRunning = false
            isGlassesUpdating = false
            state = state.endOneShot()
            stopUnstartable()
            return
        }
        acquireWakeLock()
        lastMessage = if (manual) "안경 앱 준비 중…" else "새 안경 앱 자동 펌업 준비 중…"
        publish()

        val thread = Thread {
            var ok = false
            var message = ""
            try {
                val release = updater.fetchReleaseBlocking()
                val code = release?.versionCode ?: 0
                if (release == null || code <= 0) {
                    message = "릴리스 정보를 확인하지 못했습니다"
                } else {
                    val download = updater.downloadBlocking(ReleaseInfo.GLASSES_ASSET) { sent, total ->
                        lastMessage = UpdatePolicy.downloadProgressText(sent, total)
                        publish()
                    }
                    if (!download.ok || download.file == null) {
                        message = download.message
                    } else {
                        message = streamApkToGlasses(download.file, code, release.versionName)
                        ok = message.isBlank()
                        if (ok) {
                            prefs.lastPushedGlassesVersionCode = code
                            message = UpdatePolicy.transferDoneText("v${release.versionName}")
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "안경 펌업 실패", e)
                message = e.message ?: "알 수 없는 오류"
            } finally {
                val finalMessage = if (ok) message else UpdatePolicy.transferFailedText(message)
                lastMessage = finalMessage
                prefs.lastStatus = finalMessage
                apkPushRunning = false
                isGlassesUpdating = false
                handler.post {
                    state = state.endOneShot()
                    publish()
                    releaseWakeLock()
                    stopIfIdle()
                }
            }
        }
        apkPushThread = thread
        thread.start()
    }

    /** 파일을 조각내어 보낸다 — 성공하면 빈 문자열, 실패하면 이유 */
    private fun streamApkToGlasses(file: java.io.File, versionCode: Int, versionName: String): String {
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return "APK 파일이 비어 있습니다"
        val total = ApkTransfer.totalChunks(bytes.size.toLong())
        val sha = ApkTransfer.sha256Hex(bytes)
        val start = DealCodec.encodeApkStart(
            ApkStartInfo(
                totalSize = bytes.size.toLong(),
                totalChunks = total,
                sha256 = sha,
                versionCode = versionCode,
                versionName = versionName,
                target = ApkStartInfo.TARGET_GLASSES
            )
        )
        if (link.broadcast(start) <= 0) return "안경이 연결되어 있지 않습니다"
        lastMessage = UpdatePolicy.transferProgressText(0, total)
        publish()
        var index = 0
        while (index < total) {
            val chunk = ApkTransfer.encodeChunk(bytes, index)
            if (link.broadcast(DealCodec.encodeApkChunk(index, chunk)) <= 0) {
                return "안경 연결이 끊겼습니다 ($index/$total)"
            }
            index++
            if (index % 20 == 0 || index == total) {
                lastMessage = UpdatePolicy.transferProgressText(index, total)
                publish()
            }
        }
        link.broadcast(DealCodec.encodeApkEnd())
        return ""
    }

    // ── v1.2: 업데이트 확인 ───────────────────────────────────────────

    /** 최신 릴리스 확인 — thenPush 이면 안경 펌업도 이어서 판단한다. 끝나면 [onDone] 을 메인에서 부른다. */
    private fun runUpdateCheck(thenPush: Boolean, onDone: () -> Unit) {
        lastMessage = "업데이트 확인 중…"
        publish()
        Thread {
            val release = updater.fetchReleaseBlocking(force = true)
            val newer = release != null && UpdatePolicy.isNewer(release.versionCode, BuildConfig.VERSION_CODE)
            val glasses = prefs.glassesVersionCode
            val text = when {
                release == null -> "업데이트 정보를 확인하지 못했습니다 (네트워크·릴리스 확인)"
                newer -> "새 버전 있음 (${release.displayVersion()}) — 폰 앱에서 업데이트하세요"
                else -> "최신 버전 사용 중 (v${BuildConfig.VERSION_NAME})"
            }
            val glassesBehind = release != null && glasses < release.versionCode
            lastMessage = text + if (glassesBehind) " · 안경 앱도 새 버전 있음" else ""
            prefs.lastStatus = lastMessage
            publish()
            handler.post {
                if (thenPush) maybeAutoPushGlasses("업데이트 확인")
                onDone()
            }
        }.start()
    }

    // ── v1.2: 음성 명령 ──────────────────────────────────────────────

    private fun beginVoiceListen() {
        if (!voiceOneShot) {
            state = state.beginOneShot()
            voiceOneShot = true
        }
        voice.start()
    }

    private fun endVoiceOneShot() {
        if (!voiceOneShot) return
        voiceOneShot = false
        state = state.endOneShot()
        stopIfIdle()
    }

    private fun onVoiceStatus(status: VoiceStatus) {
        link.broadcast(DealCodec.encodeVoiceStatus(status))
        lastMessage = when (status.state) {
            VoiceStatus.STATE_LISTENING -> "음성 듣는 중... ${status.text}".trim()
            VoiceStatus.STATE_RECOGNIZED -> "음성 명령: ${status.text}"
            VoiceStatus.STATE_ERROR -> "음성: ${status.text}"
            else -> lastMessage
        }
        publish()
        if (status.state != VoiceStatus.STATE_LISTENING) endVoiceOneShot()
    }

    private fun onVoiceCommand(command: VoiceCommand, heard: String) {
        Log.i(TAG, "음성 명령 실행: $command (\"$heard\")")
        when (command) {
            VoiceCommand.NEXT, VoiceCommand.DETAIL, VoiceCommand.SUMMARY, VoiceCommand.CLOSE -> {
                // 안경 화면 안에서 끝나는 동작 — 안경이 voice_status 를 받아 직접 바꾼다
            }
            VoiceCommand.SCAN -> {
                if (ensureForeground(dataSyncWork = true)) runScan(auto = false, oneShot = true)
            }
            VoiceCommand.STOP_SCAN -> stopScanInternal()
            VoiceCommand.STOP_CONNECT -> disconnectGlassesInternal()
            VoiceCommand.UPDATE -> {
                if (ensureForeground(dataSyncWork = true)) {
                    state = state.beginOneShot()
                    runUpdateCheck(thenPush = true) {
                        state = state.endOneShot()
                        stopIfIdle()
                    }
                }
            }
            VoiceCommand.UNKNOWN -> Unit
        }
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

        // 1) 진행 중인 스캔·전송·음성 정리
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
        apkPushThread?.interrupt()
        apkPushThread = null
        apkPushRunning = false
        isGlassesUpdating = false
        voice.release()
        voiceOneShot = false
        link.stop()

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
        isGlassesUpdating -> "Balni 부동산 급매 · 안경 앱 보내는 중"
        state.scanActive -> "Balni 부동산 급매 · 매물 찾는 중"
        state.glassesLinkOn -> "Balni 부동산 급매 · 안경 연결 중"
        else -> "Balni 부동산 급매 · 잠깐 실행 중"
    }

    private fun notificationText(): String {
        val glasses = state.glassesLabel
        val scan = state.scanLabel(prefs.intervalDays)
        val last = if (prefs.lastScanAt > 0 && state.scanActive) {
            " · 마지막 " + lastScanLabel(prefs.lastScanAt)
        } else ""
        val msg = lastMessage.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        return "$glasses · $scan$last$msg"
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
        if (state.glassesLinkOn) {
            val stopGlassesIntent = PendingIntent.getService(
                this, 2, Intent(this, DealMonitorService::class.java).setAction(ACTION_GLASSES_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.stat_sys_data_bluetooth, "연결 중지", stopGlassesIntent)
        }
        return builder.build()
    }

    private fun updateNotification() {
        if (!foregrounded) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    /** 어느 스레드에서든 알림·화면 상태를 갱신 */
    private fun publish() {
        updateNotification()
        broadcastState()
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

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BalniAptDeal::scan").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "WakeLock 실패: ${e.message}")
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = null
    }

    // ── v1.15: 포그라운드 타입·예외 방어 ─────────────────────────────

    private fun hasBluetoothConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /**
     * v1.15 — 지금 필요한 포그라운드 타입으로 서비스를 전경으로 만든다.
     *
     *  · 안경 연결은 connectedDevice(시간 제한 없음), 실제 스캔·업데이트 중에만 dataSync 를 얹는다.
     *  · `ForegroundServiceStartNotAllowedException`(API 31+) · `SecurityException` · `IllegalStateException`
     *    이 나도 앱이 죽지 않고 false 를 돌려준다 — 부른 쪽은 서비스를 정리([stopUnstartable])한다.
     *  · connectedDevice 권한 문제(SecurityException)면 dataSync 만 남겨 한 번 다시 시도한다.
     */
    private fun ensureForeground(dataSyncWork: Boolean = false): Boolean {
        val decision = ForegroundPolicy.decide(
            glassesLinkOn = state.glassesLinkOn,
            bluetoothConnectGranted = hasBluetoothConnectPermission(),
            dataSyncWork = dataSyncWork || state.scanning || isGlassesUpdating || apkPushRunning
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
        if (bits and ForegroundPolicy.CONNECTED_DEVICE != 0) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        return type
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        apkPushThread?.interrupt()
        apkPushRunning = false
        isGlassesUpdating = false
        if (::voice.isInitialized) voice.release()
        if (::link.isInitialized) link.stop()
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
