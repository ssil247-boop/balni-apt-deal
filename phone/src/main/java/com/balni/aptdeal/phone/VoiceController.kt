package com.balni.aptdeal.phone

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.voice.VoiceCommand
import com.balni.aptdeal.shared.voice.VoiceCommandParser

/**
 * v1.2 — 안경·폰에서 온 음성 명령을 듣는 곳 (Rokid-Maps 의 SCO + SpeechRecognizer 방식을 이 앱 규모로 단순화).
 *
 * 1) 안경을 한 번 탭하면 안경이 `voice_start` 를 보낸다 → 이 컨트롤러가 듣기 시작한다.
 * 2) 안경 마이크는 **블루투스 SCO** 로 듣고, SCO 를 쓸 수 없으면 폰 마이크로 듣는다.
 *    (폰에 `RECORD_AUDIO` 권한이 있어야 한다.)
 * 3) 인식 결과를 [VoiceCommandParser] 로 명령으로 바꿔 [onCommand] 로 넘긴다.
 *    듣는 중 / 알아들음 / 실패 상태는 [onStatus] 로 안경 HUD 와 폰 상태줄에 같이 보여 준다.
 */
class VoiceController(
    private val context: Context,
    private val onStatus: (VoiceStatus) -> Unit,
    private val onCommand: (VoiceCommand, String) -> Unit
) {

    companion object {
        private const val TAG = "AptDealVoice"
        private const val LISTEN_TIMEOUT_MS = 8_000L
        private const val MAX_RETRIES = 1
    }

    private val main = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var retries = 0

    val isListening: Boolean get() = listening

    fun isAvailable(): Boolean = try {
        SpeechRecognizer.isRecognitionAvailable(context)
    } catch (_: Exception) {
        false
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** 듣기 시작 — 이미 듣고 있으면 무시 */
    fun start() {
        main.post { beginListening() }
    }

    /** 듣기 취소 (안경 HUD 를 대기 상태로) */
    fun cancel() {
        main.post {
            main.removeCallbacks(timeoutRunnable)
            if (!listening) {
                onStatus(VoiceStatus.idle())
                return@post
            }
            listening = false
            try { recognizer?.cancel() } catch (_: Exception) {}
            stopSco()
            onStatus(VoiceStatus.idle())
        }
    }

    /** 서비스 종료 시 */
    fun release() {
        main.post {
            main.removeCallbacks(timeoutRunnable)
            listening = false
            try { recognizer?.destroy() } catch (_: Exception) {}
            recognizer = null
            stopSco()
        }
    }

    private fun beginListening() {
        if (listening) return
        if (!hasPermission()) {
            onStatus(VoiceStatus.error("마이크 권한이 필요합니다 — 폰 앱에서 허용해 주세요"))
            return
        }
        if (!isAvailable()) {
            onStatus(VoiceStatus.error("이 휴대폰에서 음성 인식을 쓸 수 없습니다"))
            return
        }
        val sr = ensureRecognizer()
        if (sr == null) {
            onStatus(VoiceStatus.error("음성 인식을 시작하지 못했습니다"))
            return
        }
        listening = true
        startSco()
        onStatus(VoiceStatus.listening())
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        }
        try {
            sr.startListening(intent)
        } catch (e: Exception) {
            Log.w(TAG, "음성 인식 시작 실패: ${e.message}")
            listening = false
            stopSco()
            onStatus(VoiceStatus.error("음성 인식을 시작하지 못했습니다"))
            return
        }
        main.postDelayed(timeoutRunnable, LISTEN_TIMEOUT_MS)
    }

    private val timeoutRunnable = Runnable {
        if (!listening) return@Runnable
        stopListening()
        onStatus(VoiceStatus.error("잘 듣지 못했습니다 — 다시 탭해 주세요"))
    }

    private fun stopListening() {
        main.removeCallbacks(timeoutRunnable)
        if (!listening) return
        listening = false
        try { recognizer?.cancel() } catch (_: Exception) {}
        stopSco()
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        return try {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext).also {
                it.setRecognitionListener(listener)
                recognizer = it
            }
        } catch (e: Exception) {
            Log.w(TAG, "SpeechRecognizer 생성 실패: ${e.message}")
            null
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            main.post {
                stopListening()
                Log.w(TAG, "인식 오류 code=$error")
                when {
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        onStatus(VoiceStatus.error("마이크 권한이 필요합니다 — 폰 앱에서 허용해 주세요"))
                    retries < MAX_RETRIES -> {
                        retries++
                        onStatus(VoiceStatus.listening("다시 말씀해 주세요"))
                        main.postDelayed({ beginListening() }, 500)
                    }
                    error == SpeechRecognizer.ERROR_NO_MATCH ->
                        onStatus(VoiceStatus.error("못 알아들었습니다 — 다시 탭해 주세요"))
                    else -> onStatus(VoiceStatus.error("잘 듣지 못했습니다 — 다시 탭해 주세요"))
                }
            }
        }

        override fun onResults(results: Bundle?) {
            main.post {
                stopListening()
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val best = heard.firstOrNull().orEmpty()
                if (best.isBlank()) {
                    onStatus(VoiceStatus.error("못 알아들었습니다 — 다시 탭해 주세요"))
                    return@post
                }
                Log.i(TAG, "인식: $best")
                val command = VoiceCommandParser.parseAny(heard)
                retries = 0
                if (command == VoiceCommand.UNKNOWN) {
                    onStatus(VoiceStatus.error("\"$best\" — 다시 말씀해 주세요"))
                    return@post
                }
                onStatus(VoiceStatus.recognized(command.key, command.confirmation()))
                onCommand(command, best)
            }
        }
    }

    // ── 블루투스 SCO (안경 마이크) / 폰 마이크 대체 ────────────────────

    @Suppress("DEPRECATION")   // startBluetoothSco/setBluetoothScoOn 은 구식이지만 SCO 라우팅에 필요하다
    private fun startSco() {
        val am = audioManager ?: return
        try {
            if (am.isBluetoothScoAvailableOffCall) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
            } else {
                am.mode = AudioManager.MODE_NORMAL   // 폰 마이크로 듣는다
            }
        } catch (e: Exception) {
            Log.w(TAG, "SCO 시작 실패: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun stopSco() {
        val am = audioManager ?: return
        try {
            if (am.isBluetoothScoOn) {
                am.isBluetoothScoOn = false
                am.stopBluetoothSco()
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (e: Exception) {
            Log.w(TAG, "SCO 종료 실패: ${e.message}")
        }
    }
}
