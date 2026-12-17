package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.model.DealLocation
import com.balni.aptdeal.shared.model.RegionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.5 — 시·구·동 위치 문자열.
 *
 * 실거래 응답에는 법정동(`umdNm`)만 있고, 시·구는 선택 지역에만 있다.
 * 둘을 합칠 때 **같은 곳이 두 번 나오지 않게** 하는 것이 이 테스트의 핵심이다.
 */
class DealLocationTest {

    @Test
    fun `지역과 법정동을 합쳐 시·구·동 한 줄을 만든다`() {
        assertEquals("인천 서해구 청라동", DealLocation.format("인천 서해구", "청라동"))
        assertEquals("서울 강남구 역삼동", DealLocation.format("서울 강남구", "역삼동"))
        // 긴 지명(경기도 시·구)도 그대로 이어진다
        assertEquals("경기 용인시 수지구 상현동", DealLocation.format("경기 용인시 수지구", "상현동"))
        assertEquals("경기 수원시 영통구 매탄동", DealLocation.format("경기 수원시 영통구", "매탄동"))
    }

    @Test
    fun `법정동에 구가 또 있으면 한 번만 남긴다`() {
        assertEquals("인천 서해구 청라동", DealLocation.format("인천 서해구", "서해구 청라동"))
        assertEquals("인천 서해구 청라동", DealLocation.format("인천 서해구", "인천 서해구 청라동"))
        assertEquals("서울 강남구 역삼동", DealLocation.format("서울 강남구", "강남구 역삼동"))
        // 법정동이 구 이름뿐이면 시·구만 남는다
        assertEquals("인천 서해구", DealLocation.format("인천 서해구", "서해구"))
    }

    @Test
    fun `법정동이나 지역이 없어도 있는 것만 보여 준다`() {
        assertEquals("인천 서해구", DealLocation.format("인천 서해구", ""))
        assertEquals("인천 서해구", DealLocation.format("인천 서해구", null))
        assertEquals("청라동", DealLocation.format("", "청라동"))
        assertEquals("청라동", DealLocation.format(null as String?, "청라동"))
        assertEquals("", DealLocation.format("", ""))
        assertEquals("", DealLocation.format(null as String?, null))
    }

    @Test
    fun `시·도 전체 이름은 짧은 이름으로 바꾼다`() {
        assertEquals("인천 서해구 청라동", DealLocation.format("인천광역시 서해구", "청라동"))
        assertEquals("서울 강남구 역삼동", DealLocation.format("서울특별시 강남구", "역삼동"))
        assertEquals("경기 용인시 수지구 상현동", DealLocation.format("경기도 용인시 수지구", "상현동"))
    }

    @Test
    fun `띄어쓰기와 중복 토큰을 정리한다`() {
        assertEquals("인천 서해구 청라동", DealLocation.format("  인천   서해구 ", " 청라동 "))
        assertEquals("인천 서해구 청라동", DealLocation.format("인천 서해구", "청라동 청라동"))
        assertEquals("인천 서해구 청라동", DealLocation.format("인천 서해구", "인천 청라동"))
        assertEquals("인천 서해구 청라동", DealLocation.format("인천\n서해구", "청라동"))
    }

    @Test
    fun `선택 지역 객체로도 같은 문자열을 만든다`() {
        val seohae = RegionCatalog.find("28275")!!
        assertEquals("인천 서해구", seohae.fullName)
        assertEquals("인천 서해구 청라동", DealLocation.of(seohae, "청라동"))
        assertEquals("인천 서해구", DealLocation.of(seohae, ""))
        // 개편 전 이름이 아니라 지금 이름을 쓴다
        assertFalse(DealLocation.of(seohae, "청라동").contains("서구 "))
    }

    @Test
    fun `화면에 보여 줄 수 있는지 판단한다`() {
        assertTrue(DealLocation.isShown("인천 서해구 청라동"))
        assertFalse(DealLocation.isShown(""))
        assertFalse(DealLocation.isShown("   "))
        assertFalse(DealLocation.isShown(null))
    }
}
