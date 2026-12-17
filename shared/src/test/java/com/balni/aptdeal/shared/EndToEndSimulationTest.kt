package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.protocol.ApkResult
import com.balni.aptdeal.shared.protocol.ApkStartInfo
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.SettingsMessage
import com.balni.aptdeal.shared.protocol.VoiceStatus
import com.balni.aptdeal.shared.update.ApkTransfer
import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.ReleaseManifest
import com.balni.aptdeal.shared.update.UpdatePolicy
import com.balni.aptdeal.shared.voice.VoiceCommand
import com.balni.aptdeal.shared.voice.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * v1.2 — **끝에서 끝까지 시뮬레이션**.
 *
 * 실제 폰·안경 앱이 쓰는 코드(ReleaseManifest · UpdatePolicy · ApkTransfer · DealCodec · VoiceCommandParser)를
 * 그대로 이어 붙여, 네트워크·블루투스 없이 다음 흐름을 한 번에 돌려 본다.
 *
 *  1. 앱 실행 → GitHub 릴리스 `apk-latest` 응답 해석 → 새 버전 판단(폰·안경)
 *  2. 안경 연결 → 버전 보고(또는 미보고) → 자동 펌업 필요 판단 → 같은 버전 반복 방지
 *  3. 안경 앱 APK 조각 전송 → 받는 쪽 재조립 → SHA-256 검증 → 결과 회신
 *  4. 깨진 조각·중간에 끊긴 전송은 설치하지 않음
 *  5. 안경 한 번 탭 → 폰 듣기 → 알아들음 → 안경 화면 상태로 회신 (음성 왕복)
 *  6. 폰의 `안경 음성 제어` 스위치 → SPP 설정 메시지 → 안경 적용
 *
 * 실제 기기와 다른 점(이 테스트로 확인할 수 없는 것): HTTP 응답 자체, 블루투스 소켓,
 * 안드로이드 `SpeechRecognizer`, 패키지 설치 화면. 그 부분은 실기기 확인 항목으로 남긴다.
 */
class EndToEndSimulationTest {

    private fun sampleBytes(size: Int, seed: Long): ByteArray {
        val bytes = ByteArray(size)
        Random(seed).nextBytes(bytes)
        return bytes
    }

    /** 실제 `apk-latest` 응답과 같은 구조의 JSON */
    private fun releaseJson(
        versionCode: Int,
        versionName: String,
        phoneBytes: Int,
        glassesBytes: Int,
        phoneSha: String,
        glassesSha: String
    ): String = """
        {
          "tag_name": "apk-latest",
          "name": "Balni 부동산 급매 v$versionName (테스트 빌드)",
          "published_at": "2026-12-17T06:00:00Z",
          "body": "> [!WARNING]\n> 개인 개발·테스트용 저장소입니다\n\n# Balni 부동산 급매 v$versionName\n\nVERSION_CODE=$versionCode\nVERSION_NAME=$versionName\n\n## 내려받기\n",
          "assets": [
            {"name":"balni-apt-deal-phone-debug.apk","size":$phoneBytes,"updated_at":"2026-12-17T06:01:00Z",
             "browser_download_url":"https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/balni-apt-deal-phone-debug.apk"},
            {"name":"balni-apt-deal-glasses-debug.apk","size":$glassesBytes,"updated_at":"2026-12-17T06:01:00Z",
             "browser_download_url":"https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/balni-apt-deal-glasses-debug.apk"},
            {"name":"sha256.txt","size":200,"updated_at":"2026-12-17T06:01:00Z",
             "browser_download_url":"https://github.com/ssil247-boop/balni-apt-deal/releases/download/apk-latest/sha256.txt"}
          ]
        }
    """.trimIndent()

    private fun shaFile(phoneSha: String, glassesSha: String): String =
        "$phoneSha  balni-apt-deal-phone-debug.apk\n$glassesSha  balni-apt-deal-glasses-debug.apk\n"

