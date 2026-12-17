package com.balni.aptdeal.phone

/**
 * 저장된 키로 스캔 소스를 고른다 — 화면(MainActivity)과 주기 스캔(DealMonitorService)이 같은 규칙을 쓴다.
 *
 *  · 네이버 Client ID/Secret 둘 다 있으면 → 네이버 블로그·이미지 검색
 *  · 카카오 REST API 키만 있으면 → 카카오 블로그·웹 검색
 *  · 둘 다 없으면 → [EmptyBlogSource] : 호가 검색 없이 **실거래 급락 자동 탐지**로만 동작
 */
object ScanSources {

    fun blog(prefs: Prefs): BlogSource = when {
        prefs.naverId.isNotBlank() && prefs.naverSecret.isNotBlank() ->
            ApiBlogSource(prefs.naverId, prefs.naverSecret)
        prefs.kakaoKey.isNotBlank() -> ApiKakaoBlogSource(prefs.kakaoKey)
        else -> EmptyBlogSource
    }

    fun trades(prefs: Prefs): ApiTradeSource = ApiTradeSource(prefs.dataKey)
}
