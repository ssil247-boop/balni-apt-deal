package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.ScanInterval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.4 — 자동 스캔 간격의 일 단위 변환·경계값·마이그레이션 검증.
 *
 *  · 하루 = 1,440분 = 24시간 = 86,400,000ms, 일주일 = 10,080분 = 168시간
 *  · 수동입력 3일·14일·30일, 0·음수·365 초과 방어
 *  · v1.3 이하의 분 단위 저장값(15·30·60·0) 마이그레이션
 */
class ScanIntervalTest {

    @Test
    fun `일 단위를 분·시간·밀리초로 바꾼다`() {
        assertEquals(1_440, ScanInterval.minutesOf(1))
        assertEquals(24, ScanInterval.hoursOf(1))
        assertEquals(86_400_000L, ScanInterval.millisOf(1))

        assertEquals(10_080, ScanInterval.minutesOf(7))
        assertEquals(168, ScanInterval.hoursOf(7))
        assertEquals(604_800_000L, ScanInterval.millisOf(7))

        assertEquals(4_320, ScanInterval.minutesOf(3))
        assertEquals(43_200, ScanInterval.minutesOf(30))
        assertEquals(525_600, ScanInterval.minutesOf(365))
        assertEquals(8_760, ScanInterval.hoursOf(365))
    }

    @Test
    fun `범위를 벗어난 값은 0 또는 1~365 로 정규화한다`() {
        assertEquals(0, ScanInterval.coerce(0))
        assertEquals(0, ScanInterval.coerce(-1))
        assertEquals(0, ScanInterval.coerce(-15))
        assertEquals(1, ScanInterval.coerce(1))
        assertEquals(365, ScanInterval.coerce(365))
        assertEquals(365, ScanInterval.coerce(366))
        assertEquals(365, ScanInterval.coerce(100_000))
        // 0일은 자동 스캔 꺼짐 — 분·시간도 0
        assertEquals(0, ScanInterval.minutesOf(0))
        assertEquals(0L, ScanInterval.millisOf(-3))
    }

    @Test
    fun `직접 입력값을 검증한다 - 1~365 정수만 통과`() {
        assertEquals(3, ScanInterval.parseDays("3"))
        assertEquals(14, ScanInterval.parseDays("14"))
        assertEquals(30, ScanInterval.parseDays(" 30 "))
        assertEquals(7, ScanInterval.parseDays("7일"))
        assertEquals(365, ScanInterval.parseDays("365"))
        // 0·음수·빈칸·초과·소수·글자 거부
        assertNull(ScanInterval.parseDays("0"))
        assertNull(ScanInterval.parseDays("-3"))
        assertNull(ScanInterval.parseDays(""))
        assertNull(ScanInterval.parseDays("   "))
        assertNull(ScanInterval.parseDays(null))
        assertNull(ScanInterval.parseDays("366"))
        assertNull(ScanInterval.parseDays("1000"))
        assertNull(ScanInterval.parseDays("1.5"))
        assertNull(ScanInterval.parseDays("삼일"))
        assertNull(ScanInterval.parseDays("3일 뒤"))
    }

    @Test
    fun `수동입력 일수는 화면 문구로 그대로 보인다`() {
        assertEquals("1일", ScanInterval.label(1))
        assertEquals("7일", ScanInterval.label(7))
        assertEquals("3일", ScanInterval.label(3))
        assertEquals("30일", ScanInterval.label(30))
        assertEquals("365일", ScanInterval.label(365))
        // 끄기(0일)는 옛 「수동」 문구를 유지한다 — 안경은 이 값 뒤에 「스캔」을 붙인다
        assertEquals("수동", ScanInterval.label(0))

        assertEquals("1일 간격", ScanInterval.intervalLabel(1))
        assertEquals("7일 간격", ScanInterval.intervalLabel(7))
        assertEquals("14일 간격", ScanInterval.intervalLabel(14))
        assertEquals("수동 스캔", ScanInterval.intervalLabel(0))

        assertEquals("현재 1일 간격 (24시간)", ScanInterval.detailLabel(1))
        assertEquals("현재 7일 간격 (168시간)", ScanInterval.detailLabel(7))
        assertTrue(ScanInterval.detailLabel(0).contains("자동 스캔 꺼짐"))
    }

    @Test
    fun `자동 스캔 켜짐 여부`() {
        assertFalse(ScanInterval.isEnabled(0))
        assertFalse(ScanInterval.isEnabled(-1))
        assertTrue(ScanInterval.isEnabled(1))
        assertTrue(ScanInterval.isEnabled(365))
    }

    @Test
    fun `v1_3 이하 분 단위 저장값을 하루로 마이그레이션한다`() {
        // 15분·30분·1시간은 모두 하루로 올린다 (시간 단위는 실거래 공개 주기보다 짧았다)
        assertEquals(1, ScanInterval.migrateFromMinutes(15))
        assertEquals(1, ScanInterval.migrateFromMinutes(30))
        assertEquals(1, ScanInterval.migrateFromMinutes(60))
        assertEquals(1, ScanInterval.migrateFromMinutes(1))
        // 옛 「수동」(0)은 자동 스캔 끄기로 그대로 둔다
        assertEquals(0, ScanInterval.migrateFromMinutes(0))
        assertEquals(0, ScanInterval.migrateFromMinutes(-1))
    }

    @Test
    fun `저장값 결정 - 새 키 우선, 없으면 옛 키 변환, 둘 다 없으면 하루`() {
        // 새 키(일)가 있으면 그대로 (옛 키가 남아 있어도 무시)
        assertEquals(3, ScanInterval.resolveStoredDays(3, 15, true))
        assertEquals(0, ScanInterval.resolveStoredDays(0, 15, true))
        assertEquals(365, ScanInterval.resolveStoredDays(365, 60, true))
        // 새 키가 없고 옛 키만 있으면 변환
        assertEquals(1, ScanInterval.resolveStoredDays(null, 15, true))
        assertEquals(1, ScanInterval.resolveStoredDays(null, 60, true))
        assertEquals(0, ScanInterval.resolveStoredDays(null, 0, true))
        // 둘 다 없으면(새 설치) 기본 하루
        assertEquals(1, ScanInterval.resolveStoredDays(null, null, false))
        assertEquals(1, ScanInterval.resolveStoredDays(null, 0, false))
        // 새 키가 범위를 벗어나 있으면 정규화
        assertEquals(365, ScanInterval.resolveStoredDays(999, null, false))
        assertEquals(0, ScanInterval.resolveStoredDays(-5, null, false))
    }
}
