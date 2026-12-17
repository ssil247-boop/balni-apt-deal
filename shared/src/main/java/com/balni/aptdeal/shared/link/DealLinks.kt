package com.balni.aptdeal.shared.link

import java.net.URLEncoder

/**
 * 매물 사이트로 **바로가기 링크**만 만든다.
 *
 * 이 앱은 네이버 부동산·호갱노노를 긁지 않는다(약관 위반). 대신 단지명으로 검색 결과 주소를 만들어
 * 사용자가 한 번 누르면 실제 매물·평면도를 직접 보게 한다.
 */
object DealLinks {

    fun enc(value: String): String =
        URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20")

    /** 네이버 부동산 단지 검색 (모바일) */
    fun naverLand(complexName: String): String =
        "https://m.land.naver.com/search/result/${enc(complexName)}"

    /** 호갱노노 단지 검색 */
    fun hogangnono(complexName: String): String =
        "https://hogangnono.com/search?q=${enc(complexName)}"

    /** 네이버 지도에서 단지 위치 */
    fun naverMap(complexName: String): String =
        "https://map.naver.com/p/search/${enc(complexName)}"

    /** 네이버 블로그 검색 (급매·후기 글) */
    fun naverBlog(complexName: String, keyword: String = "급매"): String =
        "https://search.naver.com/search.naver?where=blog&query=${enc("$complexName $keyword")}"

    /** 국토교통부 실거래가 공개시스템 (참고용 원문 확인) */
    fun rtms(complexName: String): String =
        "https://rt.molit.go.kr/pt/menu/selectSubFrame.do"
}
