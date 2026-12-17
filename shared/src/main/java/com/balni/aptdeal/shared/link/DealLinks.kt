package com.balni.aptdeal.shared.link

import java.net.URLEncoder

/**
 * 매물 사이트로 **바로가기 링크**만 만든다.
 *
 * 이 앱은 네이버 부동산·호갱노노를 긁지 않는다(약관 위반). 대신 단지명으로 검색 결과 주소를 만들어
 * 사용자가 한 번 누르면 실제 매물·평면도를 직접 보게 한다.
 *
 * v1.6 — `두산`, `공작아파트` 처럼 전국에 같은 이름 단지가 많은 경우 단지명만으로 검색하면
 * 엉뚱한 지역이 열린다. 그래서 **시·구·동을 앞에 붙여** 검색한다 — `인천 서해구 청라동 두산`.
 * 위치를 모르면 예전처럼 단지명만 쓴다.
 */
object DealLinks {

    fun enc(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    /** 검색어 — `지역 단지명` (위치가 없으면 단지명만, 둘 다 없으면 빈 문자열) */
    fun query(complexName: String, location: String = ""): String =
        listOf(location.trim(), complexName.trim()).filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * 네이버 부동산(네이버페이 부동산) 단지 검색
     *
     * v1.11 — 옛 `m.land.naver.com/search/result/…` 는 더 이상 쓰지 않는 주소여서,
     * 현재 정식 주소인 **`fin.land.naver.com/search?q=…`** 로 바꾼다.
     * (2026-12 브라우저 확인: `fin.land.naver.com/search?q=역삼자이` → `단지 1개 · 역삼자이` 정상 표시)
     */
    fun naverLand(complexName: String, location: String = ""): String =
        "https://fin.land.naver.com/search?q=${enc(query(complexName, location))}"

    /** 호갱노노 단지 검색 */
    fun hogangnono(complexName: String, location: String = ""): String =
        "https://hogangnono.com/search?q=${enc(query(complexName, location))}"

    /** 네이버 지도에서 단지 위치 */
    fun naverMap(complexName: String, location: String = ""): String =
        "https://map.naver.com/p/search/${enc(query(complexName, location))}"

    /** 네이버 블로그 검색 (급매·후기 글) — 지역 + 단지명 + 키워드 */
    fun naverBlog(complexName: String, keyword: String = "급매", location: String = ""): String =
        "https://search.naver.com/search.naver?where=blog&query=${enc("${query(complexName, location)} $keyword")}"

    /** 국토교통부 실거래가 공개시스템 (참고용 원문 확인) */
    fun rtms(complexName: String): String =
        "https://rt.molit.go.kr/pt/menu/selectSubFrame.do"
}
