package com.balni.aptdeal.phone

import android.util.Log
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import com.balni.aptdeal.shared.parse.RtmsPage
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 공식 API 호출만 한다.
 *  · 국토교통부 아파트 매매 실거래가 상세 자료 (`getRTMSDataSvcAptTradeDev`) — 1순위
 *  · 국토교통부 아파트 매매 실거래가 자료 (`getRTMSDataSvcAptTrade`) — 0건·오류일 때 fallback
 *  · 네이버 검색 Open API (블로그 / 이미지) — 선택
 *  · 카카오/다음 검색 API (`dapi.kakao.com/v2/search/blog`, `web`) — 선택
 * 비공식 크롤링·스크래핑은 하지 않는다.
 */
object ApiClients {

    private const val TAG = "BalniApi"

    /** https 를 먼저 쓰고, 실패하면 http 로 한 번 더 시도한다(공공데이터포털은 둘 다 열려 있다). */
    const val RTMS_BASE_HTTPS = "https://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev"
    const val RTMS_BASE_HTTP = "http://apis.data.go.kr/1613000/RTMSDataSvcAptTradeDev/getRTMSDataSvcAptTradeDev"

    /** v1.3 — 「국토교통부_아파트 매매 실거래가 자료」 (상세 자료가 0건일 때 자동 fallback) */
    const val RTMS_GENERAL_HTTPS = "https://apis.data.go.kr/1613000/RTMSDataSvcAptTrade/getRTMSDataSvcAptTrade"
    const val RTMS_GENERAL_HTTP = "http://apis.data.go.kr/1613000/RTMSDataSvcAptTrade/getRTMSDataSvcAptTrade"

    private const val NAVER_BLOG = "https://openapi.naver.com/v1/search/blog.json"
    private const val NAVER_IMAGE = "https://openapi.naver.com/v1/search/image.json"

    /** v1.3 — 카카오/다음 검색 (REST API 키, Authorization: KakaoAK) */
    private const val KAKAO_BLOG = "https://dapi.kakao.com/v2/search/blog"
    private const val KAKAO_WEB = "https://dapi.kakao.com/v2/search/web"

    private const val CONNECT_TIMEOUT = 12_000
    private const val READ_TIMEOUT = 15_000

    /** 이미 URL 인코딩된 키(% 포함)는 그대로, 일반(Decoding) 키는 인코딩해서 넣는다. */
    fun encodeServiceKey(key: String): String {
        val trimmed = key.trim()
        return if (trimmed.contains("%")) trimmed else URLEncoder.encode(trimmed, "UTF-8")
    }

    fun rtmsUrl(
        serviceKey: String,
        lawdCd: String,
        dealYmd: String,
        pageNo: Int = 1,
        numOfRows: Int = 1000,
        https: Boolean = true
    ): String {
        val base = if (https) RTMS_BASE_HTTPS else RTMS_BASE_HTTP
        return "$base?serviceKey=${encodeServiceKey(serviceKey)}" +
            "&numOfRows=$numOfRows&pageNo=$pageNo" +
            "&LAWD_CD=$lawdCd&DEAL_YMD=$dealYmd"
    }

    /** v1.3 — 일반 실거래가 API 주소 (상세 자료가 0건일 때 fallback) */
    fun generalRtmsUrl(
        serviceKey: String,
        lawdCd: String,
        dealYmd: String,
        pageNo: Int = 1,
        numOfRows: Int = 1000,
        https: Boolean = true
    ): String {
        val base = if (https) RTMS_GENERAL_HTTPS else RTMS_GENERAL_HTTP
        return "$base?serviceKey=${encodeServiceKey(serviceKey)}" +
            "&numOfRows=$numOfRows&pageNo=$pageNo" +
            "&LAWD_CD=$lawdCd&DEAL_YMD=$dealYmd"
    }

