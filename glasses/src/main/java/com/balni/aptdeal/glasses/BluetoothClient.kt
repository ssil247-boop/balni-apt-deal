package com.balni.aptdeal.glasses

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.Protocol
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.UUID

/**
 * 폰(블루투스 SPP 서버)에 붙는 클라이언트. Balni 내비 / Rokid-Relay 와 같은 방식이다.
 * 폰이 보내는 JSON 한 줄을 읽어 급매 알림·상태로 나눈다.
 */
class BluetoothClient(
    private val context: Context,
    private val onDeal: (com.balni.aptdeal.shared.protocol.DealAlert) -> Unit,
    private val onStatus: (com.balni.aptdeal.shared.protocol.ScanStatus) -> Unit,
    private val onConnection: (Boolean) -> Unit,
    private val onClear: () -> Unit = {}
) {
    companion object {
        private const val TAG = "BalniBtClient"
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val RECONNECT_DELAY_MS = 2_500L
    }

    @Volatile private var running = false
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var writer: BufferedWriter? = null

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
                if (line.length > 8192) continue
                when (DealCodec.typeOf(line)) {
                    Protocol.MessageType.DEAL -> DealCodec.decodeDeal(line)?.let(onDeal)
                    Protocol.MessageType.STATUS -> DealCodec.decodeStatus(line)?.let(onStatus)
                    Protocol.MessageType.CLEAR -> onClear()
                    else -> Log.d(TAG, "무시: ${line.take(80)}")
                }
            }
        } catch (e: Exception) {
            if (running) Log.w(TAG, "읽기 종료: ${e.message}")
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
}
