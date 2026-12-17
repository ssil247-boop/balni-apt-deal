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

    /** 한 달에 이어 받을 최대 페이지 수 — 1,000건 × 10 = 10,000건 (v1.9) */
    const val MAX_RTMS_PAGES = 10

    /**
     * 실거래가 한 달치 — **모든 페이지를 이어 받는다**. (v1.9)
     *
     * v1.8 까지는 `pageNo = 1` 만 읽어서, 한 달 거래가 1,000건을 넘는 구(예: 인천 서해구·경기 수지구)는
     * 뒤 페이지가 통째로 잘렸다. 그러면 표본이 줄어 기준가가 흔들리고, 실제로 있는 정상 거래가
     * "없는 거래"가 되어 급매 판정이 틀렸다. 이제 `totalCount` 를 보고 [MAX_RTMS_PAGES] 까지 이어 받는다.
     *
     * @param request 테스트용 HTTP 계층 — 기본은 실제 [requestText]
     */
    fun fetchRtmsMonth(
        serviceKey: String,
        lawdCd: String,
        dealYmd: String,
        pageNo: Int = 1,
        maxPages: Int = MAX_RTMS_PAGES,
        request: (String) -> Result<String> = { requestText(it) }
    ): Result<RtmsPage> {
        val records = ArrayList<TradeRecord>()
        var first: RtmsPage? = null
        var total = 0
        var lastError: Exception? = null
        var page = pageNo
        var fetched = 0
        while (fetched < maxPages) {
            val https = request(rtmsUrl(serviceKey, lawdCd, dealYmd, page, 1000, https = true))
            val body = https.getOrNull()
                ?: request(rtmsUrl(serviceKey, lawdCd, dealYmd, page, 1000, https = false)).getOrNull()
            if (body == null) {
                lastError = Exception(https.exceptionOrNull()?.message ?: "응답 없음")
                break
            }
            val parsed = try {
                RtmsXmlParser.parse(body)
            } catch (e: Exception) {
                lastError = e
                break
            }
            if (first == null) {
                first = parsed
                // 첫 페이지가 오류 응답이면 더 받을 필요가 없다
                if (parsed.errorMessage() != null) return Result.success(parsed)
            }
            total = parsed.totalCount
            records.addAll(parsed.records)
            fetched++
            // 남은 거래가 없거나, 받은 수가 totalCount 를 채웠으면 끝
            if (parsed.records.isEmpty() || total <= records.size) break
            page++
        }
        val head = first
        if (head == null) {
            return Result.failure(lastError ?: IllegalStateException("응답 없음"))
        }
        return Result.success(head.copy(records = records, totalCount = maxOf(total, head.totalCount)))
    }

    /**
     * 여러 달을 이어 받아 한 목록으로 — 달마다 [fetchRtmsMonth] 가 페이지를 모두 이어 받는다.
     */
    fun fetchRtmsRange(serviceKey: String, region: Region, dealYmds: List<String>): Result<List<TradeRecord>> {
        val records = ArrayList<TradeRecord>()
        var lastError: String? = null
        for (ym in dealYmds) {
            val result = fetchRtmsMonth(serviceKey, region.lawdCd, ym)
            val pageData = result.getOrNull()
            if (pageData == null) {
                lastError = result.exceptionOrNull()?.message ?: "실거래가 응답 오류(${region.name} $ym)"
                continue
            }
            val error = pageData.errorMessage()
            if (error != null) {
                lastError = error
                continue
            }
            records.addAll(pageData.records)
        }
        return if (records.isEmpty() && lastError != null) {
            Result.failure(IllegalStateException(lastError))
        } else {
            Result.success(records)
        }
    }

    /**
     * 네이버 블로그 검색 (공식 API)
     *
     * v1.10 — `sort=sim` → **`sort=date`**. 급매 글은 최신글이 곧 지금 있는 매물이라,
     * 정확도순으로 오래된 글·칼럼이 먼저 오면 이미 팔린 가격를 호가로 읽게 된다.
     */
    fun fetchNaverBlog(clientId: String, clientSecret: String, query: String, display: Int = 10): Result<String> {
        val url = naverBlogUrl(query, display)
        return requestText(url, mapOf("X-Naver-Client-Id" to clientId, "X-Naver-Client-Secret" to clientSecret), authLabel = "네이버")
    }

    /** 네이버 블로그 검색 주소 — `sort=date`(최신순). */
    fun naverBlogUrl(query: String, display: Int = 10): String =
        "$NAVER_BLOG?query=${URLEncoder.encode(query, "UTF-8")}&display=$display&sort=date"

    /** 네이버 이미지 검색 (평면도) */
    fun fetchNaverImage(clientId: String, clientSecret: String, query: String, display: Int = 3): Result<String> {
        val url = "$NAVER_IMAGE?query=${URLEncoder.encode(query, "UTF-8")}&display=$display&sort=sim&filter=large"
        return requestText(url, mapOf("X-Naver-Client-Id" to clientId, "X-Naver-Client-Secret" to clientSecret), authLabel = "네이버")
    }

    /**
     * v1.3 — 카카오 블로그 검색 (공식 API, REST API 키)
     *
     * v1.10 — `sort=accuracy` → **`sort=recency`**. 최신 글을 먼지저 오게 해 최근 매물 글을 먼저 본다.
     */
    fun fetchKakaoBlog(restKey: String, query: String, size: Int = 10): Result<String> {
        return requestText(kakaoBlogUrl(query, size), kakaoHeaders(restKey), authLabel = "카카오")
    }

    /** 카카오 블로그 검색 주소 — `sort=recency`(최신순) */
    fun kakaoBlogUrl(query: String, size: Int = 10): String =
        "$KAKAO_BLOG?query=${URLEncoder.encode(query, "UTF-8")}&size=${size.coerceIn(1, 50)}&sort=recency"

    /** v1.3 — 카카오 웹 문서 검색 (블로그가 비었을 때 보완) — v1.10 부터 최신순 */
    fun fetchKakaoWeb(restKey: String, query: String, size: Int = 5): Result<String> {
        return requestText(kakaoWebUrl(query, size), kakaoHeaders(restKey), authLabel = "카카오")
    }

    /** 카카오 웹 문서 검색 주소 — `sort=recency`(최신순) */
    fun kakaoWebUrl(query: String, size: Int = 5): String =
        "$KAKAO_WEB?query=${URLEncoder.encode(query, "UTF-8")}&size=${size.coerceIn(1, 50)}&sort=recency"

    private fun kakaoHeaders(restKey: String): Map<String, String> =
        mapOf("Authorization" to "KakaoAK ${restKey.trim()}")

    /**
     * 401/403 안내 문구 — v1.11
     *
     * 예) `실거래가 API 인증 실패 또는 일일 트래픽 한도 초과(403) — 키·활용신청·일일 한도를 확인하세요`
     * 403 은 키가 틀린 경우와 하루 호출 한도를 넘긴 경우 둘 다에서 오기 때문에 둘을 함께 적는다.
     */
    fun quotaMessage(authLabel: String, code: Int): String =
        "${authLabel.trim()} API 인증 실패 또는 일일 트래픽 한도 초과($code) — 키·활용신청·일일 한도를 확인하세요"

    fun naverSearchUrl(keyword: String, where: String = "blog"): String =
        "https://search.naver.com/search.naver?where=$where&query=${URLEncoder.encode(keyword, "UTF-8")}"

    /**
     * HTTP GET — 본문 문자열
     *
     * @param authLabel 403 문구 앞에 붙는 서비스 이름. v1.11 — 기본값이 `"API"` 라서
     *   **"API API 인증 실패(403)"** 처럼 `API` 가 두 번 겹쳐 나왔다. 실거래가(공공데이터포털)
     *   호출은 이 기본값을 쓰므로 `"실거래가"` 로 바꾼다.
     */
    fun requestText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        retries: Int = 1,
        authLabel: String = "실거래가"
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
                // 401/403 이면 키 오류 또는 일일 호출 한도 초과 (공공데이터포털·네이버·카카오)
                if (code == 401 || code == 403) {
                    return Result.failure(IllegalStateException(quotaMessage(authLabel, code)))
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