    /** 폰이 APK 를 조각내어 한 줄씩 내보내는 부분 (DealStreamingService 와 같은 순서) */
    private fun phoneTransferLines(apk: ByteArray, versionCode: Int, versionName: String, sha: String): List<String> {
        val total = ApkTransfer.totalChunks(apk)
        val lines = ArrayList<String>(total + 2)
        lines.add(
            DealCodec.encodeApkStart(
                ApkStartInfo(apk.size.toLong(), total, sha, versionCode, versionName, ApkStartInfo.TARGET_GLASSES)
            )
        )
        for (index in 0 until total) {
            lines.add(DealCodec.encodeApkChunk(index, ApkTransfer.encodeChunk(apk, index)))
        }
        lines.add(DealCodec.encodeApkEnd())
        return lines
    }

    /** 안경이 한 줄씩 받아 파일을 만들고 검증하는 부분 (BluetoothClient 와 같은 규칙) */
    private data class ReceiveOutcome(
        val installed: Boolean,
        val reason: String,
        val bytes: ByteArray,
        val chunks: Int,
        val result: ApkResult?
    )

    private fun glassesReceive(lines: List<String>, corruptChunkIndex: Int = -1, dropLastChunk: Boolean = false): ReceiveOutcome {
        var info: ApkStartInfo? = null
        val pieces = ArrayList<ByteArray>()
        var result: ApkResult? = null
        var reason = ""
        for (line in lines) {
            when (DealCodec.typeOf(line)) {
                "apk_start" -> info = DealCodec.decodeApkStart(line)
                "apk_chunk" -> {
                    val chunk = DealCodec.decodeApkChunk(line) ?: continue
                    if (dropLastChunk && info != null && chunk.index == info!!.totalChunks - 1) continue
                    var bytes = ApkTransfer.decodeChunk(chunk.data) ?: continue
                    if (chunk.index == corruptChunkIndex && bytes.isNotEmpty()) {
                        bytes = bytes.copyOf()
                        bytes[0] = (bytes[0].toInt() xor 0xFF).toByte()
                    }
                    pieces.add(bytes)
                }
                "apk_end" -> {
                    val start = info ?: break
                    val assembled = ApkTransfer.assemble(pieces, start.totalSize)
                    val sizeOk = assembled.size.toLong() == start.totalSize &&
                        pieces.sumOf { it.size }.toLong() == start.totalSize
                    val hashOk = ReleaseManifest.sha256Matches(start.sha256, ApkTransfer.sha256Hex(assembled))
                    when {
                        !sizeOk -> {
                            reason = "크기가 다릅니다"
                            result = ApkResult(false, reason)
                        }
                        !hashOk -> {
                            reason = "SHA-256 불일치"
                            result = ApkResult(false, reason)
                        }
                        else -> result = ApkResult(true, "안경 앱 준비 완료 (${assembled.size}B)")
                    }
                    // 안경 → 폰 회신 한 줄
                    val line = DealCodec.encodeApkResult(result!!)
                    result = DealCodec.decodeApkResult(line)
                    return ReceiveOutcome(result!!.ok, reason, assembled, pieces.size, result)
                }
            }
        }
        return ReceiveOutcome(false, reason.ifBlank { "apk_end 없음" }, ByteArray(0), pieces.size, result)
    }

    // ── 1. 새 버전 확인 ──────────────────────────────────────────────

