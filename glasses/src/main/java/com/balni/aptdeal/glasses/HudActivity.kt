package com.balni.aptdeal.glasses

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.protocol.DealAlert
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
            val before = hudView.state.index
            hudView.state = hudView.state.next()
            if (hudView.state.index == before) btClient.sendNext()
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
            }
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
