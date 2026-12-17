package com.balni.aptdeal.shared.voice

/**
 * v1.2 — 안경·폰에서 말로 시키는 명령.
 *
 * 안경을 한 번 탭하면 폰이 블루투스 SCO 마이크로 듣고, 알아들은 말을 이 명령으로 바꾼다.
 * 폰 앱의 `🎤 음성 명령` 버튼도 같은 인식·같은 명령을 쓴다.
 */
enum class VoiceCommand(val key: String, val label: String) {
    NEXT("next", "다음 매물"),
    DETAIL("detail", "상세 보기"),
    SUMMARY("summary", "요약 보기"),
    SCAN("scan", "지금 한 번 스캔"),
    STOP_SCAN("stop_scan", "매물 찾기 종료"),
    STOP_CONNECT("stop_connect", "안경 연결 중지"),
    CLOSE("close", "안경 앱 종료"),
    UPDATE("update", "업데이트 확인"),
    UNKNOWN("unknown", "");

    /** 안경 화면 안에서 끝나는 동작인가 (다음·상세·요약·종료) */
    val isHudAction: Boolean
        get() = this == NEXT || this == DETAIL || this == SUMMARY || this == CLOSE

    /** 알아들었을 때 TTS 로 짧게 확인해 주는 말 */
    fun confirmation(): String = when (this) {
        NEXT -> "다음 매물"
        DETAIL -> "상세 보기"
        SUMMARY -> "요약 보기"
        SCAN -> "지금 한 번 찾습니다"
        STOP_SCAN -> "매물 찾기를 종료합니다"
        STOP_CONNECT -> "안경 연결을 중지합니다"
        CLOSE -> "안경 앱을 종료합니다"
        UPDATE -> "업데이트를 확인합니다"
        UNKNOWN -> "다시 말씀해 주세요"
    }

    companion object {
        fun fromKey(key: String): VoiceCommand =
            entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}

/**
 * 한국어 음성 인식 결과 → [VoiceCommand].
 *
 * 인식 결과에는 조사·띄어쓰기·문장부호가 붙기 때문에(예: "다음 매물 좀 보여줘"), 공백과 문장부호를
 * 지운 뒤 **핵심 낱말이 들어 있는지**로 판단한다. `매물 찾기 종료` 처럼 다른 명령의 낱말을 품은
 * 문장이 있으므로 긴 명령을 먼저 검사한다.
 */
object VoiceCommandParser {

    private val rules: List<Pair<VoiceCommand, List<String>>> = listOf(
        VoiceCommand.STOP_CONNECT to listOf("연결중지", "연결끊", "안경연결중지", "블루투스끊", "연결해제"),
        VoiceCommand.STOP_SCAN to listOf("매물찾기종료", "찾기종료", "스캔종료", "스캔중지", "매물찾기중지", "찾기중지"),
        VoiceCommand.UPDATE to listOf("업데이트", "펌업", "새버전", "버전확인"),
        VoiceCommand.NEXT to listOf("다음매물", "다음", "넥스트"),
        VoiceCommand.DETAIL to listOf("상세", "자세히", "후기", "디테일"),
        VoiceCommand.SUMMARY to listOf("요약", "간단히", "짧게"),
        VoiceCommand.SCAN to listOf("스캔", "새로고침", "매물찾기", "지금찾기", "찾아줘"),
        VoiceCommand.CLOSE to listOf("종료", "닫아", "꺼줘", "끝내")
    )

    /** 공백·문장부호를 지우고 소문자로 — "다음, 매물!" → "다음매물" */
    fun normalize(text: String): String = buildString(text.length) {
        for (c in text.lowercase()) {
            if (c.isLetterOrDigit()) append(c)
        }
    }

    /** 한 문장에서 명령 찾기 */
    fun parse(text: String): VoiceCommand {
        val n = normalize(text)
        if (n.isEmpty()) return VoiceCommand.UNKNOWN
        for ((command, keywords) in rules) {
            if (keywords.any { n.contains(it) }) return command
        }
        return VoiceCommand.UNKNOWN
    }

    /** 인식 후보 여러 개 중 먼저 알아들은 명령 (모두 모르면 UNKNOWN) */
    fun parseAny(candidates: List<String>): VoiceCommand {
        for (candidate in candidates) {
            val command = parse(candidate)
            if (command != VoiceCommand.UNKNOWN) return command
        }
        return VoiceCommand.UNKNOWN
    }

    /** 폰·안경에 보여 줄 도움말 — 어떤 말을 하면 되는지 */
    fun helpText(): String = "다음 · 상세 · 요약 · 스캔 · 종료 · 업데이트"
}
