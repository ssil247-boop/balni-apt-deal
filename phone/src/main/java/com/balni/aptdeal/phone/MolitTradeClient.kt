package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.RtmsPage
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import java.util.concurrent.ConcurrentHashMap

/**
 * 국토교통부 **아파트 매매 실거래가** 클라이언트 — 공식 API 만 쓴다.
 *
 * 1순위: 「아파트 매매 실거래가 **상세 자료**」 `getRTMSDataSvcAptTradeDev`
 * 2순위: 「아파트 매매 실거래가 **자료**」 `getRTMSDataSvcAptTrade`  ← 상세가 0건이거나 오류일 때 자동 fallback
 *
 * 왜 fallback 이 필요한가
 *  · 상세 자료는 시군구·월 단위로 조회하는데, 어떤 지역은 데이터가 아예 비어 있다.
 *    (2026-12 확인: 옛 인천 서구 28260 은 2022~2026년 전 구간 0건, 이웃 구는 정상)
 *  · 실제로는 2026-07-01 인천 행정개편으로 28260·28110·28140 이 폐지되어
 *    데이터가 서해구(28275)·검단구(28290)·제물포구(28125)·영종구(28155)로 옮겨 갔다.
 *    그래서 **폐지된 코드로 들어오면 새 코드로 펼쳐 조회**한다([RegionCatalog.expandLegacy]).
 *  · 그래도 0건이면 일반 실거래가 API 로 한 번 더 시도한다. 그 API 는 사용자가 data.go.kr 에서
 *    따로 활용신청을 해야 하는데, 신청이 없으면 `SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30)` 이 온다.
 *    그때는 [MonthData.note] 에 "활용신청이 필요하다"는 안내를 담아 화면에 보여 준다.
 *
 * 네트워크는 [Transport] 로 분리해 두어 단위 테스트가 실제 호출 없이 fallback 경로를 검증한다.
 */
