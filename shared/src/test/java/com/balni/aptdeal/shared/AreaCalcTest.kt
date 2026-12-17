package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.AreaCalc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AreaCalcTest {

    @Test
    fun `전용면적을 공급면적 기준 평형으로 환산한다`() {
        // 59.92㎡ → 24.5평형
        assertEquals(24.5, AreaCalc.pyeong(59.92), 0.1)
        // 84.99㎡ → 34.7평형 (국민평형 84㎡ = 34평형)
        assertEquals(34.7, AreaCalc.pyeong(84.99), 0.1)
        // 101.2㎡ → 41.4평형
        assertEquals(41.4, AreaCalc.pyeong(101.2), 0.1)
    }

    @Test
    fun `평형대 구분`() {
        assertEquals(AreaBand.UNDER_20, AreaCalc.bandOf(39.6))    // 16평형
        assertEquals(AreaBand.BAND_20, AreaCalc.bandOf(49.9))     // 20.4평형
        assertEquals(AreaBand.BAND_20, AreaCalc.bandOf(59.92))    // 24.5평형
        assertEquals(AreaBand.BAND_30, AreaCalc.bandOf(74.0))     // 30.2평형
        assertEquals(AreaBand.BAND_30, AreaCalc.bandOf(84.99))    // 34.7평형
        assertEquals(AreaBand.OVER_40, AreaCalc.bandOf(99.0))     // 40.5평형(40평 경계 바로 위)
        assertEquals(AreaBand.OVER_40, AreaCalc.bandOf(101.2))    // 41.4평형
    }

    @Test
    fun `경계값 처리`() {
        // 20평형 경계: 20.0 * 0.74 * 3.305785 = 48.92㎡
        val justUnder20 = 48.5
        val justOver20 = 49.5
        assertEquals(AreaBand.UNDER_20, AreaCalc.bandOf(justUnder20))
        assertEquals(AreaBand.BAND_20, AreaCalc.bandOf(justOver20))
        // 40평형 경계: 40 * 0.74 * 3.305785 = 97.85㎡
        assertTrue(AreaCalc.bandOf(97.5) == AreaBand.BAND_30)
        assertTrue(AreaCalc.bandOf(98.2) == AreaBand.OVER_40)
    }

    @Test
    fun `표시 문자열`() {
        assertEquals("24평형", AreaCalc.pyeongLabel(59.92))
        assertEquals("59.92㎡ · 24평형", AreaCalc.areaText(59.92))
        assertEquals("84.99㎡ · 35평형", AreaCalc.areaText(84.99))
        assertEquals("24평형(20평대)", AreaCalc.typeLabel(59.92))
        assertEquals("35평형(30평대)", AreaCalc.typeLabel(84.99))
        assertEquals("41평형(40평대 이상)", AreaCalc.typeLabel(101.2))
    }

    @Test
    fun `면적 없음 처리`() {
        assertEquals(0.0, AreaCalc.pyeong(0.0), 0.0)
        assertEquals("면적미상", AreaCalc.pyeongLabel(0.0))
        assertEquals("전용면적 미상", AreaCalc.areaText(0.0))
        assertEquals(AreaBand.ALL, AreaCalc.bandOf(0.0))
    }

    @Test
    fun `타입 묶음 키는 1제곱미터 단위`() {
        // v1.9 — 0.1㎡ 단위로 쪼개면 59.84·59.93 같은 같은 타입이 흩어져 표본이 부족했다
        assertEquals("60", AreaCalc.areaKey(59.92))
        assertEquals("60", AreaCalc.areaKey(59.84))
        assertEquals("60", AreaCalc.areaKey(59.93))
        assertEquals("85", AreaCalc.areaKey(84.94))
        assertEquals("85", AreaCalc.areaKey(84.99))
        assertEquals("85", AreaCalc.areaKey(84.97))
        // 84㎡와 59㎡는 당연히 분리 유지
        assertNotEquals(AreaCalc.areaKey(84.97), AreaCalc.areaKey(59.92))
        assertEquals("0", AreaCalc.areaKey(0.0))
    }

    @Test
    fun `면적 필터 동작`() {
        assertTrue(AreaBand.BAND_30.matches(84.99))
        assertTrue(!AreaBand.BAND_20.matches(84.99))
        assertTrue(AreaBand.ALL.matches(84.99))
        assertTrue(AreaBand.OVER_40.matches(101.2))
    }

    @Test
    fun `소수 표기는 뒤쪽 0을 남기지 않는다`() {
        assertEquals("59.92", AreaCalc.formatM2(59.92))
        assertEquals("85", AreaCalc.formatM2(84.9999))
        assertEquals("74.1", AreaCalc.formatM2(74.10))
    }
}