    @Test
    fun `시뮬레이션 1 — v1_1 폰이 apk-latest 를 확인해 폰과 안경 모두 새 버전임을 판단한다`() {
        val phoneApk = sampleBytes(200_000, 1L)
        val glassesApk = sampleBytes(160_000, 2L)
        val phoneSha = ApkTransfer.sha256Hex(phoneApk)
        val glassesSha = ApkTransfer.sha256Hex(glassesApk)
        val release = ReleaseManifest.parseReleaseJson(
            releaseJson(3, "1.2", phoneApk.size, glassesApk.size, phoneSha, glassesSha)
        )
        assertNotNull(release)
        release!!

        // 릴리스 노트의 기계용 표식
        assertEquals(3, release.versionCode)
        assertEquals("1.2", release.versionName)
        assertEquals("v1.2", release.displayVersion())
        // 자산 크기·갱신 시각
        assertEquals(phoneApk.size.toLong(), release.phoneApk?.size)
        assertEquals(glassesApk.size.toLong(), release.glassesApk?.size)
        assertNotNull(release.sha256Asset)

        // sha256.txt 대조
        val hashes = ReleaseManifest.parseSha256(shaFile(phoneSha, glassesSha))
        assertEquals(phoneSha, hashes[ReleaseInfo.PHONE_ASSET])
        assertEquals(glassesSha, hashes[ReleaseInfo.GLASSES_ASSET])

        // 폰이 v1.1(versionCode 2)일 때 화면 문구
        assertEquals("새 버전 있음 (v1.2) → 지금 업데이트", UpdatePolicy.phoneStatusText(2, "1.1", release))
        assertEquals("새 버전 v1.2 있음 · 지금 업데이트", UpdatePolicy.bannerText(2, release))
        assertTrue(UpdatePolicy.isNewer(release.versionCode, 2))

        // 폰이 이미 v1.2(versionCode 3)면 최신
        assertEquals("최신 버전 사용 중 (v1.2)", UpdatePolicy.phoneStatusText(3, "1.2", release))
        assertEquals("", UpdatePolicy.bannerText(3, release))
    }

    @Test
    fun `시뮬레이션 2 — 릴리스에 VERSION_CODE 가 없거나 응답이 깨지면 업데이트로 오해하지 않는다`() {
        val broken = releaseJson(3, "1.2", 1000, 1000, "a".repeat(64), "b".repeat(64))
            .replace("VERSION_CODE=3", "버전 표식 없음")
        val release = ReleaseManifest.parseReleaseJson(broken)
        assertNotNull(release)
        assertEquals(0, release!!.versionCode)
        // versionCode 를 모르면 새 버전으로 보지 않는다 (엉뚱한 설치 방지)
        assertFalse(UpdatePolicy.isNewer(release.versionCode, 2))
        assertEquals("업데이트 정보를 확인하지 못했습니다", UpdatePolicy.phoneStatusText(2, "1.1", release))
        assertNull(ReleaseManifest.parseReleaseJson("<html>오류</html>"))
        assertNull(ReleaseManifest.parseReleaseJson("{\"message\":\"Not Found\"}"))
    }

    // ── 3. 안경 자동 펌업 판단 ──────────────────────────────────────

