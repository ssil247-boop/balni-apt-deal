package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.ScanInterval

/**
 * v1.4 — 일 단위 자동 스캔의 **스케줄 계산**만 따로 떼어 낸 순수 로직.
 *
 * [DealMonitorService] 의 티커가 15초마다 이 함수들을 불러 "지금 스캔할 때인가"를 판단한다.
 * 안드로이드에 의존하지 않으므로 단위 테스트에서 시계를 앞으로 돌려 그대로 검증한다.
 */
object ScanSchedule {

    /** 서비스 티커 주기 (15초) */
    const val TICK_MS = 15_000L

    /** 「매물 찾기 시작」 직후 한 번 스캔하기까지의 지연 (3초) */
    const val FIRST_SCAN_DELAY_MS = 3_000L

    /** 자동 스캔이 켜져 있는가 (0일 = 끄기) */
    fun enabled(days: Int): Boolean = ScanInterval.isEnabled(days)

    /** 간격(밀리초) — 1일 = 86,400,000ms */
    fun intervalMillis(days: Int): Long = ScanInterval.millisOf(days)

    /** 시작 직후 첫 스캔 시각 */
    fun firstScanAt(startMs: Long): Long = startMs + FIRST_SCAN_DELAY_MS

    /** 다음 스캔 예정 시각 — 끄기면 오지 않는다 (Long.MAX_VALUE) */
    fun nextScanAt(nowMs: Long, days: Int): Long =
        if (!enabled(days)) Long.MAX_VALUE else nowMs + intervalMillis(days)

    /** 티커가 스캔을 시작해야 하는가 */
    fun isDue(nowMs: Long, nextScanAtMs: Long, days: Int): Boolean =
        enabled(days) && nowMs >= nextScanAtMs

    /**
     * 간격이 바뀌었을 때 다시 잡는 다음 스캔 시각.
     * 켜져 있으면 지금부터 새 간격 뒤, 꺼져 있으면 다시 오지 않는다.
     */
    fun reschedule(nowMs: Long, days: Int): Long = nextScanAt(nowMs, days)

    /** 테스트·로그용: 일 단위 간격을 사람이 읽는 문장으로 (`24시간마다` / `168시간마다`) */
    fun intervalText(days: Int): String = when {
        !enabled(days) -> "자동 스캔 꺼짐"
        ScanInterval.coerce(days) == 1 -> "24시간마다"
        else -> "${ScanInterval.hoursOf(days)}시간마다"
    }
}
