package com.balni.aptdeal.phone

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v1.15 — 예상치 못한 크래시의 원인을 다음 실행에서도 볼 수 있게 한 줄 요약으로 만든다.
 *
 * `AptDealApp` 의 기본 예외 처리기가 [summarize] 로 만든 문자열을 `Prefs.recordCrash` 에
 * 저장하고, 다음에 앱을 열 때 `MainActivity` 가 [Prefs.takeCrashNotice] 로 꺼내 보여 준다.
 * (안드로이드 의존 없음 — 단위 테스트에서 그대로 검증한다)
 */
object CrashRecorder {

    /** 요약에 남길 스택 프레임 수 */
    const val MAX_FRAMES = 6

    /** 요약 전체 최대 길이 */
    const val MAX_CHARS = 600

    /**
     * `MM-dd HH:mm · 스레드명 · 예외클래스: 메시지` + 상위 스택 프레임 몇 줄.
     * 예: `12-19 08:15 · main · RemoteServiceException: Foreground service of type dataSync timed out`
     */
    fun summarize(threadName: String?, throwable: Throwable?, nowMs: Long): String {
        val time = SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(nowMs))
        val thread = threadName?.takeIf { it.isNotBlank() } ?: "?"
        if (throwable == null) return "$time · $thread · 알 수 없는 오류"
        val head = "$time · $thread · ${throwable.javaClass.simpleName}: ${throwable.message ?: ""}".trim()
        val lines = mutableListOf(head)
        // 원인 예외를 프레임보다 먼저 — 길이 제한에 잘려도 원인이 남게
        throwable.cause?.takeIf { it !== throwable }?.let { cause ->
            lines.add("  원인: ${cause.javaClass.simpleName}: ${cause.message ?: ""}".trimEnd())
        }
        throwable.stackTrace.take(MAX_FRAMES).forEach { frame ->
            lines.add("  at ${frame.className.substringAfterLast('.')}.${frame.methodName}(${frame.fileName ?: "?"}:${frame.lineNumber})")
        }
        val total = throwable.stackTrace.size
        if (total > MAX_FRAMES) lines.add("  … 외 ${total - MAX_FRAMES}프레임")
        return lines.joinToString("\n").take(MAX_CHARS)
    }
}
