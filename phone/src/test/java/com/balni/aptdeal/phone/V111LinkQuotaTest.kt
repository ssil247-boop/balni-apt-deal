package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.link.DealLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.11 — ① 네이버 부동산 링크를 `fin.land.naver.com/search?q=` 로 교체
 *          ② `"API API 인증 실패(403)"` 처럼 `API` 가 두 번 겹치던 문구 정리
 *
 * 성실님 지적: 카드의 `네이버부동산` 버튼이 죽은 주소로 열렸고, 실거래가 403 오류 문구가
 * `실거래가 API API 인증 실패(403)` 처럼 읽히지 않게 나왔습니다.
 */
class V111LinkQuotaTest {

    /** 카드의 `네이버부동산` 버튼이 쓰는 주소 — 실제 단지명·위치로 확인 */
    @Test
    fun `카드의 네이버부동산 버튼은 fin 주소로 열린다`() {
        val url = DealLinks.naverLand("청라자이", "인천 서해구 청라동")
        assertEquals(
            "https://fin.land.naver.com/search?q=" +
                "%EC%9D%B8%EC%B2%9C%20%EC%84%9C%ED%95%B4%EA%B5%AC%20%EC%B2%AD%EB%9D%BC%EB%8F%99%20%EC%B2%AD%EB%9D%BC%EC%9E%90%EC%9D%B4",
            url
        )
        assertFalse("옛 m.land 주소가 남으면 안 된다", url.contains("m.land.naver.com"))
        assertFalse("옛 검색 경로가 남으면 안 된다", url.contains("/search/result/"))
    }

    @Test
    fun `위치가 없어도 fin 주소로 단지명만 검색한다`() {
        assertEquals(
            "https://fin.land.naver.com/search?q=%EC%97%AD%EC%82%BC%EC%9E%90%EC%9D%B4",
            DealLinks.naverLand("역삼자이")
        )
    }

    /** 403 문구 — `API` 가 두 번 나오면 안 된다 */
    @Test
    fun `403 문구에 API 가 두 번 겹치지 않는다`() {
        val message = ApiClients.quotaMessage("실거래가", 403)
        assertFalse("겹친 문구", message.contains("API API"))
        assertEquals(1, Regex("API").findAll(message).count())
    }

    @Test
    fun `실거래가 403 문구는 인증 실패와 일일 트래픽 한도를 함께 알린다`() {
        val message = ApiClients.quotaMessage("실거래가", 403)
        assertTrue(message.startsWith("실거래가 API 인증 실패 또는 일일 트래픽 한도 초과(403)"))
        assertTrue(message.contains("키·활용신청·일일 한도"))
    }

    @Test
    fun `네이버 카카오 403 도 같은 형식으로 읽힌다`() {
        val naver = ApiClients.quotaMessage("네이버", 403)
        val kakao = ApiClients.quotaMessage("카카오", 401)
        assertTrue(naver.startsWith("네이버 API 인증 실패 또는 일일 트래픽 한도 초과(403)"))
        assertTrue(kakao.startsWith("카카오 API 인증 실패 또는 일일 트래픽 한도 초과(401)"))
        assertFalse(naver.contains("API API"))
        assertFalse(kakao.contains("API API"))
    }

    /** 실거래가 호출부는 authLabel 을 넘기지 않는다 — 기본값이 실거래가 문구여야 한다 */
    @Test
    fun `실거래가 401 문구도 같은 형식이다`() {
        val message = ApiClients.quotaMessage("실거래가", 401)
        assertEquals(1, Regex("API").findAll(message).count())
        assertTrue(message.endsWith("(401) — 키·활용신청·일일 한도를 확인하세요"))
    }
}
