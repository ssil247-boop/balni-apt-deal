package com.balni.aptdeal.glasses

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.update.ApkTransfer
import com.balni.aptdeal.shared.voice.VoiceCommand
import java.io.File
import java.util.Locale

/**
 * 안경 앱 본 화면 — 폰이 보내는 급매 알림을 HUD 로 보여 준다.
 * 한 번 탭: 다음 알림 / 길게: 요약↔상세 / 두 번 탭: 종료. 새 알림은 TTS 로 한 번 읽어 준다.
 */
class HudActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    companion object {
        private const val TAG = "BalniHud"
        private const val RC_BT = 200
        private const val ROKID_DOUBLE_BACK_ACTION = "com.rokid.glass.homekey.doubleback"
        private const val CLOSING_MESSAGE = "Balni 부동산 급매를 종료합니다"
        private const val CLOSING_MS = 1_500L
        private const val EXIT_ON_STOP_DELAY_MS = 400L
    }

    private lateinit var hudView: HudView
    private lateinit var btClient: BluetoothClient
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var lastSpokenId = ""
    private var launchingExternal = false
    private var shuttingDown = false
    private val handler = Handler(Looper.getMainLooper())
    private var exitRunnable: Runnable? = null
    private var voiceClearRunnable: Runnable? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (scale > 0) level * 100 / scale else -1
            hudView.state = hudView.state.copy(batteryLevel = pct)
        }
    }

    private val doubleBackReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ROKID_DOUBLE_BACK_ACTION) shutdown()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hud)
        goFullscreen()
        hudView = findViewById(R.id.hudView)

        hudView.onSingleTap = {
            // v1.2 — 음성 제어가 켜져 있으면 한 번 탭 = 듣기 시작, 꺼져 있으면 다음 알림
            if (hudView.state.voiceEnabled) {
                hudView.state = hudView.state.withVoiceListening()
                btClient.sendVoiceStart()
                speakText("말씀하세요")
            } else {
                val before = hudView.state.index
                hudView.state = hudView.state.next()
                if (hudView.state.index == before) btClient.sendNext()
            }
        }
        hudView.onLongPress = { hudView.state = hudView.state.toggleDetail() }
        hudView.onDoubleTap = { shutdown() }

        tts = TextToSpeech(this, this)
        btClient = BluetoothClient(
            context = this,
            onDeal = { alert ->
                runOnUiThread {
                    hudView.state = hudView.state.withAlert(alert)
                    speak(alert)
                }
            },
            onStatus = { status ->
                runOnUiThread { hudView.state = hudView.state.withStatus(status) }
            },
            onConnection = { connected ->
                runOnUiThread { hudView.state = hudView.state.copy(btConnected = connected) }
            },
            onClear = {
                // 폰에서 「연결 중지」를 누르면 안경 TTS/오디오를 즉시 멈추고 대기 화면으로
                runOnUiThread {
                    tts?.stop()
                    lastSpokenId = ""
                    hudView.state = hudView.state.cleared()
                }
            },
            onSettings = { settings ->
                // 폰의 `안경 음성 제어` 스위치 값을 그대로 따른다
                runOnUiThread { hudView.state = hudView.state.withSettings(settings.voiceEnabled) }
            },
            onVoiceStatus = { status ->
                runOnUiThread {
                    hudView.state = hudView.state.withVoiceStatus(status)
                    when (status.state) {
                        VoiceStatus.STATE_RECOGNIZED -> speakText(status.text.ifBlank { "알겠습니다" })
                        VoiceStatus.STATE_ERROR -> speakText(status.text.ifBlank { "다시 말씀해 주세요" })
                        VoiceStatus.STATE_IDLE -> Unit
                        else -> Unit
                    }
                    if (status.state == VoiceStatus.STATE_RECOGNIZED || status.state == VoiceStatus.STATE_ERROR) {
                        scheduleVoiceClear()
                    } else if (status.state == VoiceStatus.STATE_LISTENING) {
                        voiceClearRunnable?.let { handler.removeCallbacks(it) }
                        voiceClearRunnable = null
                    }
                    if (status.state == VoiceStatus.STATE_RECOGNIZED &&
                        VoiceCommand.fromKey(status.command) == VoiceCommand.CLOSE
                    ) {
                        shutdown()
                    }
                }
            },
            onApkProgress = { sent, total ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 업데이트 중 ${percent(sent, total)}%")
                }
            },
            onApkReady = { file, info ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 v${info.versionCode} 준비 완료 — 설치 화면")
                    speakText("새 안경 앱을 설치합니다")
                    installApk(file)
                }
            },
            onApkFailed = { reason ->
                runOnUiThread {
                    hudView.state = hudView.state.withNotice("안경 앱 받기 실패: $reason")
                    speakText("안경 앱을 받지 못했습니다")
                }
            },
            appVersionCode = BuildConfig.VERSION_CODE,
            appVersionName = BuildConfig.VERSION_NAME
        )

        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(doubleBackReceiver, IntentFilter(ROKID_DOUBLE_BACK_ACTION), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(doubleBackReceiver, IntentFilter(ROKID_DOUBLE_BACK_ACTION))
        }
        requestPermissions()
        btClient.start()
    }

    private fun speak(alert: DealAlert) {
        if (!ttsReady || alert.id == lastSpokenId) return
        lastSpokenId = alert.id
        val direction = if (alert.isLower) "${alert.pctText()}퍼센트 낮음" else "기준가보다 높음"
        val text = "급매 알림. ${alert.aptName}. ${alert.pyeong}평형. " +
            "매물 ${WonFormat.format(alert.askingWon)}. 기준 실거래가 대비 $direction."
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "deal_alert")
    }

    /** v1.2 — 음성 명령 확인·안내를 짧게 읽어 준다 */
    private fun speakText(text: String) {
        if (!ttsReady || text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "voice_reply")
    }

    /** 알아들음/오류 문구는 잠시만 보여 주고 지운다 */
    private fun scheduleVoiceClear() {
        voiceClearRunnable?.let { handler.removeCallbacks(it) }
        val runnable = Runnable {
            hudView.state = hudView.state.clearVoice()
            voiceClearRunnable = null
        }
        voiceClearRunnable = runnable
        handler.postDelayed(runnable, 2_500L)
    }

    private fun percent(sent: Int, total: Int): Int = ApkTransfer.progressPercent(sent, total)

    /** v1.2 — 폰이 보내 준 안경 앱 APK 를 패키지 설치 화면으로 넘긴다 */
    private fun installApk(file: File) {
        try {
            launchingExternal = true
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            Log.i(TAG, "안경 앱 설치 화면을 열었습니다: ${file.name}")
        } catch (e: Exception) {
            launchingExternal = false
            Log.e(TAG, "설치 화면을 열지 못했습니다: ${e.message}")
            hudView.state = hudView.state.withNotice("설치 화면을 열지 못했습니다 — 폰에서 다시 보내 주세요")
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val ko = tts?.setLanguage(Locale.KOREAN)
            ttsReady = ko != TextToSpeech.LANG_MISSING_DATA && ko != TextToSpeech.LANG_NOT_SUPPORTED
            if (!ttsReady) Log.w(TAG, "한국어 TTS 없음")
        } else {
            Log.w(TAG, "TTS 초기화 실패 $status")
        }
    }

    private fun requestPermissions() {
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (needed.isNotEmpty()) ActivityCompat.requestPermissions(this, needed.toTypedArray(), RC_BT)
    }

    /** 안경 터치패드 두 번 탭은 KEYCODE_ENTER 로 들어온다 */
    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_ENTER) {
            shutdown()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        exitRunnable?.let { handler.removeCallbacks(it) }
        exitRunnable = null
        launchingExternal = false
    }

    override fun onStop() {
        super.onStop()
        if (launchingExternal || isFinishing) return
        val runnable = Runnable { shutdown(showMessage = false) }
        exitRunnable = runnable
        handler.postDelayed(runnable, EXIT_ON_STOP_DELAY_MS)
    }

    private fun shutdown(showMessage: Boolean = true) {
        if (shuttingDown) return
        shuttingDown = true
        exitRunnable?.let { handler.removeCallbacks(it) }
        if (showMessage) {
            hudView.state = hudView.state.copy(closingMessage = CLOSING_MESSAGE)
            handler.postDelayed({ finishNow() }, CLOSING_MS)
        } else {
            finishNow()
        }
    }

    private fun finishNow() {
        btClient.stop()
        finishAndRemoveTask()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onDestroy() {
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(doubleBackReceiver) } catch (_: Exception) {}
        btClient.stop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun goFullscreen() {
        try { window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } catch (_: Exception) {}
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.decorView.windowInsetsController?.let { ctrl ->
                    ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        } catch (_: Exception) {}
        try {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        } catch (_: Exception) {}
    }
}
