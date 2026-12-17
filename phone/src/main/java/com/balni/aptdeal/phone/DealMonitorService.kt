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
 * 「매물 찾기 시작」 동안 도는 전경 서비스.
 *  · 블루투스 SPP 서버로 안경과 연결
 *  · 설정한 간격(15분/30분/1시간)마다 급매 스캔
 *  · 새 급매를 안경 HUD 로 밀어 준다
 * 「매물 찾기 종료」를 누르면 스캔 루프·SPP 서버·세션·전경 알림·WakeLock 을 모두 정리한다
 * (Balni 내비의 `연결 끊기`와 같은 동작).
 */
class DealMonitorService : Service() {

    companion object {
        private const val TAG = "DealMonitor"
        const val ACTION_START = "com.balni.aptdeal.phone.START"
        const val ACTION_STOP = "com.balni.aptdeal.phone.STOP"
        const val ACTION_SCAN_NOW = "com.balni.aptdeal.phone.SCAN_NOW"
        const val ACTION_TEST_ALERT = "com.balni.aptdeal.phone.TEST_ALERT"
        const val ACTION_PUSH_ALERT = "com.balni.aptdeal.phone.PUSH_ALERT"
        const val EXTRA_ALERT = "alertJson"
        const val ACTION_STATE = "com.balni.aptdeal.phone.STATE"

        private const val CHANNEL_ID = "balni_apt_deal_monitor"
        private const val NOTIFICATION_ID = 4101

        @Volatile var running: Boolean = false
            private set

        @Volatile var glassesCount: Int = 0
            private set

        @Volatile var lastMessage: String = ""
            private set

        fun start(context: Context) {
            val intent = Intent(context, DealMonitorService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_STOP))
        }

        fun scanNow(context: Context) {
            context.startService(Intent(context, DealMonitorService::class.java).setAction(ACTION_SCAN_NOW))
        }

        /** 「테스트용 가상 급매 알림」 — 서비스가 꺼져 있으면 켜서라도 한 번 보낸다 */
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

        fun isRunning(): Boolean = running
    }

    private lateinit var prefs: Prefs
    private lateinit var link: GlassesLink
    private val handler = Handler(Looper.getMainLooper())
    private var scanThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var nextScanAt: Long = 0L
    private var scanning = false

    private val scanTicker = object : Runnable {
        override fun run() {
            if (!running) return
            val interval = prefs.intervalMinutes
            if (interval > 0 && System.currentTimeMillis() >= nextScanAt) {
                nextScanAt = System.currentTimeMillis() + interval * 60_000L
                runScan(auto = true)
            }
            updateNotification()
            handler.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        link = GlassesLink(
            context = this,
            onClientChanged = {
                glassesCount = link.clientCount
                handler.post {
                    updateNotification()
                    if (glassesCount > 0) {
                        link.broadcastStatus(prefs.scanStatus)
                        prefs.lastAlerts.lastOrNull()?.let { link.broadcast(DealCodec.encodeDeal(it)) }
                    }
                    sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
                }
            },
            onMessage = { line -> handleGlassesMessage(line) }
        )
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_TEST_ALERT -> {
                if (!running) startMonitoring()
                sendTestAlert()
            }
            ACTION_PUSH_ALERT -> {
                if (!running) startMonitoring()
                val json = intent.getStringExtra(EXTRA_ALERT)
                val sent = if (json.isNullOrBlank()) 0 else link.broadcastAlert(json)
                lastMessage = if (sent > 0) "안경 ${sent}대에 알림 전송" else "안경 연결 대기 — 앱을 켜면 표시됩니다"
                updateNotification()
                sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
            }
            ACTION_SCAN_NOW -> {
                if (!running) startMonitoring()
                runScan(auto = false)
            }
            else -> startMonitoring()
        }
        return START_STICKY
    }

    private fun startMonitoring() {
        if (running) {
            updateNotification()
            return
        }
        running = true
        acquireWakeLock()
        startForeground(NOTIFICATION_ID, buildNotification("매물을 찾는 중입니다"))
        link.start()
        nextScanAt = System.currentTimeMillis() + 3_000L   // 시작 직후 한 번 스캔
        handler.post(scanTicker)
        lastMessage = "매물 찾기 시작 (${prefs.intervalMinutes}분 간격)"
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
        Log.i(TAG, "모니터링 시작 — ${prefs.intervalMinutes}분 간격")
    }

    private fun stopEverything() {
        running = false
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        scanThread = null
        link.stop()
        glassesCount = 0
        releaseWakeLock()
        lastMessage = "매물 찾기 종료"
        stopForegroundCompat()
        stopSelf()
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
        Log.i(TAG, "모니터링 종료 — 스캔·SPP·알림 정리 완료")
    }

    private fun runScan(auto: Boolean) {
        if (scanning) return
        val key = prefs.dataKey
        if (key.isBlank()) {
            lastMessage = "data.go.kr 서비스키를 먼저 입력하세요"
            link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
            updateNotification()
            sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
            return
        }
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        if (regions.isEmpty()) {
            lastMessage = "지역을 하나 이상 선택하세요"
            link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
            updateNotification()
            sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
            return
        }
        scanning = true
        lastMessage = "스캔 중… ${regions.size}개 지역"
        updateNotification()
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))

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
                lastMessage = if (result.ok) result.message
                else "${result.message}"
                if (result.ok) {
                    prefs.lastScanAt = System.currentTimeMillis()
                    prefs.lastAlerts = mergeAlerts(prefs.lastAlerts, result.alerts)
                    prefs.markAlerted(result.alerts.map { it.id })
                }
                prefs.lastStatus = lastMessage
                // 새 알림만 안경으로
                val fresh = result.alerts.filter { !alertedBefore(result.alerts, it) }
                for (alert in result.alerts) {
                    link.broadcast(DealCodec.encodeDeal(alert))
                }
                link.broadcastStatus(prefs.scanStatus.copy(message = lastMessage))
                Log.i(TAG, "스캔 완료: ${result.message} (새 알림 ${fresh.size}, 후보 ${result.alerts.size}, 호출 ${result.apiCalls})")
            } catch (e: Exception) {
                lastMessage = "스캔 오류: ${e.message}"
                prefs.lastStatus = lastMessage
                Log.w(TAG, "스캔 실패", e)
            } finally {
                scanning = false
                handler.post {
                    updateNotification()
                    sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
                }
            }
        }
        scanThread = thread
        thread.start()
    }

    /** 이미 알림을 보낸 id 는 다시 보내지 않는다(폰 카드에는 남긴다). */
    private fun alertedBefore(all: List<DealAlert>, alert: DealAlert): Boolean {
        val ids = all.map { it.id }.toSet()
        return ids.size > 0 && prefs.wasAlerted(alert.id)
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
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
    }

    private fun handleGlassesMessage(line: String) {
        when (DealCodec.typeOf(line)) {
            "hello" -> {
                link.broadcastStatus(prefs.scanStatus)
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

    private fun buildNotification(text: String): Notification {
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, DealMonitorService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Balni 부동산 급매 · 매물 찾는 중")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "매물 찾기 종료", stopIntent)
            .build()
    }

    private fun updateNotification() {
        if (!running) return
        val glasses = if (glassesCount > 0) "안경 ${glassesCount}대 연결" else "안경 대기"
        val last = if (prefs.lastScanAt > 0) {
            " · 마지막 " + SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(prefs.lastScanAt))
        } else ""
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification("$glasses$last · $lastMessage"))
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
        running = false
        handler.removeCallbacksAndMessages(null)
        scanThread?.interrupt()
        link.stop()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
