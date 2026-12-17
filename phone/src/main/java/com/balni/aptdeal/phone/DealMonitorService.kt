package com.balni.aptdeal.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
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
 * 「안경 연결」·「매물 찾기」·「안경 펌업」·「음성 명령」을 한 전경 서비스에서 관리한다.
 *
 *  · 안경 연결(블루투스 SPP 서버): 매물 찾기를 끄고도 안경 연결을 유지한다.
 *  · 매물 찾기(주기 스캔): 안경 연결과 무관하게 켜고 끈다.
 *  · v1.2 안경 펌업: 연결된 안경에 안경 앱 APK 를 조각내어 보내고 진행률(%)을 보여 준다.
 *      연결 시 자동 펌업(기본 켜짐) 또는 사용자가 「안경 자동 펌업」을 누를 때 실행한다.
 *  · v1.2 음성 명령: 안경 한 번 탭(`voice_start`)이나 폰의 `🎤 음성 명령` 으로 듣기 시작,
 *      알아들으면 안경 HUD 상태로 돌려주고 해당 동작(다음·상세·요약·스캔·종료·업데이트)을 실행한다.
 *  · 전경 서비스는 위 작업 중 하나라도 켜져 있거나 임시 작업이 진행 중이면 살아 있고,
 *      모두 끝나면 스캔·SPP·세션·알림·WakeLock 을 정리하고 종료한다.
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

        private const val CHANNEL_ID = "balni_apt_deal_monitor"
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

        val glassesCount: Int get() = state.glassesCount

        fun isScanRunning(): Boolean = state.scanActive
        fun isGlassesLinkOn(): Boolean = state.glassesLinkOn
        fun isRunning(): Boolean = state.serviceNeeded

        /** 「안경 연결」 — SPP 서버를 열어 안경 접속을 기다린다 (매물 찾기는 별개) */
        fun connectGlasses(context: Context) {
            startForegroundish(context, ACTION_GLASSES_CONNECT)
        }

        /** 「연결 중지」 — 안경 세션·SPP 서버를 정리한다 (매물 찾기는 켜진 채로 둘 수 있다) */
        fun stopGlasses(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_GLASSES_STOP))
        }

        /** 「매물 찾기 시작」 — 주기 스캔만 켠다 */
        fun startScan(context: Context) {
            startForegroundish(context, ACTION_START_SCAN)
        }

        /** 「매물 찾기 종료」 — 주기 스캔만 끈다 */
        fun stopScan(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_STOP_SCAN))
        }

        // v1.0 이름 호환
        fun start(context: Context) = startScan(context)
        fun stop(context: Context) = stopScan(context)

        fun scanNow(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_SCAN_NOW))
        }

        /** 테스트용 가상 급매 알림 — 서비스가 꺼져 있으면 잠깐 켜서 보낸다 */
        fun sendTestAlert(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_TEST_ALERT))
        }

        /** 폰 카드에서 「이 후보를 안경으로 보내기」 — 알림 JSON 을 그대로 전달 */
        fun pushAlert(context: Context, alertJson: String) {
            val intent = Intent(context, DealMonitorService::class.java)
                .setAction(ACTION_PUSH_ALERT)
                .putExtra(EXTRA_ALERT, alertJson)
            context.startService(intent)
        }

        /** v1.2 「업데이트 확인 · 자동 펌업」 — 최신 릴리스 확인 후 필요하면 안경까지 펌업 */
        fun checkUpdate(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_CHECK_UPDATE))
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
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_VOICE_CANCEL))
        }

        /** 폰에서 안경 음성 제어를 켜고 끈 것을 연결된 안경에 바로 알린다 */
        fun syncSettings(context: Context) {
            if (!state.glassesLinkOn) return
            context.startService(
                Intent(context, DealMonitorService::class.java).setAction(ACTION_SYNC_SETTINGS)
            )
        }

        /** v1.4 — 스캔 간격(일)을 바꿨을 때 다음 스캔 시각을 새 간격으로 다시 잡는다 */
        fun rescheduleInterval(context: Context) {
            if (!state.scanActive) return
            context.startService(
                Intent(context, DealMonitorService::class.java).setAction(ACTION_RESYNC_INTERVAL)
            )
        }

        private fun startForegroundish(context: Context, action: String) {
            val intent = Intent(context, DealMonitorService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var link: GlassesLink
    private lateinit var updater: UpdateManager
    private lateinit var voice: VoiceController
    private val handler = Handler(Looper.getMainLooper())
    private var scanThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var nextScanAt: Long = 0L
    private var foregrounded = false

    // v1.2 — 안경 펌업·음성
    private var apkPushThread: Thread? = null
    @Volatile private var apkPushRunning = false
    @Volatile private var lastAutoPushCheckAt = 0L
    private var voiceOneShot = false

    private val scanTicker = object : Runnable {
        override fun run() {
            if (!state.scanActive) return
            val days = prefs.intervalDays
            if (ScanSchedule.isDue(System.currentTimeMillis(), nextScanAt, days)) {
                nextScanAt = ScanSchedule.nextScanAt(System.currentTimeMillis(), days)
                runScan(auto = true)
            }
            updateNotification()
            if (state.scanActive) handler.postDelayed(this, ScanSchedule.TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        prefs.migrateAlertCache()   // v1.6 → v1.8 — 예전 캐시(위치 없음·이상치·25~39% 카드) 정리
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
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_GLASSES_CONNECT -> connectGlassesInternal()
            ACTION_GLASSES_STOP -> disconnectGlassesInternal()
            ACTION_START_SCAN, ACTION_START -> startScanInternal()
            ACTION_STOP_SCAN, ACTION_STOP -> stopScanInternal()
            ACTION_SCAN_NOW -> {
                ensureForeground()
                runScan(auto = false, oneShot = true)
            }
            ACTION_TEST_ALERT -> {
                ensureForeground()
                state = state.beginOneShot()
                try {
                    sendTestAlert()
                } finally {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            ACTION_PUSH_ALERT -> {
                ensureForeground()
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
                ensureForeground()
                state = state.beginOneShot()
                runUpdateCheck(thenPush = true) {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            ACTION_UPDATE_GLASSES -> {
                ensureForeground()
                startGlassesUpdate(manual = true)
            }
            ACTION_VOICE_START -> {
                ensureForeground()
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
        return if (state.serviceNeeded) START_STICKY else START_NOT_STICKY
    }

    // ── 안경 연결 / 연결 중지 ──────────────────────────────────────────

    private fun connectGlassesInternal() {
        if (state.glassesLinkOn) {
            updateNotification()
            broadcastState()
            return
        }
        state = state.connectGlasses()
        ensureForeground()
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
        if (state.serviceNeeded) {
            updateNotification()
        } else {
            stopIfIdle()
        }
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
        if (state.scanActive) {
            updateNotification()
            broadcastState()
            return
        }
        state = state.startScan()
        ensureForeground()
        acquireWakeLock()
        nextScanAt = ScanSchedule.firstScanAt(System.currentTimeMillis())   // 시작 직후 한 번 스캔
        handler.removeCallbacks(scanTicker)
        handler.postDelayed(scanTicker, ScanSchedule.FIRST_SCAN_DELAY_MS)
        lastMessage = "매물 찾기 시작 (${ScanInterval.intervalLabel(prefs.intervalDays)})"
        updateNotification()
        broadcastState()
        Log.i(
            TAG,
            "매물 찾기 시작 — ${ScanInterval.intervalLabel(prefs.intervalDays)} / ${ScanSchedule.intervalText(prefs.intervalDays)}"
        )
    }

    /** v1.4 — 일 단위 간격이 바뀌었을 때 다음 스캔 시각을 새 간격으로 다시 잡는다 */
    private fun rescheduleIntervalInternal() {
        if (!state.scanActive) {
            stopIfIdle()
            return
        }
        val days = prefs.intervalDays
        nextScanAt = ScanSchedule.reschedule(System.currentTimeMillis(), days)
        lastMessage = if (ScanSchedule.enabled(days)) {
            "스캔 간격 변경 — ${ScanInterval.intervalLabel(days)} (${ScanSchedule.intervalText(days)})"
        } else {
            "자동 스캔 꺼짐 — 「지금 한 번 스캔」만 동작합니다"
        }
        publish()
        Log.i(TAG, "스캔 간격 변경 → ${ScanInterval.intervalLabel(days)}")
    }

    private fun stopScanInternal() {
        val wasActive = state.scanActive
        state = state.stopScan()
        handler.removeCallbacks(scanTicker)
        if (wasActive) lastMessage = "매물 찾기 종료"
        broadcastState()
        if (state.serviceNeeded) {
            updateNotification()
            Log.i(TAG, "매물 찾기 종료 — 안경 연결은 유지")
        } else {
            stopIfIdle()
        }
    }

    private fun stopIfIdle() {
        if (state.serviceNeeded) return
        teardownAndStop()
    }

    /** 모든 전경 작업이 끝났을 때 — 스캔·SPP·세션·알림·WakeLock 정리 후 종료 */
    private fun teardownAndStop() {
        if (state.serviceNeeded) return
        state = state.stopAll()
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
        state = state.stopAll()
        releaseWakeLock()
        stopForegroundCompat()
        foregrounded = false
        broadcastState()
        stopSelf()
        Log.i(TAG, "서비스 종료 — 스캔·SPP·세션·알림 정리 완료")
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
        val key = prefs.dataKey
        if (key.isBlank()) {
            lastMessage = "data.go.kr 서비스키를 먼저 입력하세요"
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
        if (regions.isEmpty()) {
            lastMessage = "지역을 하나 이상 선택하세요"
            link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
            updateNotification()
            broadcastState()
            if (oneShot) {
                state = state.endOneShot()
                stopIfIdle()
            }
            return
        }
        state = state.beginScanWork()
        lastMessage = if (oneShot) "지금 한 번 스캔 중… ${regions.size}개 지역" else "스캔 중… ${regions.size}개 지역"
        updateNotification()
        broadcastState()

        val thread = Thread {
            try {
                val tradeSource = ScanSources.trades(prefs)
                val scanner = DealScanner(
                    tradeSource,
                    ScanSources.blog(prefs),
                    includeTradeDrops = prefs.includeTradeDrops
                )
                val result = scanner.scan(
                    regions = regions,
                    periodMonths = prefs.periodMonths,
                    band = prefs.areaBand,
                    thresholdPct = prefs.thresholdPct
                )
                // 상세 자료 0건·fallback 같은 안내는 결과 문장 뒤에 붙인다 (화면 상태줄·안경 상단)
                val note = tradeSource.lastNote?.takeIf { it.isNotBlank() }
                lastMessage = if (note != null) "${result.message} · $note" else result.message
                // v1.6 → v1.8 — 직거래·25% 이상 이상치로 빼낸 건수는 폰 결과줄에만 알려 준다(안경 상태줄은 간결하게)
                prefs.lastFilterNote = result.filterNote
                // 이미 알림을 보낸 매물은 다시 보내지 않는다(폰 카드에는 남는다)
                val fresh = if (result.ok) result.alerts.filter { !prefs.wasAlerted(it.id) } else emptyList()
                if (result.ok) {
                    prefs.lastScanAt = System.currentTimeMillis()
                    prefs.lastAlerts = mergeAlerts(prefs.lastAlerts, result.alerts)
                    prefs.markAlerted(fresh.map { it.id })
                }
                prefs.lastStatus = lastMessage
                // 새 급매만 안경으로 — 안경이 연결돼 있을 때만 전송된다
                if (state.glassesLinkOn) {
                    for (alert in fresh) {
                        link.broadcast(DealCodec.encodeDeal(alert))
                    }
                    link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
                }
                Log.i(TAG, "스캔 완료: ${result.message} (새 알림 ${fresh.size}, 후보 ${result.alerts.size}, 호출 ${result.apiCalls})")
            } catch (e: Exception) {
                lastMessage = "스캔 오류: ${e.message}"
                prefs.lastFilterNote = ""
                prefs.lastStatus = lastMessage
                Log.w(TAG, "스캔 실패", e)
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

    private fun mergeAlerts(old: List<DealAlert>, new: List<DealAlert>): List<DealAlert> {
        val map = LinkedHashMap<String, DealAlert>()
        old.forEach { map[it.id] = it }
        new.forEach { map[it.id] = it }
        return map.values.sortedByDescending { it.timeMs }.take(20)
    }

    private fun sendTestAlert() {
        val alert = DealAlert.sample()
        val sent = link.broadcastAlert(DealCodec.encodeDeal(alert))
        prefs.lastAlerts = mergeAlerts(prefs.lastAlerts, listOf(alert))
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
                ensureForeground()
                beginVoiceListen()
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
        ensureForeground()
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
                    if (!state.scanActive) releaseWakeLock()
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
                ensureForeground()
                runScan(auto = false, oneShot = true)
            }
            VoiceCommand.STOP_SCAN -> stopScanInternal()
            VoiceCommand.STOP_CONNECT -> disconnectGlassesInternal()
            VoiceCommand.UPDATE -> {
                ensureForeground()
                state = state.beginOneShot()
                runUpdateCheck(thenPush = true) {
                    state = state.endOneShot()
                    stopIfIdle()
                }
            }
            VoiceCommand.UNKNOWN -> Unit
        }
    }

    // ── 알림 ────────────────────────────────────────────────────────────

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "부동산 급매 알림",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "실거래가 대비 급매를 찾아 안경으로 알려 줍니다"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun ensureForeground() {
        if (foregrounded) {
            updateNotification()
            return
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        foregrounded = true
    }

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
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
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

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        apkPushThread?.interrupt()
        apkPushRunning = false
        isGlassesUpdating = false
        voice.release()
        link.stop()
        releaseWakeLock()
        state = state.stopAll()
        foregrounded = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
