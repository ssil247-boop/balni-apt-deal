package com.balni.aptdeal.shared.protocol

import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.model.AreaCalc
import com.balni.aptdeal.shared.parse.MiniJson
import com.balni.aptdeal.shared.parse.asList
import com.balni.aptdeal.shared.parse.asMap
import com.balni.aptdeal.shared.parse.str
import com.balni.aptdeal.shared.parse.num
import java.time.format.DateTimeFormatter

/**
 * 폰 ↔ 안경 블루투스 SPP(JSON 한 줄) 프로토콜.
 *
 * 폰 → 안경: `deal`(급매 1건), `status`(스캔 상태), `clear`, `apk_start`/`apk_chunk`/`apk_end`(안경 앱 펌업)
 * 안경 → 폰: `hello`(연결 알림), `ack`(알림 확인), `next`(다음 알림 요청),
 *            `version_info`(안경 앱 버전 보고, v1.2), `apk_result`(펌업 수신·검증 결과, v1.2)
 */
object Protocol {
    const val TYPE = "t"
    const val ID = "id"
    const val APT = "apt"
    const val AREA = "m2"
    const val PYEONG = "py"
    const val TYPE_LABEL = "type"
    const val PRICE = "price"
    const val BASE_PRICE = "base"
    const val BASE_DATE = "baseDate"
    const val DIFF = "diff"
    const val PCT = "pct"
    const val REVIEW = "review"
    const val REVIEW_DETAIL = "reviewDetail"
    const val BLOG_LINK = "blog"
    const val IMAGE_LINK = "img"
    const val SAMPLE_COUNT = "samples"
    const val THRESHOLD = "thr"
    const val TIME = "ts"
    const val TRADES = "trades"
    const val TRADE_DATE = "d"
    const val TRADE_PRICE = "p"
    const val SCAN_LABEL = "scan"
    const val COUNT = "n"
    const val MESSAGE = "msg"
    /** v1.3 — 이 후보를 어떻게 찾았는지 (quote / drop) */
    const val MODE = "mode"
    const val DROP_MONTHS = "dropMonths"
    /** v1.5 — 시·구·동 위치 — 예: `인천 서해구 청라동` */
    const val LOCATION = "loc"
    /** v1.10 — 호가를 적은 원문 글 주소 */
    const val SOURCE_URL = "src"
    /** v1.10 — 그 글의 작성일 `YYYY.MM.DD` */
    const val SOURCE_DATE = "srcDate"
    /** v1.12 — 이 호가를 적은 중개소 이름 — 예: `대박부동산` */
    const val AGENCY = "agency"
    /** v1.13 — 중개소명이 없을 때의 출처 표기 — `당근부동산`·`직거래` */
    const val PLATFORM = "platform"

    // v1.2 — 안경 앱 펌업(APK 전송)과 버전 교환
    /** 앱 versionCode (안경 → 폰: version_info, 폰 → 안경: apk_start) */
    const val VERSION = "ver"
    const val VERSION_NAME = "verName"
    const val APK_SIZE = "apkSize"
    const val APK_CHUNKS = "apkN"
    const val APK_INDEX = "apkIdx"
    const val APK_DATA = "data"
    const val APK_SHA = "apkSha"
    const val APK_TARGET = "target"
    const val OK = "ok"
    /** v1.2 — 안경 음성 제어 설정·상태 */
    const val VOICE_ENABLED = "voiceOn"
    const val VOICE_STATE = "vState"
    const val VOICE_CMD = "vCmd"
    const val VOICE_TEXT = "vText"

    object MessageType {
        const val DEAL = "deal"
        const val STATUS = "status"
        const val CLEAR = "clear"
        const val HELLO = "hello"
        const val ACK = "ack"
        const val NEXT = "next"