class MolitTradeClient(
    private val serviceKey: String,
    private val transport: Transport = DefaultTransport,
    /** 페이지당 행 수 (API 최대 1000) */
    private val rowsPerPage: Int = 1000,
    /** 한 달에 최대 몇 페이지까지 이어 받을지 — 1,000건 × 10 = 10,000건 (v1.9, v1.8 까지는 3페이지) */
    private val maxPages: Int = ApiClients.MAX_RTMS_PAGES
) {

    /** 실거래가 API 두 종류 */
    enum class Endpoint(val label: String, val shortLabel: String) {
        DETAIL("아파트 매매 실거래가 상세 자료", "상세"),
        GENERAL("아파트 매매 실거래가 자료", "일반")
    }

    /** 한 달치 조회 결과 — 화면·테스트가 그대로 읽는다. */
    data class MonthData(
        val lawdCd: String,
        val dealYmd: String,
        val records: List<TradeRecord> = emptyList(),
        val totalCount: Int = 0,
        /** 데이터를 실제로 준 API */
        val endpoint: Endpoint? = null,
        /** 상세 → 일반 fallback 을 썼는가 */
        val fallback: Boolean = false,
        /** 사용자에게 보여 줄 안내 (없으면 null) */
        val note: String? = null,
        /** 조회에 성공했는가 (0건이어도 응답이 정상이면 true) */
        val ok: Boolean = false
    ) {
        val isEmpty: Boolean get() = records.isEmpty()

        /** 화면 상태줄용 짧은 설명 */
        fun describe(): String = when {
            !ok -> note ?: "실거래가 조회 실패"
            records.isNotEmpty() && fallback -> "일반 API 에서 ${records.size}건"
            records.isNotEmpty() -> "${records.size}건"
            else -> note ?: "0건"
        }
    }

    /** 주입 가능한 HTTP 계층 — 테스트는 가짜 응답을 돌려준다. */
    interface Transport {
        fun get(url: String): Result<String>
    }

    object DefaultTransport : Transport {
        override fun get(url: String): Result<String> = ApiClients.requestText(url)
    }

    /** 코드·월별 캐시 — 스캔 한 번에 같은 달을 두 번 부르지 않는다. */
    private val cache = ConcurrentHashMap<String, MonthData>()

    /** 마지막으로 남긴 **중요한** 안내 — 0건 안내 같은 흔한 문구는 화면에 올리지 않는다 */
    @Volatile
    var lastNote: String? = null
        private set

    /** 상태줄에 올릴 만한 안내인가 (폐지 코드·fallback·활용신청·실패) */
    private fun important(note: String?): String? = note?.takeIf {
        it.contains("폐지") || it.contains("일반 실거래가 API") ||
            it.contains("활용신청") || it.contains("실패") || it.contains("오류")
    }

    /** 이번 스캔에서 fallback 을 썼는가 */
    @Volatile
    var usedFallback: Boolean = false
        private set

    fun clearCache() {
        cache.clear()
        lastNote = null
        usedFallback = false
    }

    /**
     * 한 달치 실거래가.
     * @param lawdCd 법정동코드 5자리 — 폐지된 코드면 새 코드로 펼쳐 모두 조회해 합친다
     */
    fun month(lawdCd: String, dealYmd: String): MonthData {
        val key = "$lawdCd:$dealYmd"
        cache[key]?.let { return it }
        val codes = if (RegionCatalog.isLegacy(lawdCd)) RegionCatalog.aliasesOf(lawdCd) else listOf(lawdCd.trim())
        val legacyNotice = RegionCatalog.legacyNotice(lawdCd)

        if (codes.size > 1) {
            val parts = codes.map { fetchOne(it, dealYmd) }
            val merged = parts.flatMap { it.records }
            val anyOk = parts.any { it.ok }
            val notes = ArrayList<String>()
            legacyNotice?.let { notes.add(it) }
            parts.mapNotNull { it.note }.distinct().forEach { notes.add(it) }
            val data = MonthData(
                lawdCd = lawdCd,
                dealYmd = dealYmd,
                records = merged,
                totalCount = parts.sumOf { it.totalCount },
                endpoint = parts.firstOrNull { it.records.isNotEmpty() }?.endpoint,
                fallback = parts.any { it.fallback },
                note = notes.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                ok = anyOk
            )
            cache[key] = data
            important(data.note)?.let { lastNote = it }
            if (data.fallback) usedFallback = true
            return data
        }
        val data = fetchOne(codes.firstOrNull() ?: lawdCd.trim(), dealYmd).let { one ->
            if (legacyNotice == null) one else one.copy(
                note = listOfNotNull(legacyNotice, one.note).joinToString(" · ")
            )
        }
        cache[key] = data
        important(data.note)?.let { lastNote = it }
        if (data.fallback) usedFallback = true
        return data
    }

    /** 상세 → 일반 순서로 한 달치를 가져온다. */
    private fun fetchOne(lawdCd: String, dealYmd: String): MonthData {
        val detail = fetchPages(Endpoint.DETAIL, lawdCd, dealYmd)
        if (detail.records.isNotEmpty()) {
            return MonthData(
                lawdCd = lawdCd,
                dealYmd = dealYmd,
                records = detail.records,
                totalCount = detail.totalCount,
                endpoint = Endpoint.DETAIL,
                ok = true
            )
        }
        // 상세가 0건이거나 실패 → 일반 실거래가 API 로 한 번 더
        val general = fetchPages(Endpoint.GENERAL, lawdCd, dealYmd)
        if (general.records.isNotEmpty()) {
            return MonthData(
                lawdCd = lawdCd,
                dealYmd = dealYmd,
                records = general.records,
                totalCount = general.totalCount,
                endpoint = Endpoint.GENERAL,
                fallback = true,
                note = "상세 자료 0건 → 일반 실거래가 API 에서 ${general.records.size}건",
                ok = true
            )
        }
        // 둘 다 0건/실패 — 이유를 최대한 자세히 남긴다
        val detailOk = detail.error == null
        val note = when {
            general.error != null && detailOk ->
                "상세 자료 0건 · 일반 실거래가 API 는 활용신청이 필요합니다 (${general.error})"
            general.error != null ->
                "실거래가 조회 실패 — ${general.error}"
            detailOk ->
                "이 지역·기간의 실거래가가 0건입니다 (개편 코드·조회 기간 확인)"
            else -> detail.error ?: "실거래가 0건"
        }
        return MonthData(
            lawdCd = lawdCd,
            dealYmd = dealYmd,
            totalCount = maxOf(detail.totalCount, general.totalCount),
            endpoint = if (detail.error == null) Endpoint.DETAIL else Endpoint.GENERAL,
            fallback = true,
            note = note,
            ok = detailOk || general.error == null
        )
    }

    private data class PageResult(
        val records: List<TradeRecord>,
        val totalCount: Int,
        val error: String?
    )

    /** 한 API 에서 페이지를 이어 받아 합친다. */
    private fun fetchPages(endpoint: Endpoint, lawdCd: String, dealYmd: String): PageResult {
        val all = ArrayList<TradeRecord>()
        var total = 0
        var error: String? = null
        var page = 1
        while (page <= maxPages) {
            val body = requestPage(endpoint, lawdCd, dealYmd, page).getOrElse { e ->
                return PageResult(all, total, e.message ?: "${endpoint.shortLabel} API 요청 실패")
            }
            val parsed: RtmsPage = runCatching { RtmsXmlParser.parse(body) }.getOrElse { e ->
                return PageResult(all, total, "응답 해석 실패: ${e.message}")
            }
            parsed.errorMessage()?.let { message ->
                error = message
                return PageResult(all, total, error)
            }
            total = parsed.totalCount
            all.addAll(parsed.records)
            if (parsed.records.isEmpty() || total <= page * rowsPerPage) break
            page++
        }
        return PageResult(all, total, error)
    }

    /** https 로 먼저, 연결이 안 되면 http 로 한 번 더 (공공데이터포털은 둘 다 열려 있다). */
    private fun requestPage(endpoint: Endpoint, lawdCd: String, dealYmd: String, page: Int): Result<String> {
        val https = transport.get(urlFor(endpoint, lawdCd, dealYmd, page, https = true))
        if (https.isSuccess) return https
        val http = transport.get(urlFor(endpoint, lawdCd, dealYmd, page, https = false))
        return if (http.isSuccess) http else https
    }

    private fun urlFor(endpoint: Endpoint, lawdCd: String, dealYmd: String, page: Int, https: Boolean): String =
        when (endpoint) {
            Endpoint.DETAIL ->
                ApiClients.rtmsUrl(serviceKey, lawdCd, dealYmd, pageNo = page, numOfRows = rowsPerPage, https = https)
            Endpoint.GENERAL ->
                ApiClients.generalRtmsUrl(serviceKey, lawdCd, dealYmd, pageNo = page, numOfRows = rowsPerPage, https = https)
        }
}
