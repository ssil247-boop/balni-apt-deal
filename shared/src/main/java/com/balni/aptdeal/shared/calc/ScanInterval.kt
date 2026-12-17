package com.balni.aptdeal.shared.calc

/**
 * v1.4 — 자동 스캔 간격을 **일(day) 단위**로 다룬다.
 *
 * v1.3 까지는 분 단위(`15분 · 30분 · 1시간 · 수동`)였지만, 급매를 몇 시간마다 다시 훑는 것은
 * 실거래가 공개 주기(계약일 기준, 하루 단위)에 비해 지나치게 잦았다. 이제 간격은
 * **하루(1일) / 일주일(7일) / 직접 입력(N일, 1~365일) / 끄기(0일)** 네 가지다.
 *
 *  · [OFF] = 0 — 자동 스캔을 하지 않는다(「지금 한 번 스캔」만). 옛 「수동」과 같은 뜻.
 *  · [DEFAULT_DAYS] = 1 — 새 설치·옛 값 마이그레이션의 기본값.
 *  · 값은 항상 [coerce] 를 거쳐 0 또는 1~365 로 정규화한다(음수·초과 방어).
 */
object ScanInterval {

    /** 자동 스캔 안 함 (옛 「수동」) */
    const val OFF = 0

    const val MIN_DAYS = 1
    const val MAX_DAYS = 365
    const val DEFAULT_DAYS = 1

    const val MINUTES_PER_DAY = 1_440
    const val MILLIS_PER_DAY = 86_400_000L

    /** 끄기 상태의 문구 — 안경·폰 상태줄에서 쓰던 「수동」을 그대로 유지한다 */
    const val LABEL_OFF = "수동"

    /** 0 또는 1~365 로 정규화 (음수·0 미만은 끄기, 365 초과는 365) */
    fun coerce(days: Int): Int = when {
        days < MIN_DAYS -> OFF
        days > MAX_DAYS -> MAX_DAYS
        else -> days
    }

    /** 자동 스캔이 켜져 있는가 (0일 = 끄기) */
    fun isEnabled(days: Int): Boolean = coerce(days) >= MIN_DAYS

    /** 일 → 분 (1일 = 1,440분) */
    fun minutesOf(days: Int): Int = coerce(days) * MINUTES_PER_DAY

    /** 일 → 시간 (1일 = 24시간) */
    fun hoursOf(days: Int): Int = coerce(days) * 24

    /** 일 → 밀리초 (1일 = 86,400,000ms) */
    fun millisOf(days: Int): Long = coerce(days).toLong() * MILLIS_PER_DAY

    /**
     * 사용자가 직접 입력한 일 수를 검증한다. `"3"`, `"14"`, `"30일"`, `" 7 "` 은 통과하고
     * 빈칸·0·음수·소수·365 초과·글자는 null(거부).
     */
    fun parseDays(raw: String?): Int? {
        val text = raw
            ?.trim()
            ?.removeSuffix("일")
            ?.replace(",", "")
            ?.replace(" ", "")
            ?.trim()
            ?: return null
        if (text.isEmpty()) return null
        if (!text.all { it.isDigit() }) return null
        val value = text.toIntOrNull() ?: return null
        return value.takeIf { it in MIN_DAYS..MAX_DAYS }
    }

    /**
     * 안경 HUD 상태줄 문구 — `1일`, `7일`, `30일`, 끄기면 `수동`.
     * (HUD 는 이 값 뒤에 `스캔` 을 붙여 `1일 스캔` 으로 그린다)
     */
    fun label(days: Int): String = when (coerce(days)) {
        OFF -> LABEL_OFF
        else -> "${coerce(days)}일"
    }

    /** 폰 상태줄 간격 문구 — `1일 간격`, `7일 간격`, 끄기면 `수동 스캔` */
    fun intervalLabel(days: Int): String = when (coerce(days)) {
        OFF -> "수동 스캔"
        else -> "${coerce(days)}일 간격"
    }

    /** 상세 설명 — `현재 7일 간격 (168시간)` 처럼 확인용으로 보여 준다 */
    fun detailLabel(days: Int): String = when (coerce(days)) {
        OFF -> "자동 스캔 꺼짐 — 「지금 한 번 스캔」만 사용합니다"
        else -> "현재 ${coerce(days)}일 간격 (${hoursOf(days)}시간)"
    }

    /**
     * v1.3 이하 저장값(분) → 일 단위 마이그레이션.
     * 15·30·60분처럼 시간 단위 값은 너무 짧았으므로 **하루(1일)** 로 올리고,
     * 0(옛 「수동」)은 그대로 자동 스캔 끄기로 둔다.
     */
    fun migrateFromMinutes(minutes: Int): Int = if (minutes <= OFF) OFF else DEFAULT_DAYS

    /**
     * 저장소에서 읽은 값을 결정한다.
     *  · 새 키(일)가 있으면 그 값
     *  · 없고 옛 키(분)가 있으면 [migrateFromMinutes]
     *  · 둘 다 없으면(새 설치) [DEFAULT_DAYS]
     */
    fun resolveStoredDays(storedDays: Int?, legacyMinutes: Int?, legacyPresent: Boolean): Int = when {
        storedDays != null -> coerce(storedDays)
        legacyPresent -> migrateFromMinutes(legacyMinutes ?: OFF)
        else -> DEFAULT_DAYS
    }
}
