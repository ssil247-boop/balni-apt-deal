package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.link.DealLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.6 — 네이버부동산·호갱노노·블로그 바로가기에 **시·구·동을 붙인다**.
 *
 * 성실님 지적: "위치, 지역이 떠야 네이버부동산, 호갱노노 검색시 매물검색이되지"
 * `두산`, `공작아파트` 처럼 전국에 같은 이름 단지가 많아 단지명만으로 검색하면 엉뚱한 지역이 열린다.
 * 그래서 검색어는 항상 `지역 + 단지명` 이고, 위치를 모르면 예전처럼 단지명만 쓴다.
 */
class DealLinksTest {

    @Test
    fun `검색어는 지역이 먼저, 단지명이 뒤`() {
        assertEquals("인천 서해구 청라동 두산", DealLinks.query("두산", "인천 서해구 청라동"))
        assertEquals("두산", DealLinks.query("두산", ""))
        assertEquals("두산", DealLinks.query(" 두산 ", "   "))
        assertEquals("인천 서해구 청라동", DealLinks.query("", "인천 서해구 청라동"))
        assertEquals("", DealLinks.query("", ""))
    }

    @Test
    fun `네이버부동산 검색 주소에 지역과 단지명이 함께 인코딩된다`() {
        assertEquals(
            "https://fin.land.naver.com/search?q=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EB%91%90%EC%82%B0",
            DealLinks.naverLand("두산", "인천 서해구 청라동")
        )
        // 위치를 모르면 예전과 똑같이 단지명만
        assertEquals("https://fin.land.naver.com/search?q=%EC%97%AD%EC%82%BC%EC%9E%90%EC%9D%B4", DealLinks.naverLand("역삼자이"))
    }

    /** v1.11 — 옛 m.land 주소는 쓰지 않는다 */
    @Test
    fun `네이버부동산 주소는 fin 도메인만 쓴다`() {
        val url = DealLinks.naverLand("역삼자이", "서울 강남구 역삼동")
        assertTrue(url.startsWith("https://fin.land.naver.com/search?q="))
        assertFalse(url.contains("m.land.naver.com"))
        assertFalse(url.contains("/search/result/"))
        assertFalse(url.contains("+"))   // 공백은 + 가 아니라 %20
    }

    @Test
    fun `호갱노노 검색 주소에 지역이 들어간다`() {
        val url = DealLinks.hogangnono("공작아파트", "인천 서해구 청라동")
        assertEquals(
            "https://hogangnono.com/search?q=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EA%B3%B5%EC%9E%91%EC%95%84%ED%8C%8C%ED%8A%B8",
            url
        )
        assertFalse(url.contains("+"))   // 공백은 + 가 아니라 %20
    }

    @Test
    fun `블로그 평면도 후기 검색도 지역과 단지명을 함께 쓴다`() {
        assertEquals(
            "https://search.naver.com/search.naver?where=blog&query=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EB%91%90%EC%82%B0%20%ED%8F%89%EB%A9%B4%EB%8F%84",
            DealLinks.naverBlog("두산", "평면도", "인천 서해구 청라동")
        )
        // 급매 기본 키워드 + 위치 없음 → 예전과 같은 주소
        assertTrue(DealLinks.naverBlog("역삼자이").contains("%EA%B8%89%EB%A7%A4"))
        assertEquals(
            "https://search.naver.com/search.naver?where=blog&query=%EC%97%AD%EC%82%BC%EC%9E%90%EC%9D%B4%20%EA%B8%89%EB%A7%A4",
            DealLinks.naverBlog("역삼자이")
        )
    }

    @Test
    fun `지도 검색도 지역을 붙인다`() {
        assertTrue(DealLinks.naverMap("두산", "인천 서해구 청라동").endsWith("%20%EB%91%90%EC%82%B0"))
        assertTrue(DealLinks.naverMap("두산", "인천 서해구 청라동").contains("%EC%9D%B8%EC%B2%9C"))
    }

    @Test
    fun `단지명에 공백이 있어도 한 검색어로 묶인다`() {
        assertEquals("인천 서해구 청라동 두산 위브", DealLinks.query("두산 위브", "인천 서해구 청라동"))
        assertTrue(DealLinks.naverLand("두산 위브", "인천 서해구 청라동").contains("%20%EB%91%90%EC%82%B0%20%EC%9C%84%EB%B8%8C"))
    }
}