    @Test
    fun `시뮬레이션 3 — 연결할 때마다가 아니라 버전이 다를 때 한 번만 펌업한다`() {
        val remote = 3
        // 1) 안경 v1.1 앱(버전 보고 없음)이 처음 연결 → 한 번 밀어 본다
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                UpdatePolicy.UNKNOWN_VERSION_CODE, remote, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 0
            )
        )
        // 2) 전송 성공 후 prefs 에 3 을 기록 → 다시 연결해도 밀지 않는다
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                UpdatePolicy.UNKNOWN_VERSION_CODE, remote, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 3
            )
        )
        // 3) 새 안경 앱이 붙어 자기 버전을 알려 오면 → 최신이라 밀지 않는다
        assertFalse(
            UpdatePolicy.shouldPushGlasses(3, remote, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 0)
        )
        // 4) 다음 릴리스(4)가 나오면 v1.2 안경에도 다시 민다
        assertTrue(
            UpdatePolicy.shouldPushGlasses(3, 4, autoPushEnabled = true,
                glassesConnected = true, alreadyPushedVersionCode = 3)
        )
        // 5) 자동 펌업을 끄거나 안경이 없으면 밀지 않는다 (수동 버튼은 별개)
        assertFalse(
            UpdatePolicy.shouldPushGlasses(2, remote, autoPushEnabled = false,
                glassesConnected = true, alreadyPushedVersionCode = 0)
        )
        assertFalse(
            UpdatePolicy.shouldPushGlasses(2, remote, autoPushEnabled = true,
                glassesConnected = false, alreadyPushedVersionCode = 0)
        )
    }

    // ── 4. APK 조각 전송 + SHA-256 검증 ─────────────────────────────

    @Test
    fun `시뮬레이션 4 — 안경 앱 APK 를 조각내어 보내고 안경이 SHA-256 으로 검증한다`() {
        val apk = sampleBytes(200_000, 7L)
        val sha = ApkTransfer.sha256Hex(apk)
        val lines = phoneTransferLines(apk, 3, "1.2", sha)
        assertTrue(lines.first().contains("\"apk_start\""))
        assertEquals("apk_end", DealCodec.typeOf(lines.last()))
        assertEquals(ApkTransfer.totalChunks(apk) + 2, lines.size)

        val outcome = glassesReceive(lines)
        assertTrue("검증 실패: ${outcome.reason}", outcome.installed)
        assertEquals(apk.size, outcome.bytes.size)
        assertEquals(ApkTransfer.totalChunks(apk), outcome.chunks)
        assertTrue(apk.contentEquals(outcome.bytes))       // 바이트까지 원본과 같다
        assertTrue(outcome.result!!.ok)
        // 폰이 받는 회신
        assertEquals("안경 앱 준비 완료 (200000B)", outcome.result!!.message)
    }

    @Test
    fun `시뮬레이션 5 — 조각 하나가 깨지면 SHA-256 에서 막고 설치하지 않는다`() {
        val apk = sampleBytes(120_000, 11L)
        val sha = ApkTransfer.sha256Hex(apk)
        val lines = phoneTransferLines(apk, 3, "1.2", sha)
        val outcome = glassesReceive(lines, corruptChunkIndex = 12)
        assertFalse(outcome.installed)
        assertEquals("SHA-256 불일치", outcome.reason)
        assertFalse(outcome.result!!.ok)
        assertFalse(outcome.bytes.contentEquals(apk))
    }

    @Test
    fun `시뮬레이션 6 — 전송이 중간에 끊기면 크기가 맞지 않아 설치하지 않는다`() {
        val apk = sampleBytes(120_000, 13L)
        val lines = phoneTransferLines(apk, 3, "1.2", ApkTransfer.sha256Hex(apk))
        val outcome = glassesReceive(lines, dropLastChunk = true)
        assertFalse(outcome.installed)
        assertTrue("실패 이유가 남아야 한다: ${outcome.reason}", outcome.reason.isNotBlank())
        assertFalse(outcome.result!!.ok)
    }

    @Test
    fun `시뮬레이션 7 — 다른 릴리스의 해시를 들고 오면 바이트가 같아도 통과하지 않는다`() {
        val apk = sampleBytes(60_000, 17L)
        val otherSha = ApkTransfer.sha256Hex(sampleBytes(60_000, 99L))
        val outcome = glassesReceive(phoneTransferLines(apk, 3, "1.2", otherSha))
        assertFalse(outcome.installed)
        assertEquals("SHA-256 불일치", outcome.reason)
    }

    // ── 5. 음성 명령 왕복 ──────────────────────────────────────────

    @Test
    fun `시뮬레이션 8 — 안경 탭에서 폰 듣기, 알아들음, 안경 회신까지 이어진다`() {
        val cases = mapOf(
            "다음" to VoiceCommand.NEXT,
            "다음 매물" to VoiceCommand.NEXT,
            "상세히 보여줘" to VoiceCommand.DETAIL,
            "자세히" to VoiceCommand.DETAIL,
            "요약" to VoiceCommand.SUMMARY,
            "스캔해줘" to VoiceCommand.SCAN,
            "새로고침" to VoiceCommand.SCAN,
            "매물 찾기 종료" to VoiceCommand.STOP_SCAN,
            "연결 중지" to VoiceCommand.STOP_CONNECT,
            "종료" to VoiceCommand.CLOSE,
            "업데이트" to VoiceCommand.UPDATE,
            "펌업해줘" to VoiceCommand.UPDATE
        )
        for ((heard, expected) in cases) {
            // 1) 안경 한 번 탭
            assertEquals("voice_start", DealCodec.typeOf(DealCodec.encodeVoiceStart()))
            // 2) 폰이 듣는 중 상태를 안경에
            val listening = DealCodec.decodeVoiceStatus(DealCodec.encodeVoiceStatus(VoiceStatus.listening()))!!
            assertEquals(VoiceStatus.STATE_LISTENING, listening.state)
            // 3) 인식 결과 → 명령
            val command = VoiceCommandParser.parseAny(listOf(heard))
            assertEquals("\"$heard\"", expected, command)
            // 4) 알아들음 상태 회신
            val recognized = DealCodec.decodeVoiceStatus(
                DealCodec.encodeVoiceStatus(VoiceStatus.recognized(command.key, command.confirmation()))
            )!!
            assertEquals(VoiceStatus.STATE_RECOGNIZED, recognized.state)
            assertEquals(expected.key, recognized.command)
            assertEquals(expected, VoiceCommand.fromKey(recognized.command))
            assertTrue(recognized.text.isNotBlank())
        }
    }

    @Test
    fun `시뮬레이션 9 — 못 알아들으면 오류 문구를 돌려주고 아무 동작도 하지 않는다`() {
        val heard = "오늘 날씨 어때"
        val command = VoiceCommandParser.parseAny(listOf(heard))
        assertEquals(VoiceCommand.UNKNOWN, command)
        val error = DealCodec.decodeVoiceStatus(
            DealCodec.encodeVoiceStatus(VoiceStatus.error("\"$heard\" — 다시 말씀해 주세요"))
        )!!
        assertEquals(VoiceStatus.STATE_ERROR, error.state)
        assertTrue(error.text.contains("다시 말씀"))
        // UNKNOWN 은 안경 화면 동작이 아니다
        assertFalse(command.isHudAction)
    }

    // ── 6. 음성 제어 스위치 동기화 ────────────────────────────────

    @Test
    fun `시뮬레이션 10 — 폰의 음성 제어 스위치가 안경 설정 메시지로 전달된다`() {
        for (enabled in listOf(true, false)) {
            val line = DealCodec.encodeSettings(SettingsMessage(voiceEnabled = enabled))
            assertEquals("settings", DealCodec.typeOf(line))
            assertEquals(enabled, DealCodec.decodeSettings(line)!!.voiceEnabled)
        }
        // 다른 메시지가 설정으로 오해되지 않는다
        assertNull(DealCodec.decodeSettings(DealCodec.encodeVoiceStart()))
        assertNull(DealCodec.decodeSettings(DealCodec.encodeSettings(SettingsMessage(true)).replace("settings", "status")))
    }

    // ── 8. v1.5 위치 표시 ────────────────────────────────────────

    @Test
    fun `시뮬레이션 12 — 찾은 매물의 시·구·동이 폰 카드·안경 HUD·음성 안내까지 간다`() {
        val record = com.balni.aptdeal.shared.calc.TradeRecord(
            aptName = "청라자이",
            excluUseAr = 84.97,
            dealAmountWon = 850_000_000L,
            dealDate = java.time.LocalDate.parse("2026-11-18"),
            umdNm = "청라동",
            regionName = "인천 서해구"
        )
        val group = com.balni.aptdeal.shared.calc.DealAnalyzer.group(listOf(record)).single()
        assertEquals("인천 서해구 청라동", group.location)
        val candidate = com.balni.aptdeal.shared.calc.DealAnalyzer.candidate(group, 795_000_000L)!!
        assertEquals("인천 서해구 청라동", candidate.location)

        // 폰 카드 (위치가 첫 줄)
        val alert = com.balni.aptdeal.shared.protocol.DealAlert.fromCandidate(candidate)
        assertEquals(
            "인천 서해구 청라동",
            com.balni.aptdeal.shared.ui.DealCardTexts.lines(alert).first()
        )

        // 폰 → 안경 한 줄
        val line = DealCodec.encodeDeal(alert)
        val decoded = DealCodec.decodeDeal(line)!!
        assertEquals("인천 서해구 청라동", decoded.location)

        // 안경 HUD 요약·상세 (480x480 · 480x640)
        for ((w, h) in listOf(480 to 480, 480 to 640)) {
            for (detail in listOf(false, true)) {
                val frame = com.balni.aptdeal.shared.hud.HudLayoutEngine.build(
                    alert = decoded, detail = detail, width = w, height = h
                )
                assertTrue(
                    "${w}x$h detail=$detail",
                    frame.lines().any { it == "위치 인천 서해구 청라동" }
                )
                assertTrue("${w}x$h 아래로", frame.texts.all { it.bottom <= h.toFloat() })
            }
        }

        // 음성 안내
        assertTrue(decoded.speakText().startsWith("급매 알림. 인천 서해구 청라동. 청라자이."))
    }

    // ── 7. 한 사이클 전체 ─────────────────────────────────────────

    @Test
    fun `시뮬레이션 11 — 앱 실행부터 안경 펌업·음성 명령까지 한 사이클`() {
        // 폰: v1.1 에서 v1.2 로 올린 뒤 처음 실행
        val localVersion = 3
        val phoneApk = sampleBytes(180_000, 21L)
        val glassesApk = sampleBytes(150_000, 22L)
        val release = ReleaseManifest.parseReleaseJson(
            releaseJson(
                3, "1.2", phoneApk.size, glassesApk.size,
                ApkTransfer.sha256Hex(phoneApk), ApkTransfer.sha256Hex(glassesApk)
            )
        )!!
        assertEquals("최신 버전 사용 중 (v1.2)", UpdatePolicy.phoneStatusText(localVersion, "1.2", release))
        assertEquals("", UpdatePolicy.bannerText(localVersion, release))

        // 안경 v1.1 앱이 붙음(버전 보고 없음) → 자동 펌업
        var pushedVersion = 0
        assertTrue(
            UpdatePolicy.shouldPushGlasses(
                UpdatePolicy.UNKNOWN_VERSION_CODE, release.versionCode,
                autoPushEnabled = true, glassesConnected = true, alreadyPushedVersionCode = pushedVersion
            )
        )
        val outcome = glassesReceive(phoneTransferLines(glassesApk, 3, "1.2", ApkTransfer.sha256Hex(glassesApk)))
        assertTrue(outcome.installed)
        if (outcome.installed) pushedVersion = release.versionCode

        // 다음 연결부터는 반복하지 않는다
        assertFalse(
            UpdatePolicy.shouldPushGlasses(
                UpdatePolicy.UNKNOWN_VERSION_CODE, release.versionCode,
                autoPushEnabled = true, glassesConnected = true, alreadyPushedVersionCode = pushedVersion
            )
        )

        // 안경에서 음성으로 「상세」 → 알아들음 → 안경 화면 모드 전환 신호
        val command = VoiceCommandParser.parse("상세히 보여줘")
        assertEquals(VoiceCommand.DETAIL, command)
        val status = DealCodec.decodeVoiceStatus(
            DealCodec.encodeVoiceStatus(VoiceStatus.recognized(command.key, command.confirmation()))
        )!!
        assertEquals("detail", status.command)
        assertTrue(VoiceCommand.fromKey(status.command).isHudAction)

        // 전송 진행률 문구도 실제 조각 수로 계산된다
        val total = ApkTransfer.totalChunks(glassesApk)
        assertEquals("안경 전송 중 0%...", UpdatePolicy.transferProgressText(0, total))
        assertEquals("안경 전송 중 100%...", UpdatePolicy.transferProgressText(total, total))
        assertEquals(100, ApkTransfer.progressPercent(total, total))
    }
}