        /** v1.2 — 안경이 접속 직후 자기 앱 버전을 알린다 */
        const val VERSION_INFO = "version_info"
        /** v1.2 — 폰이 안경 앱 APK 를 조각내어 보낸다 */
        const val APK_START = "apk_start"
        const val APK_CHUNK = "apk_chunk"
        const val APK_END = "apk_end"
        /** v1.2 — 안경이 받은 APK 의 SHA-256 검증 결과를 돌려준다 */
        const val APK_RESULT = "apk_result"
        /** v1.2 — 안경이 한 번 탭해서 음성 명령을 시작한다 */
        const val VOICE_START = "voice_start"
        /** v1.2 — 폰이 듣는 중/알아들음/오류 상태를 안경에 보여 준다 */
        const val VOICE_STATUS = "voice_status"
        /** v1.2 — 폰이 안경 음성 제어 켜기/끄기를 알린다 */
        const val SETTINGS = "settings"
    }
}

/** 폰 → 안경: 안경 음성 제어 설정 (v1.2) */
data class SettingsMessage(val voiceEnabled: Boolean = false)

/** 폰 → 안경: 음성 인식 상태 — 듣는 중 / 알아들음 / 실패 */
data class VoiceStatus(
    val state: String = STATE_IDLE,
    val command: String = "",
    val text: String = ""
) {
    companion object {
        const val STATE_IDLE = "idle"
        const val STATE_LISTENING = "listening"
        const val STATE_RECOGNIZED = "recognized"
        const val STATE_ERROR = "error"

        fun listening(text: String = "듣는 중...") = VoiceStatus(STATE_LISTENING, "", text)
        fun recognized(command: String, text: String) = VoiceStatus(STATE_RECOGNIZED, command, text)
        fun error(text: String) = VoiceStatus(STATE_ERROR, "", text)
        fun idle() = VoiceStatus(STATE_IDLE, "", "")
    }
}

/** 안경 앱이 보고하는 버전 (v1.2) */
data class GlassesVersion(
    val versionCode: Int = 0,
    val versionName: String = ""
)

/** 폰이 보내는 APK 전송 시작 정보 */
data class ApkStartInfo(
    val totalSize: Long = 0L,
    val totalChunks: Int = 0,
    val sha256: String = "",
    val versionCode: Int = 0,
    val versionName: String = "",
    val target: String = TARGET_GLASSES
) {
    companion object {
        const val TARGET_GLASSES = "glasses"
    }
}

/** `apk_chunk` 한 조각 — index 는 0부터, data 는 Base64 */
data class ApkChunkInfo(val index: Int = 0, val data: String = "")

/** 안경이 돌려주는 수신·검증 결과 */
data class ApkResult(val ok: Boolean = false, val message: String = "")