    /** 실거래가 한 달치 */
    fun fetchRtmsMonth(serviceKey: String, lawdCd: String, dealYmd: String, pageNo: Int = 1): Result<RtmsPage> {
        val httpsResult = requestText(rtmsUrl(serviceKey, lawdCd, dealYmd, pageNo, 1000, https = true))
        val body = httpsResult.getOrNull()
            ?: requestText(rtmsUrl(serviceKey, lawdCd, dealYmd, pageNo, 1000, https = false)).getOrNull()
            ?: return Result.failure(httpsResult.exceptionOrNull() ?: IllegalStateException("응답 없음"))
        return try {
            Result.success(RtmsXmlParser.parse(body))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 여러 달을 이어 받아 한 목록으로 — 총 건수(totalCount)를 보고 다음 페이지도 가져온다(최대 3페이지).
     */
    fun fetchRtmsRange(serviceKey: String, region: Region, dealYmds: List<String>): Result<List<TradeRecord>> {
        val records = ArrayList<TradeRecord>()
        var lastError: String? = null
        for (ym in dealYmds) {
            var page = 1
            while (page <= 3) {
                val result = fetchRtmsMonth(serviceKey, region.lawdCd, ym, page)
                val pageData = result.getOrNull()
                if (pageData == null) {
                    lastError = result.exceptionOrNull()?.message ?: "실거래가 응답 오류(${region.name} $ym)"
                    break
                }
                val error = pageData.errorMessage()
                if (error != null) {
                    lastError = error
                    break
                }
                records.addAll(pageData.records)
                if (pageData.totalCount <= page * 1000 || pageData.records.isEmpty()) break
                page++
            }
            if (lastError != null && records.isEmpty()) break
        }
        return if (records.isEmpty() && lastError != null) {
            Result.failure(IllegalStateException(lastError))
        } else {
            Result.success(records)
        }
    }

    /** 네이버 블로그 검색 (공식 API) */
    fun fetchNaverBlog(clientId: String, clientSecret: String, query: String, display: Int = 10): Result<String> {
        val url = "$NAVER_BLOG?query=${URLEncoder.encode(query, "UTF-8")}&display=$display&sort=sim"
        return requestText(url, mapOf("X-Naver-Client-Id" to clientId, "X-Naver-Client-Secret" to clientSecret), authLabel = "네이버")
    }

    /** 네이버 이미지 검색 (평면도) */
    fun fetchNaverImage(clientId: String, clientSecret: String, query: String, display: Int = 3): Result<String> {
        val url = "$NAVER_IMAGE?query=${URLEncoder.encode(query, "UTF-8")}&display=$display&sort=sim&filter=large"
        return requestText(url, mapOf("X-Naver-Client-Id" to clientId, "X-Naver-Client-Secret" to clientSecret), authLabel = "네이버")
    }

    /** v1.3 — 카카오 블로그 검색 (공식 API, REST API 키) */
    fun fetchKakaoBlog(restKey: String, query: String, size: Int = 10): Result<String> {
        val url = "$KAKAO_BLOG?query=${URLEncoder.encode(query, "UTF-8")}&size=${size.coerceIn(1, 50)}&sort=accuracy"
        return requestText(url, kakaoHeaders(restKey), authLabel = "카카오")
    }

    /** v1.3 — 카카오 웹 문서 검색 (블로그가 비었을 때 보완) */
    fun fetchKakaoWeb(restKey: String, query: String, size: Int = 5): Result<String> {
        val url = "$KAKAO_WEB?query=${URLEncoder.encode(query, "UTF-8")}&size=${size.coerceIn(1, 50)}"
        return requestText(url, kakaoHeaders(restKey), authLabel = "카카오")
    }

    private fun kakaoHeaders(restKey: String): Map<String, String> =
        mapOf("Authorization" to "KakaoAK ${restKey.trim()}")

    fun naverSearchUrl(keyword: String, where: String = "blog"): String =
        "https://search.naver.com/search.naver?where=$where&query=${URLEncoder.encode(keyword, "UTF-8")}"

    /** HTTP GET — 본문 문자열 */
    fun requestText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        retries: Int = 1,
        authLabel: String = "API"
    ): Result<String> {
        var lastError: Exception? = null
        repeat(retries + 1) { attempt ->
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT
                    readTimeout = READ_TIMEOUT
                    setRequestProperty("User-Agent", "BalniAptDeal/1.0 (Android)")
                    setRequestProperty("Accept", "application/xml, application/json, text/plain, */*")
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).readText()
                }.orEmpty()
                conn.disconnect()
                if (code in 200..299) return Result.success(body)
                // 401/403 이면 키 오류 (네이버·카카오)
                if (code == 401 || code == 403) {
                    return Result.failure(IllegalStateException("${authLabel} API 인증 실패($code) — 키를 확인하세요"))
                }
                lastError = IllegalStateException("HTTP $code ${body.take(200)}")
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "요청 실패(${attempt + 1}): ${e.message}")
            }
        }
        return Result.failure(lastError ?: IllegalStateException("요청 실패"))
    }
}
