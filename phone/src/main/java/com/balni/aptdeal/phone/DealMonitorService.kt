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
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「안경 연결」과 「매물 찾기」를 따로 켜고 끄는 전경 서비스 (v1.1).
 *
 *  · 안경 연결(블루투스 SPP 서버): 매물 찾기를 끄고도 안경 연결을 유지한다.
 *      안경 연결 → `안경 연결 대기 중` → 안경 앱 접속 시 `안경 연결됨 (1대)`
 *      연결 중지 → 안경에 `clear`(TTS/오디오 중지)를 보낸 뒤 SPP 서버·세션을 정리
 *  · 매물 찾기(주기 스캔): 안경 연결과 무관하게 켜고 끈다. 안경이 연결돼 있으면
 *      새 급매만 자동으로 안경 HUD 로 밀어 준다.
 *  · 전경 서비스는 둘 중 하나라도 켜져 있거나 임시 작업(지금 한 번 스캔·테스트 알림)이
 *      진행 중이면 살아 있고, 모두 꺼지면 스캔·SPP·세션·알림·WakeLock 을 정리하고 종료한다.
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
        const val EXTRA_ALERT = "alertJson"
        const val ACTION_STATE = "com.balni.aptdeal.phone.STATE"

        private const val CHANNEL_ID = "balni_apt_deal_monitor"
        private const val NOTIFICATION_ID = 4101

        /** 안경 연결·매물 찾기의 독립 상태 (화면은 이 값을 읽는다) */
        @Volatile var state: MonitorState = MonitorState()
            private set

        @Volatile var lastMessage: String = ""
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

        /** 「테스트용 가상 급매 알림」 — 서비스가 꺼져 있으면 잠깐 켜서 보낸다 */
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

        private fun startForegroundish(context: Context, action: String) {
            val intent = Intent(context, DealMonitorService::class.java).setAction(action)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var link: GlassesLink
    private val handler = Handler(Looper.getMainLooper())
    private var scanThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var nextScanAt: Long = 0L
    private var foregrounded = false

    private val scanTicker = object : Runnable {
        override fun run() {
            if (!state.scanActive) return
            val interval = prefs.intervalMinutes
            if (interval > 0 && System.currentTimeMillis() >= nextScanAt) {
                nextScanAt = System.currentTimeMillis() + interval * 60_000L
                runScan(auto = true)
            }
            updateNotification()
            if (state.scanActive) handler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        link = GlassesLink(
            context = this,
            onClientChanged = {
                handler.post { onClientsChanged() }
            },
            onMessage = { line -> handleGlassesMessage(line) }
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
            // 매물 찾기는 켜진 채로 둔다 — 전경 서비스 유지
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
        }
        updateNotification()
        broadcastState()
    }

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
        nextScanAt = System.currentTimeMillis() + 3_000L   // 시작 직후 한 번 스캔
        handler.removeCallbacks(scanTicker)
        handler.postDelayed(scanTicker, 3_000L)
        lastMessage = "매물 찾기 시작 (${prefs.intervalMinutes}분 간격)"
        updateNotification()
        broadcastState()
        Log.i(TAG, "매물 찾기 시작 — ${prefs.intervalMinutes}분 간격")
    }

    private fun stopScanInternal() {
        val wasActive = state.scanActive
        state = state.stopScan()
        handler.removeCallbacks(scanTicker)
        if (wasActive) lastMessage = "매물 찾기 종료"
        broadcastState()
        if (state.serviceNeeded) {
            // 안경 연결은 유지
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

    /** 모든 전경 작업이 끝났을 때 — 스캔 스레드·SPP·세션·알림·WakeLock 정리 후 종료 */
    private fun teardownAndStop() {
        if (state.serviceNeeded) return
        state = state.stopAll()
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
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
                val blogSource = if (prefs.naverId.isNotBlank() && prefs.naverSecret.isNotBlank()) {
                    ApiBlogSource(prefs.naverId, prefs.naverSecret)
                } else {
                    object : BlogSource {
                        override fun blog(query: String, display: Int) = emptyList<com.balni.aptdeal.shared.parse.BlogSnippet>()
                        override fun image(query: String) = ""
                    }
                }
                val scanner = DealScanner(ApiTradeSource(key), blogSource)
                val result = scanner.scan(
                    regions = regions,
                    periodMonths = prefs.periodMonths,
                    band = prefs.areaBand,
                    thresholdPct = prefs.thresholdPct
                )
                lastMessage = result.message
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

    private fun handleGlassesMessage(line: String) {
        when (DealCodec.typeOf(line)) {
            "hello" -> {
                link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage.ifBlank { prefs.lastStatus }))
                prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
            }
            "next" -> {
                prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
            }
            else -> Unit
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
        state.scanActive -> "Balni 부동산 급매 · 매물 찾는 중"
        state.glassesLinkOn -> "Balni 부동산 급매 · 안경 연결 중"
        else -> "Balni 부동산 급매 · 잠깐 실행 중"
    }

    private fun notificationText(): String {
        val glasses = state.glassesLabel
        val scan = state.scanLabel(prefs.intervalMinutes)
        val last = if (prefs.lastScanAt > 0 && state.scanActive) {
            " · 마지막 " + SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(prefs.lastScanAt))
        } else ""
        val msg = lastMessage.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
        return "$glasses · $scan$last$msg"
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
        link.stop()
        releaseWakeLock()
        state = state.stopAll()
        foregrounded = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
