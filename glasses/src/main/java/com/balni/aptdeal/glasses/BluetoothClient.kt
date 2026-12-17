package com.balni.aptdeal.glasses

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import com.balni.aptdeal.shared.protocol.ApkChunkInfo
import com.balni.aptdeal.shared.protocol.ApkResult
import com.balni.aptdeal.shared.protocol.ApkStartInfo
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.GlassesVersion
import com.balni.aptdeal.shared.protocol.Protocol
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.update.ApkTransfer
import com.balni.aptdeal.shared.update.ReleaseManifest
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

/**
 * 폰(블루투스 SPP 서버)에 붙는 클라이언트. Balni 내비 / Rokid-Relay 와 같은 방식이다.
 * 폰이 보내는 JSON 한 줄을 읽어 급매 알림·상태·설정·음성 안내·안경 앱 펌업(APK)으로 나눈다.
 *
 * v1.2:
 *  · 접속하면 `hello` 와 함께 `version_info`(안경 앱 versionCode)를 보내 폰이 펌업 여부를 판단하게 한다.
 *  · 한 번 탭(`voice_start`)하면 폰이 블루투스 SCO 마이크로 듣고 `voice_status` 로 결과를 돌려준다.
 *  · `apk_start`/`apk_chunk`/`apk_end` 로 안경 앱 APK 를 받아 SHA-256 을 확인하고,
 *      결과를 `apk_result` 로 돌려준 뒤 설치 화면을 열도록 [onApkReady] 를 부른다.
 */