/** 급매 알림 1건 — 안경 HUD 에 그대로 그려지는 값들 */
data class DealAlert(
    val id: String,
    val aptName: String,
    val excluUseAr: Double,
    val pyeong: Int,
    val typeLabel: String,
    val askingWon: Long,
    val baseWon: Long,
    val baseDate: String,
    val diffWon: Long,
    val diffPct: Double,
    val review: String = "",
    val reviewDetail: String = "",
    val blogLink: String = "",
    val imageLink: String = "",
    val sampleCount: Int = 0,
    val thresholdPct: Double = 5.0,
    val timeMs: Long = System.currentTimeMillis(),
    /** 최근 실거래 [{d:"2026.11.20", p:1230000000}] */
    val recentTrades: List<Pair<String, Long>> = emptyList(),
    /** v1.3 — 호가 비교(quote) / 실거래 급락(drop) */
    val mode: DealMode = DealMode.QUOTE,
    /** 실거래 급락 모드에서 '최근'으로 본 개월 수 */
    val dropMonths: Int = 0,
    /** v1.5 — 시·구·동 위치 — 예: `인천 서해구 청라동` (모르면 빈 문자열) */
    val location: String = "",
    /** v1.10 — 이 호가를 적은 원문 글 주소 (모르면 빈 문자열) */
    val sourceUrl: String = "",
    /** v1.10 — 원문 글 작성일 `YYYY.MM.DD` (모르면 빈 문자열) */
    val sourceDate: String = "",
    /** v1.12 — 이 호가를 적은 중개소 이름 — 예: `대박부동산` (모르면 빈 문자열) */
    val agency: String = "",
    /** v1.13 — 중개소명이 없을 때 카드 출처줄에 쓸 표기 — `당근부동산`·`직거래` (모르면 빈 문자열) */
    val platform: String = ""
) {
    val isLower: Boolean get() = diffWon > 0L

    val isDrop: Boolean get() = mode == DealMode.TRADE_DROP

    /** 위치가 있을 때만 카드·HUD 한 줄 — 없으면 빈 문자열 (v1.5) */
    fun locationLine(): String = location.trim()

    /** 안경 TTS 로 읽는 한 문장 — 시·구·동을 함께 읽는다 (v1.5) */
    fun speakText(): String {
        val title = if (isDrop) "실거래 급락 알림" else "급매 알림"
        val where = locationLine().takeIf { it.isNotBlank() }?.let { "$it. " }.orEmpty()
        val direction = when {
            isDrop -> "직전 평균 대비 ${pctText()}퍼센트 낮음"
            diffWon > 0L -> "기준 실거래가 대비 ${pctText()}퍼센트 낮음"
            diffWon == 0L -> "기준 실거래가와 같음"
            else -> "기준 실거래가보다 높음"
        }
        return "$title. $where${aptName}. ${pyeong}평형. " +
            "${if (isDrop) priceLabel() else "매물"} ${WonFormat.format(askingWon)}. $direction."
    }

    /** 안경 HUD 2번째 줄 — "24평형 · 59.92㎡" */
    fun areaLine(): String = if (excluUseAr > 0) "${pyeong}평형 · ${AreaCalc.formatM2(excluUseAr)}㎡" else typeLabel

    /** "8억 5,000만원" */
    fun priceText(): String = WonFormat.format(askingWon)

    /** 기준가를 부르는 이름 — 호가 모드는 "기준", 급락 모드는 "직전 평균" */
    fun baseLabel(): String = if (isDrop) "직전 평균" else "기준"

    /** 급락 모드에서 값이 무었인지 — "최근 3개월 최저 실거래" (호가 모드는 빈 문자열) */
    fun priceLabel(): String = if (isDrop) "최근 ${if (dropMonths > 0) dropMonths else 3}개월 최저 실거래" else "매물"

    /**
     * 출처 한 줄 — `출처 글 2026.12.10 작성` (v1.10)
     * v1.12 — 작성 중개소가 있으면 앞에 붙인다: `대박부동산 작성 · 출처 글 2026.12.10 작성`
     * 원문 주소도 중개소도 없으면 빈 문자열(카드에서 출처줄을 숨긴다).
     */
    fun sourceLine(): String {
        val who = agency.trim()
        val source = when {
            sourceUrl.isBlank() -> ""
            sourceDate.isBlank() -> "출처 글 (작성일 미확인)"
            else -> "출처 글 $sourceDate 작성"
        }
        // v1.13 — 중개소명이 없으면 `당근부동산`·`직거래` 같은 플랫폼 표기를 앞에 붙인다 (`당근부동산 · 출처 글 …`)
        val author = when {
            who.isNotBlank() -> "$who 작성"
            else -> platform.trim()
        }
        return when {
            author.isBlank() -> source
            source.isBlank() -> author
            else -> "$author · $source"
        }
    }

    /** 카드 배지 — "5.2% 낮음" / "실거래 급락 5.2%" */
    fun badgeText(): String =
        if (isDrop) "실거래 급락 ${pctText()}%" else if (isLower) "${pctText()}% 낮음" else "${pctText()}% 높음"

    /** "2026.11.18 실거래 9억 대비 5,000만원(5.6%) 낮음" (급락 모드는 "직전 평균") */
    fun comparisonLine(): String {
        if (baseWon <= 0L) return "기준 실거래가 없음"
        val word = if (isLower) "낮음" else if (diffWon == 0L) "같음" else "높음"
        val amount = WonFormat.format(if (diffWon >= 0) diffWon else -diffWon)
        val pct = if (diffWon == 0L) "" else "(${pctText()}%) "
        val label = if (isDrop) "직전 평균" else "실거래"
        return "$baseDate $label ${WonFormat.format(baseWon)} 대비 $amount$pct$word"
    }

    fun pctText(): String {
        val r = Math.round(Math.abs(diffPct) * 10) / 10.0
        return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }

    /** 테스트용 가상 알림 */
    companion object {
        fun fromCandidate(c: DealCandidate, nowMs: Long = System.currentTimeMillis()): DealAlert {
            val b = c.bargain
            return DealAlert(
                id = c.id,
                aptName = c.aptName,
                excluUseAr = c.excluUseAr,
                pyeong = Math.round(c.areaInfo.pyeong).toInt(),
                typeLabel = c.areaInfo.typeLabel,
                askingWon = c.askingWon,
                baseWon = b.benchmark.priceWon,
                baseDate = b.benchmark.date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                diffWon = b.diffWon,
                diffPct = b.diffPct,
                review = c.review,
                reviewDetail = c.reviewDetail,
                blogLink = c.blogLink,
                imageLink = c.imageLink,
                sampleCount = b.benchmark.sampleCount,
                thresholdPct = b.thresholdPct,
                timeMs = nowMs,
                recentTrades = c.recentTrades.map {
                    it.dealDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")) to it.dealAmountWon
                },
                mode = c.mode,
                dropMonths = c.dropMonths,
                location = c.location,
                sourceUrl = c.sourceUrl,
                sourceDate = c.sourceDate,
                agency = c.agency,
                platform = c.platform
            )
        }

        fun sample(): DealAlert {
            val now = System.currentTimeMillis()
            return DealAlert(
                id = "sample-1",
                aptName = "테스트아파트",
                excluUseAr = 84.97,
                pyeong = 35,
                typeLabel = "35평형(30평대)",
                askingWon = 795_000_000,
                baseWon = 850_000_000,
                baseDate = "2026.11.18",
                diffWon = 55_000_000,
                diffPct = 6.47,
                location = "인천 연수구 송도동",
                review = "역 5분·주차 넉넉, 관리 상태 좋다는 실거주 후기가 많습니다",
                reviewDetail = "지하철역까지 도보 5분, 단지 안이 조용하고 주차 공간이 넉넉합니다. 학군도 무난하다는 글이 많습니다.",
                sampleCount = 7,
                thresholdPct = 5.0,
                timeMs = now,
                recentTrades = listOf(
                    "2026.11.18" to 850_000_000,
                    "2026.10.02" to 842_000_000,
                    "2026.08.21" to 838_000_000
                )
            )
        }

        /** v1.3 — 실거래 급락 모드 가상 알림 (호가 키 없는 환경의 예상화면·테스트용) */
        fun sampleDrop(): DealAlert {
            val now = System.currentTimeMillis()
            return DealAlert(
                id = "sample-drop-1",
                aptName = "청라자이",
                excluUseAr = 145.32,
                pyeong = 59,
                typeLabel = "59평형(40평대 이상)",
                askingWon = 600_000_000,
                baseWon = 632_000_000,
                baseDate = "2026.09.28",
                diffWon = 32_000_000,
                diffPct = 5.06,
                location = "인천 서해구 청라동",
                review = "",
                sampleCount = 4,
                thresholdPct = 5.0,
                timeMs = now,
                recentTrades = listOf(
                    "2026.12.02" to 600_000_000,
                    "2026.11.11" to 615_000_000,
                    "2026.09.28" to 632_000_000,
                    "2026.08.14" to 640_000_000
                ),
                mode = DealMode.TRADE_DROP,
                dropMonths = 3
            )
        }
    }
}

