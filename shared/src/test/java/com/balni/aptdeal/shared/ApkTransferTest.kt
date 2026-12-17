package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.protocol.ApkStartInfo
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.Protocol
import com.balni.aptdeal.shared.update.ApkTransfer
import com.balni.aptdeal.shared.update.ReleaseManifest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * v1.2 — 안경 앱 펌업: APK 조각내기와 `apk_start`/`apk_chunk`/`apk_end` JSON 왕복 검사.
 * 폰이 보낸 조각을 안경이 그대로 이어 붙였을 때 원본 바이트·SHA-256 이 같아야 한다.
 */
class ApkTransferTest {

    private fun sampleApk(size: Int): ByteArray {
        val bytes = ByteArray(size)
        Random(42).nextBytes(bytes)
        return bytes
    }

    @Test
    fun `조각 수 계산`() {
        assertEquals(0, ApkTransfer.totalChunks(0L))
        assertEquals(1, ApkTransfer.totalChunks(1L))
        assertEquals(1, ApkTransfer.totalChunks(ApkTransfer.CHUNK_BYTES.toLong()))
        assertEquals(2, ApkTransfer.totalChunks(ApkTransfer.CHUNK_BYTES + 1L))
        assertEquals(2437, ApkTransfer.totalChunks(7_484_780L))
    }

    @Test
    fun `조각을 순서대로 이어 붙이면 원본과 같고 해시도 같다`() {
        val original = sampleApk(7_000)
        val total = ApkTransfer.totalChunks(original)
        assertEquals(3, total)
        val pieces = (0 until total).map { index ->
            val line = DealCodec.encodeApkChunk(index, ApkTransfer.encodeChunk(original, index))
            val decoded = DealCodec.decodeApkChunk(line)
            assertNotNull(decoded)
            assertEquals(index, decoded!!.index)
            ApkTransfer.decodeChunk(decoded.data)!!
        }
        val assembled = ApkTransfer.assemble(pieces, original.size.toLong())
        assertArrayEquals(original, assembled)
        assertEquals(ApkTransfer.sha256Hex(original), ApkTransfer.sha256Hex(assembled))
    }

    @Test
    fun `apk_start 와 apk_end 를 JSON 으로 왕복한다`() {
        val sha = ApkTransfer.sha256Hex(sampleApk(128))
        val info = ApkStartInfo(
            totalSize = 7_484_780L,
            totalChunks = 2437,
            sha256 = sha,
            versionCode = 3,
            versionName = "1.2",
            target = ApkStartInfo.TARGET_GLASSES
        )
        val line = DealCodec.encodeApkStart(info)
        assertEquals(Protocol.MessageType.APK_START, DealCodec.typeOf(line))
        val decoded = DealCodec.decodeApkStart(line)!!
        assertEquals(info.totalSize, decoded.totalSize)
        assertEquals(info.totalChunks, decoded.totalChunks)
        assertEquals(sha, decoded.sha256)
        assertEquals(3, decoded.versionCode)
        assertEquals("1.2", decoded.versionName)
        assertEquals(ApkStartInfo.TARGET_GLASSES, decoded.target)

        val end = DealCodec.encodeApkEnd()
        assertEquals(Protocol.MessageType.APK_END, DealCodec.typeOf(end))
        assertEquals("apk_end", DealCodec.typeOf(end))
    }

    @Test
    fun `조각 JSON 은 한 줄이고 8KB 를 넘지 않는다`() {
        val original = sampleApk(ApkTransfer.CHUNK_BYTES)
        val line = DealCodec.encodeApkChunk(0, ApkTransfer.encodeChunk(original, 0))
        assertTrue("조각 한 줄은 개행이 없어야 한다", !line.contains("\n"))
        assertTrue("조각 한 줄이 너무 길다: ${line.length}", line.length < 8_192)
        assertTrue(line.contains("\"apkIdx\":0"))
    }

    @Test
    fun `진행률 퍼센트`() {
        assertEquals(0, ApkTransfer.progressPercent(0, 2437))
        assertEquals(45, ApkTransfer.progressPercent(1097, 2437))
        assertEquals(100, ApkTransfer.progressPercent(2437, 2437))
        assertEquals(0, ApkTransfer.progressPercent(5, 0))
        // 범위를 벗어난 값도 0~100 으로 자른다
        assertEquals(100, ApkTransfer.progressPercent(3000, 2437))
    }

    @Test
    fun `안경이 받은 파일 해시가 릴리스 해시와 같으면 검증 통과`() {
        val original = sampleApk(4096)
        val sha = ApkTransfer.sha256Hex(original)
        assertTrue(ReleaseManifest.sha256Matches(sha, ApkTransfer.sha256Hex(original.copyOf())))
        // 1바이트만 달라도 통과하지 않는다
        val broken = original.copyOf()
        broken[10] = (broken[10].toInt() xor 0xFF).toByte()
        assertTrue(!ReleaseManifest.sha256Matches(sha, ApkTransfer.sha256Hex(broken)))
    }

    @Test
    fun `깨진 Base64 조각은 null 이다`() {
        assertEquals(null, ApkTransfer.decodeChunk("이건 base64 가 아님!!"))
    }
}