class BluetoothClient(
    private val context: Context,
    private val onDeal: (com.balni.aptdeal.shared.protocol.DealAlert) -> Unit,
    private val onStatus: (com.balni.aptdeal.shared.protocol.ScanStatus) -> Unit,
    private val onConnection: (Boolean) -> Unit,
    private val onClear: () -> Unit = {},
    private val onSettings: (SettingsMessage) -> Unit = {},
    private val onVoiceStatus: (VoiceStatus) -> Unit = {},
    private val onApkProgress: (sentChunks: Int, totalChunks: Int) -> Unit = { _, _ -> },
    private val onApkReady: (File, ApkStartInfo) -> Unit = { _, _ -> },
    private val onApkFailed: (String) -> Unit = {},
    private val appVersionCode: Int = 0,
    private val appVersionName: String = ""
) {
    companion object {
        private const val TAG = "BalniBtClient"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val RECONNECT_DELAY_MS = 2_500L
        private const val UPDATE_FILE_NAME = "balni-apt-deal-glasses-update.apk"
    }

    @Volatile private var running = false
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var writer: BufferedWriter? = null

    // 안경 앱 펌업 수신 상태
    private var apkOut: BufferedOutputStream? = null
    private var apkFile: File? = null
    private var apkInfo: ApkStartInfo? = null
    private var apkChunks = 0

    fun start() {
        if (running) return
        running = true
        Thread { connectLoop() }.start()
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: Exception) {}
        socket = null
        writer = null
        closeApkReceiver()
        onConnection(false)
    }

    @SuppressLint("MissingPermission")
    private fun connectLoop() {
        val adapter: BluetoothAdapter? =
            (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null) {
            Log.w(TAG, "블루투스 없음")
            return
        }
        while (running) {
            if (!adapter.isEnabled) {
                Thread.sleep(RECONNECT_DELAY_MS)
                continue
            }
            try { adapter.cancelDiscovery() } catch (_: Exception) {}
            val bonded = try { adapter.bondedDevices?.toList() ?: emptyList() } catch (_: Exception) { emptyList() }
            // 폰(주요 기기 클래스 0x200)을 먼저, 없으면 페어링된 전체
            val phones = bonded.filter { it.bluetoothClass?.majorDeviceClass == 0x200 }
            val candidates = if (phones.isNotEmpty()) phones else bonded
            var connected = false
            for (device in candidates) {
                if (!running) break
                val s = tryConnect(device)
                if (s != null) {
                    socket = s
                    writer = BufferedWriter(OutputStreamWriter(s.outputStream, Charsets.UTF_8))
                    connected = true
                    onConnection(true)
                    sendHello()
                    sendVersionInfo()
                    Log.i(TAG, "폰 연결됨: ${safeName(device)}")
                    readLoop(s)
                    try { s.close() } catch (_: Exception) {}
                    socket = null
                    writer = null
                    onConnection(false)
                }
            }
            if (!connected && running) Thread.sleep(RECONNECT_DELAY_MS)
        }
    }

    @SuppressLint("MissingPermission")
    private fun safeName(device: BluetoothDevice): String = try { device.name ?: device.address } catch (_: Exception) { "?" }

    @SuppressLint("MissingPermission")
    private fun tryConnect(device: BluetoothDevice): BluetoothSocket? {
        val attempts = listOf<() -> BluetoothSocket>(
            { device.createInsecureRfcommSocketToServiceRecord(SPP_UUID) },
            { device.createRfcommSocketToServiceRecord(SPP_UUID) },
            {
                val m = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                m.invoke(device, 1) as BluetoothSocket
            }
        )
        for (attempt in attempts) {
            try {
                val s = attempt()
                s.connect()
                return s
            } catch (e: Exception) {
                Log.w(TAG, "연결 시도 실패: ${e.message}")
            }
        }
        return null
    }

    private fun readLoop(socket: BluetoothSocket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.inputStream, Charsets.UTF_8))
            while (running) {
                val line = reader.readLine() ?: break
                if (line.length > 16384) continue
                when (DealCodec.typeOf(line)) {
                    Protocol.MessageType.DEAL -> DealCodec.decodeDeal(line)?.let(onDeal)
                    Protocol.MessageType.STATUS -> DealCodec.decodeStatus(line)?.let(onStatus)
                    Protocol.MessageType.CLEAR -> onClear()
                    Protocol.MessageType.SETTINGS -> DealCodec.decodeSettings(line)?.let(onSettings)
                    Protocol.MessageType.VOICE_STATUS -> DealCodec.decodeVoiceStatus(line)?.let(onVoiceStatus)
                    Protocol.MessageType.APK_START -> startApkReceive(DealCodec.decodeApkStart(line))
                    Protocol.MessageType.APK_CHUNK -> writeApkChunk(DealCodec.decodeApkChunk(line))
                    Protocol.MessageType.APK_END -> finishApkReceive()
                    else -> Log.d(TAG, "무시: ${line.take(80)}")
                }
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "읽기 종료: ${e.message}")
        } finally {
            closeApkReceiver()
        }
    }

    private fun send(line: String): Boolean {
        val w = writer ?: return false
        return try {
            synchronized(w) {
                w.write(line)
                w.newLine()
                w.flush()
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "전송 실패: ${e.message}")
            false
        }
    }

    fun sendHello(): Boolean = send(DealCodec.encodeHello())

    fun sendNext(): Boolean = send(DealCodec.encodeNext())

    /** v1.2 — 접속 직후 내 앱 버전을 알린다 (폰이 안경 펌업 여부를 판단) */
    fun sendVersionInfo(): Boolean =
        send(DealCodec.encodeVersionInfo(GlassesVersion(appVersionCode, appVersionName)))

    /** v1.2 — 한 번 탭: 폰에게 「이제 들어 주세요」 */
    fun sendVoiceStart(): Boolean = send(DealCodec.encodeVoiceStart())

    // ── v1.2: 안경 앱 펌업 수신 ────────────────────────────────────

    private fun startApkReceive(info: ApkStartInfo?) {
        if (info == null) {
            Log.w(TAG, "apk_start 해석 실패")
            return
        }
        closeApkReceiver()
        apkInfo = info
        apkChunks = 0
        val file = File(context.cacheDir, UPDATE_FILE_NAME)
        apkFile = file
        apkOut = try {
            BufferedOutputStream(FileOutputStream(file))
        } catch (e: Exception) {
            Log.w(TAG, "APK 파일을 열지 못했습니다: ${e.message}")
            apkFile = null
            null
        }
        Log.i(TAG, "안경 앱 수신 시작 — ${info.totalSize}B / ${info.totalChunks}조각 (v${info.versionCode})")
        onApkProgress(0, info.totalChunks)
    }

    private fun writeApkChunk(chunk: ApkChunkInfo?) {
        if (chunk == null) return
        val out = apkOut ?: return
        val bytes = ApkTransfer.decodeChunk(chunk.data) ?: return
        try {
            out.write(bytes)
        } catch (e: Exception) {
            Log.w(TAG, "APK 조각 쓰기 실패: ${e.message}")
            return
        }
        apkChunks++
        val total = apkInfo?.totalChunks ?: 0
        if (apkChunks % 20 == 0 || apkChunks == total) onApkProgress(apkChunks, total)
    }

    private fun finishApkReceive() {
        val info = apkInfo
        val file = apkFile
        try { apkOut?.flush() } catch (_: Exception) {}
        try { apkOut?.close() } catch (_: Exception) {}
        apkOut = null
        apkFile = null
        apkInfo = null
        val received = apkChunks
        apkChunks = 0
        if (info == null || file == null) {
            sendApkResult(false, "APK 수신 정보가 없습니다")
            onApkFailed("APK 수신 정보가 없습니다")
            return
        }
        if (!file.exists() || file.length() <= 0L) {
            sendApkResult(false, "받은 파일이 비어 있습니다")
            onApkFailed("받은 파일이 비어 있습니다")
            return
        }
        if (info.totalSize > 0 && file.length() != info.totalSize) {
            sendApkResult(false, "크기가 다릅니다 (${file.length()}/${info.totalSize})")
            onApkFailed("크기가 다릅니다")
            return
        }
        val actual = try {
            FileInputStream(file).use { ApkTransfer.sha256Hex(it) }
        } catch (e: Exception) {
            Log.w(TAG, "해시 계산 실패: ${e.message}")
            ""
        }
        if (info.sha256.isNotBlank() && !ReleaseManifest.sha256Matches(info.sha256, actual)) {
            sendApkResult(false, "SHA-256 불일치")
            onApkFailed("SHA-256 불일치 — 다시 받아 주세요")
            file.delete()
            return
        }
        Log.i(TAG, "안경 앱 수신·검증 완료 (${file.length()}B, $received 조각)")
        sendApkResult(true, "안경 앱 준비 완료 (${file.length()}B)")
        onApkReady(file, info)
    }

    private fun sendApkResult(ok: Boolean, message: String) {
        send(DealCodec.encodeApkResult(ApkResult(ok, message)))
    }

    private fun closeApkReceiver() {
        try { apkOut?.close() } catch (_: Exception) {}
        apkOut = null
        apkFile = null
        apkInfo = null
        apkChunks = 0
    }
}