/** 폰의 스캔 상태 — 안경 상단줄에 표시 */
data class ScanStatus(
    val scanLabel: String = "수동",
    val count: Int = 0,
    val message: String = ""
)

object DealCodec {

    fun encodeDeal(alert: DealAlert): String {
        val sb = StringBuilder(512)
        sb.append('{')
        sb.append(q(Protocol.TYPE)).append(':').append(q(Protocol.MessageType.DEAL)).append(',')
        sb.append(q(Protocol.ID)).append(':').append(q(alert.id)).append(',')
        sb.append(q(Protocol.APT)).append(':').append(q(alert.aptName)).append(',')
        sb.append(q(Protocol.AREA)).append(':').append(num(alert.excluUseAr)).append(',')
        sb.append(q(Protocol.PYEONG)).append(':').append(alert.pyeong).append(',')
        sb.append(q(Protocol.TYPE_LABEL)).append(':').append(q(alert.typeLabel)).append(',')
        sb.append(q(Protocol.PRICE)).append(':').append(alert.askingWon).append(',')
        sb.append(q(Protocol.BASE_PRICE)).append(':').append(alert.baseWon).append(',')
        sb.append(q(Protocol.BASE_DATE)).append(':').append(q(alert.baseDate)).append(',')
        sb.append(q(Protocol.DIFF)).append(':').append(alert.diffWon).append(',')
        sb.append(q(Protocol.PCT)).append(':').append(num(alert.diffPct)).append(',')
        sb.append(q(Protocol.REVIEW)).append(':').append(q(alert.review)).append(',')
        sb.append(q(Protocol.REVIEW_DETAIL)).append(':').append(q(alert.reviewDetail)).append(',')
        sb.append(q(Protocol.BLOG_LINK)).append(':').append(q(alert.blogLink)).append(',')
        sb.append(q(Protocol.IMAGE_LINK)).append(':').append(q(alert.imageLink)).append(',')
        sb.append(q(Protocol.SAMPLE_COUNT)).append(':').append(alert.sampleCount).append(',')
        sb.append(q(Protocol.THRESHOLD)).append(':').append(num(alert.thresholdPct)).append(',')
        sb.append(q(Protocol.TIME)).append(':').append(alert.timeMs).append(',')
        sb.append(q(Protocol.MODE)).append(':').append(q(alert.mode.code)).append(',')
        sb.append(q(Protocol.DROP_MONTHS)).append(':').append(alert.dropMonths).append(',')
        sb.append(q(Protocol.LOCATION)).append(':').append(q(alert.location)).append(',')
        sb.append(q(Protocol.SOURCE_URL)).append(':').append(q(alert.sourceUrl)).append(',')
        sb.append(q(Protocol.SOURCE_DATE)).append(':').append(q(alert.sourceDate)).append(',')
        sb.append(q(Protocol.AGENCY)).append(':').append(q(alert.agency)).append(',')
        sb.append(q(Protocol.PLATFORM)).append(':').append(q(alert.platform)).append(',')
        sb.append(q(Protocol.TRADES)).append(":[")
        alert.recentTrades.forEachIndexed { index, (date, price) ->
            if (index > 0) sb.append(',')
            sb.append('{').append(q(Protocol.TRADE_DATE)).append(':').append(q(date))
                .append(',').append(q(Protocol.TRADE_PRICE)).append(':').append(price).append('}')
        }
        sb.append(']')
        sb.append('}')
        return sb.toString()
    }

    fun encodeStatus(status: ScanStatus): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.STATUS) + "," +
            q(Protocol.SCAN_LABEL) + ":" + q(status.scanLabel) + "," +
            q(Protocol.COUNT) + ":" + status.count + "," +
            q(Protocol.MESSAGE) + ":" + q(status.message) + "}"

    fun encodeClear(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.CLEAR) + "}"

    fun encodeHello(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.HELLO) + "}"

    fun encodeNext(): String = "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.NEXT) + "}"

    fun encodeAck(id: String): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.ACK) + "," + q(Protocol.ID) + ":" + q(id) + "}"

    // ── v1.2: 버전 교환 · 안경 앱 펌업(APK 조각 전송) ─────────────────────

    fun encodeVersionInfo(version: GlassesVersion): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.VERSION_INFO) + "," +
            q(Protocol.VERSION) + ":" + version.versionCode + "," +
            q(Protocol.VERSION_NAME) + ":" + q(version.versionName) + "}"

    fun decodeVersionInfo(line: String): GlassesVersion? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.VERSION_INFO) return null
        return GlassesVersion(
            versionCode = map.num(Protocol.VERSION).toInt(),
            versionName = map.str(Protocol.VERSION_NAME)
        )
    }

    fun encodeApkStart(info: ApkStartInfo): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_START) + "," +
            q(Protocol.APK_SIZE) + ":" + info.totalSize + "," +
            q(Protocol.APK_CHUNKS) + ":" + info.totalChunks + "," +
            q(Protocol.APK_SHA) + ":" + q(info.sha256) + "," +
            q(Protocol.VERSION) + ":" + info.versionCode + "," +
            q(Protocol.VERSION_NAME) + ":" + q(info.versionName) + "," +
            q(Protocol.APK_TARGET) + ":" + q(info.target) + "}"

    fun decodeApkStart(line: String): ApkStartInfo? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_START) return null
        return ApkStartInfo(
            totalSize = map.num(Protocol.APK_SIZE).toLong(),
            totalChunks = map.num(Protocol.APK_CHUNKS).toInt(),
            sha256 = map.str(Protocol.APK_SHA),
            versionCode = map.num(Protocol.VERSION).toInt(),
            versionName = map.str(Protocol.VERSION_NAME),
            target = map.str(Protocol.APK_TARGET).ifBlank { ApkStartInfo.TARGET_GLASSES }
        )
    }

    fun encodeApkChunk(index: Int, base64: String): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_CHUNK) + "," +
            q(Protocol.APK_INDEX) + ":" + index + "," +
            q(Protocol.APK_DATA) + ":" + q(base64) + "}"

    fun encodeApkChunk(info: ApkChunkInfo): String = encodeApkChunk(info.index, info.data)

    fun decodeApkChunk(line: String): ApkChunkInfo? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_CHUNK) return null
        return ApkChunkInfo(
            index = map.num(Protocol.APK_INDEX).toInt(),
            data = map.str(Protocol.APK_DATA)
        )
    }

    fun encodeApkEnd(): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_END) + "}"

    fun encodeApkResult(result: ApkResult): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.APK_RESULT) + "," +
            q(Protocol.OK) + ":" + result.ok + "," +
            q(Protocol.MESSAGE) + ":" + q(result.message) + "}"

    fun decodeApkResult(line: String): ApkResult? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.APK_RESULT) return null
        val ok = when (val v = map[Protocol.OK]) {
            is Boolean -> v
            is String -> v.equals("true", ignoreCase = true)
            else -> false
        }
        return ApkResult(ok = ok, message = map.str(Protocol.MESSAGE))
    }

    // ── v1.2: 안경 음성 제어 ────────────────────────────────────────

    fun encodeVoiceStart(): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.VOICE_START) + "}"

    fun encodeVoiceStatus(status: VoiceStatus): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.VOICE_STATUS) + "," +
            q(Protocol.VOICE_STATE) + ":" + q(status.state) + "," +
            q(Protocol.VOICE_CMD) + ":" + q(status.command) + "," +
            q(Protocol.VOICE_TEXT) + ":" + q(status.text) + "}"

    fun decodeVoiceStatus(line: String): VoiceStatus? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.VOICE_STATUS) return null
        return VoiceStatus(
            state = map.str(Protocol.VOICE_STATE).ifBlank { VoiceStatus.STATE_IDLE },
            command = map.str(Protocol.VOICE_CMD),
            text = map.str(Protocol.VOICE_TEXT)
        )
    }

    fun encodeSettings(settings: SettingsMessage): String =
        "{" + q(Protocol.TYPE) + ":" + q(Protocol.MessageType.SETTINGS) + "," +
            q(Protocol.VOICE_ENABLED) + ":" + settings.voiceEnabled + "}"

    fun decodeSettings(line: String): SettingsMessage? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.SETTINGS) return null
        val on = when (val v = map[Protocol.VOICE_ENABLED]) {
            is Boolean -> v
            is String -> v.equals("true", ignoreCase = true)
            else -> false
        }
        return SettingsMessage(voiceEnabled = on)
    }

    /** 수신 메시지 종류만 빠르게 */
    fun typeOf(line: String): String =
        Regex("\"t\"\\s*:\\s*\"([^\"]+)\"").find(line)?.groupValues?.get(1).orEmpty()

    fun decodeDeal(line: String): DealAlert? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.DEAL) return null
        val trades = map[Protocol.TRADES].asList().mapNotNull { node ->
            val m = node.asMap() ?: return@mapNotNull null
            val d = m.str(Protocol.TRADE_DATE)
            val p = m.num(Protocol.TRADE_PRICE).toLong()
            if (d.isEmpty() || p <= 0L) null else d to p
        }
        return DealAlert(
            id = map.str(Protocol.ID),
            aptName = map.str(Protocol.APT),
            excluUseAr = map.num(Protocol.AREA),
            pyeong = map.num(Protocol.PYEONG).toInt(),
            typeLabel = map.str(Protocol.TYPE_LABEL),
            askingWon = map.num(Protocol.PRICE).toLong(),
            baseWon = map.num(Protocol.BASE_PRICE).toLong(),
            baseDate = map.str(Protocol.BASE_DATE),
            diffWon = map.num(Protocol.DIFF).toLong(),
            diffPct = map.num(Protocol.PCT),
            review = map.str(Protocol.REVIEW),
            reviewDetail = map.str(Protocol.REVIEW_DETAIL),
            blogLink = map.str(Protocol.BLOG_LINK),
            imageLink = map.str(Protocol.IMAGE_LINK),
            sampleCount = map.num(Protocol.SAMPLE_COUNT).toInt(),
            thresholdPct = map.num(Protocol.THRESHOLD),
            timeMs = map.num(Protocol.TIME).toLong(),
            recentTrades = trades,
            mode = DealMode.fromCode(map.str(Protocol.MODE)),
            dropMonths = map.num(Protocol.DROP_MONTHS).toInt(),
            location = map.str(Protocol.LOCATION),
            sourceUrl = map.str(Protocol.SOURCE_URL),
            sourceDate = map.str(Protocol.SOURCE_DATE),
            agency = map.str(Protocol.AGENCY),
            platform = map.str(Protocol.PLATFORM)
        )
    }

    fun decodeStatus(line: String): ScanStatus? {
        val map = runCatching { MiniJson.parseObject(line) }.getOrNull() ?: return null
        if (map.str(Protocol.TYPE) != Protocol.MessageType.STATUS) return null
        return ScanStatus(
            scanLabel = map.str(Protocol.SCAN_LABEL),
            count = map.num(Protocol.COUNT).toInt(),
            message = map.str(Protocol.MESSAGE)
        )
    }

    private fun q(value: String): String = MiniJson.quote(value)

    private fun num(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        val scaled = Math.round(value * 1000.0) / 1000.0
        return if (scaled == scaled.toLong().toDouble()) scaled.toLong().toString() else scaled.toString()
    }

    /** 안경 HUD 에서 거래 목록 한 줄 */
    fun tradeLine(trade: Pair<String, Long>): String = "${trade.first}  ${WonFormat.format(trade.second)}"

    /** 최근 거래 목록을 텍스트로 */
    fun tradesText(alert: DealAlert): String =
        alert.recentTrades.joinToString("\n") { tradeLine(it) }

    /** 안경 화면에서 쓰는 거래 1건 요약 */
    fun tradeSummary(record: TradeRecord): String =
        "${record.dealDate.format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))} ${WonFormat.format(record.dealAmountWon)}"
}
