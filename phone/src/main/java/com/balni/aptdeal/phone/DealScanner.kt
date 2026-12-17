package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.DealDropDetector
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.parse.AgencyListingFilter
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.KakaoSearchParser
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.DealAlert
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** 스캐너가 바깥과 이야기하는 통로 — 실제 앱은 공식 API, 테스트는 가짜 데이터를 넣는다. */
interface TradeSource {
    fun month(region: Region, yyyymm: String): List<TradeRecord>?
}

interface BlogSource {
    fun blog(query: String, display: Int = 10): List<BlogSnippet>

    /**
     * v1.13 — **웹 문서 검색** 보조 소스. 카카오 웹 검색은 티스토리·카페·중개소 홈페이지·당근부동산 같은
     * 공개 온라인 플랫폼 글도 찾아 준다. 지원하지 않는 소스(네이버 블로그 전용 등)는 빈 목록.
     */
    fun web(query: String, display: Int = 10): List<BlogSnippet> = emptyList()

    fun image(query: String): String

    /**
     * 검색 키가 있어 호가를 읽을 수 있는가.
     * false 면(네이버·카카오 키가 모두 없음) 호가 검색을 건너뛰고 실거래 급락 탐지로만 동작한다.
     */
    val available: Boolean get() = true
}

/** 키가 없을 때 쓰는 빈 소스 — 네트워크를 부르지 않는다. */
object EmptyBlogSource : BlogSource {
    override fun blog(query: String, display: Int): List<BlogSnippet> = emptyList()
    override fun image(query: String): String = ""
    override val available: Boolean get() = false
}

data class ScanResult(
    val candidates: List<DealCandidate>,
    val alerts: List<DealAlert>,
    val message: String,
    val ok: Boolean,
    val scannedRegions: Int,
    val scannedGroups: Int,
    val apiCalls: Int,
    /** 호가 비교로 찾은 후보 수 (키가 있어야 1 이상) */
    val quoteCount: Int = 0,
    /** 실거래 급락으로 찾은 후보 수 — 옵션을 켠 경우에만 1 이상 (v1.9) */
    val dropCount: Int = 0,
    /** 호가 검색 키를 썼는가 */
    val quoteMode: Boolean = false,
    /** v1.6 — 직거래·비정상 이상치로 빼낸 건수 안내 (없으면 빈 문자열) */
    val filterNote: String = "",
    /** v1.9 — 검색 키가 없어 급매물을 찾지 못했고 키 입력 안내를 띄운 상태 */
    val needsQuoteKey: Boolean = false
)

/**
 * 급매 스캔 파이프라인. (v1.10 — **최근 30일 실제 매물 글의 호가만** 쓴다)
 *
 * **호가 모드** (네이버 또는 카카오 검색 키가 있을 때)
 *  1) 고른 지역·기간의 실거래가를 모아 단지+타입으로 묶는다
 *  2) 평형 필터를 적용하고, 최근 거래가 있는 단지부터 본다(검색 호출 수를 제한)
 *  3) "단지명 급매" 글 중 **최근 30일 이내이면서 실제 매물 글**에서만 그 평형의 호가를 뽑는다
 *     ([NaverBlogParser.listingSnippets] — 오래된 글·칼럼·홍보글은 호가에서 뺀다)
 *  4) 기준(임계값)보다 낮으면 후보로 만들고, 그 호가를 적은 글의 **주소·작성일**을 카드에 붙인다
 *  5) "실거주 후기" 글에서 한 줄 요약을 붙인다
 *
 * **검색 키가 없을 때** — 급매 후보를 **만들지 않는다**. "최근 3개월 최저 실거래가"는 매물이 아니라
 * 이미 팔린 거래이므로 급매물로 소개하면 안 된다(성실님 지적: "낮은 실거래가 소개는 뭐야").
 * 실거래가만 확인하고 [QUOTE_KEY_GUIDE] 안내를 돌려준다.
 *
 * **실거래 급락 모드** — `includeTradeDrops = true` 로 **직접 켰을 때만** 돈다(기본 꺼짐).
 * 켜면 [DealDropDetector] 결과를 급매 후보 뒤에 `급락` 카드로 붙인다. 기본값에서는 절대 섞이지 않는다.
 *
 * 비공식 크롤링을 하지 않는다 — 블로그/이미지는 네이버·카카오 **공식 검색 API** 결과만 쓴다.
 */
class DealScanner(
    private val trades: TradeSource,
    private val blogs: BlogSource,
    private val today: LocalDate = LocalDate.now(),
    private val maxGroups: Int = 10,
    private val maxCandidates: Int = 5,
    /** 실거래 급락 모드에서 '최근'으로 볼 개월 수 */
    private val dropRecentMonths: Int = DealDropDetector.DEFAULT_RECENT_MONTHS,
    /** v1.9 — 실거래 급락 카드를 급매물에 섞을지. 기본 **false** (옵션을 켠 사람만) */
    private val includeTradeDrops: Boolean = false
) {

    companion object {
        /** 검색 키가 없을 때 화면·상태줄에 그대로 보여 주는 안내 (v1.9) */
        const val QUOTE_KEY_GUIDE =
            "블로그·웹 급매물 검색을 위해 카카오 REST API 키(무료)를 입력해 주세요"
    }

    fun scan(
        regions: List<Region>,
        periodMonths: Int,
        band: AreaBand,
        thresholdPct: Double,
        fetchReviews: Boolean = true
    ): ScanResult {
        if (regions.isEmpty()) {
            return ScanResult(emptyList(), emptyList(), "지역을 하나 이상 선택하세요", false, 0, 0, 0)
        }
        val window = TradeWindow.of(today, periodMonths)
        val ymds = window.yearMonthParams()
        var apiCalls = 0
        var lastError: String? = null
        val records = ArrayList<TradeRecord>()

        for (region in regions) {
            for (ym in ymds) {
                apiCalls++
                val page = trades.month(region, ym)
                if (page == null) {
                    lastError = lastError ?: "실거래가 조회 실패 ($region $ym)"
                    continue
                }
                records.addAll(page.map { withRegion(it, region) })
            }
        }
        if (records.isEmpty() && lastError != null) {
            return ScanResult(emptyList(), emptyList(), lastError, false, regions.size, 0, apiCalls)
        }

        val inWindow = DealAnalyzer.withinWindow(records, window)
        // v1.6 → v1.8 — 직거래·25% 이상 이상치를 몇 건 뺐는지 폰 결과줄에 알려 준다
        val filterNote = DealAnalyzer.filterStats(inWindow).note()
        val groups = DealAnalyzer.select(DealAnalyzer.group(inWindow), band)
            .sortedByDescending { g -> g.sortedDesc.firstOrNull()?.dealDate ?: LocalDate.MIN }

        val quoteMode = blogs.available
        val quoteCandidates = ArrayList<DealCandidate>()
        // v1.12 → v1.13 — 어떤 글이 왜 빠졌는지 결과줄에 한 줄로 알려 주기 위한 카운터
        var unverifiedRejected = 0
        var listRejected = 0
        var strictRejected = 0
        if (quoteMode) {
            for (group in groups.take(maxGroups)) {
                apiCalls++
                val pyeong = group.areaInfo.pyeong.roundToInt()
                val quote = quoteQuery(group)
                var raw = blogs.blog(quote, 10)
                // v1.10 — 최근 30일 이내 실제 매물 글만 호가 대상으로 본다
                //   (오래된 글·"체감 유동성" 같은 칼럼·홍보글의 숫자를 호가로 읽지 않는다)
                var listings = NaverBlogParser.listingSnippets(raw, today)
                // v1.12 → v1.13 — 중개소가 쓴 단일 매매 글, 또는 당근부동산·직거래 단일 매매 글
                var single = listings.filter { AgencyListingFilter.isSingleSalePost(it, group.aptName) }
                if (single.isEmpty()) {
                    // v1.13 — 블로그 글만으로 후보가 없을 때 **카카오 웹 문서 검색**으로 보완한다
                    //   (티스토리·카카오 카페·중개소 홈페이지·당근부동산 등 온라인 플랫폼 글)
                    apiCalls++
                    val web = blogs.web(quote, 10)
                    if (web.isNotEmpty()) {
                        raw = (raw + web).distinctBy { dedupKey(it) }
                        listings = NaverBlogParser.listingSnippets(raw, today)
                        single = listings.filter { AgencyListingFilter.isSingleSalePost(it, group.aptName) }
                    }
                }
                if (single.isEmpty()) {
                    // 첫 검색에 단일 매물 글이 없으면 `매매 공인중개사` 를 붙여 한 번 더 찾아본다
                    apiCalls++
                    val extra = blogs.blog(agencyQuery(group), 10)
                    if (extra.isNotEmpty()) {
                        raw = (raw + extra).distinctBy { dedupKey(it) }
                        listings = NaverBlogParser.listingSnippets(raw, today)
                        single = listings.filter { AgencyListingFilter.isSingleSalePost(it, group.aptName) }
                    }
                }
                if (single.isEmpty()) {
                    // v1.13 — 같은 검색어로 웹 문서도 한 번 더 본다 (`매매 공인중개사` 웹 글)
                    apiCalls++
                    val extraWeb = blogs.web(agencyQuery(group), 10)
                    if (extraWeb.isNotEmpty()) {
                        raw = (raw + extraWeb).distinctBy { dedupKey(it) }
                        listings = NaverBlogParser.listingSnippets(raw, today)
                        single = listings.filter { AgencyListingFilter.isSingleSalePost(it, group.aptName) }
                    }
                }
                for (listing in listings) {
                    val reason = AgencyListingFilter.checkSingleSalePost(listing, group.aptName) ?: continue
                    when (reason) {
                        AgencyListingFilter.Reason.HISTORY,
                        AgencyListingFilter.Reason.URGENT_BAIT,
                        AgencyListingFilter.Reason.MANY_COMPLEXES,
                        AgencyListingFilter.Reason.MANY_PRICES -> listRejected++
                        else -> unverifiedRejected++
                    }
                }
                // 이 평형을 말한 글의 호가만 쓴다 — 다른 평형 급매 글은 후보에서 뺀다
                val priceSources = NaverBlogParser.priceSources(single, group.excluUseAr, pyeong) ?: emptyList()
                val benchmark = DealAnalyzer.benchmark(group.records) ?: continue
                if (benchmark.priceWon <= 0L) continue
                // v1.7 → v1.8 — 기준가 대비 25% 이상 낮은 호가는 다른 단지·전세·오타로 보고 버린다.
                //        (10억 단지에 3억 매물 → 호가에서 제외, 정상 3~24% 급매만 남긴다)
                val sanePrices = priceSources.filter { isPlausibleAsking(it.priceWon, benchmark.priceWon) }
                // v1.12 — 금액 문맥(매매/급매 vs 실거래/시세)을 확인한다.
                //   10% 이상 급매는 2차 정밀 검증까지 통과해야 최종 후보가 된다.
                val best = sanePrices.sortedBy { it.priceWon }.firstNotNullOfOrNull { source ->
                    val pct = (benchmark.priceWon - source.priceWon).toDouble() /
                        benchmark.priceWon.toDouble() * 100.0
                    //   v1.12 — 급매·급급매가 붙은 글도 낙시성 글일 수 있어 equally 2차 정밀 검증을 받는다
                    val strict = pct >= AgencyListingFilter.STRICT_DISCOUNT_PCT ||
                        AgencyListingFilter.hasUrgentKeyword(source.snippet.text)
                    val verdict = AgencyListingFilter.verifyPrice(
                        snippet = source.snippet,
                        aptName = group.aptName,
                        excluUseAr = group.excluUseAr,
                        pyeong = pyeong,
                        askingWon = source.priceWon,
                        strict = strict
                    )
                    if (!verdict.ok) {
                        if (strict) strictRejected++
                        null
                    } else {
                        source to verdict
                    }
                } ?: continue
                val asked = best.first.priceWon
                val candidate = DealAnalyzer.candidate(group, asked, thresholdPct) ?: continue
                if (candidate.bargain.diffPct >= DealAnalyzer.MAX_ABNORMAL_DROP_PCT) continue
                if (!candidate.bargain.isBargain) continue

                var review = ""
                var reviewDetail = ""
                val sourceUrl = best.first.snippet.link
                var blogLink = sourceUrl.ifBlank { DealLinks.naverBlog(group.aptName, "급매", group.location) }
                if (fetchReviews) {
                    apiCalls++
                    val reviewSnippets = blogs.blog(reviewQuery(group), 5)
                    review = NaverBlogParser.pickReviewLine(reviewSnippets, group.aptName)
                    reviewDetail = NaverBlogParser.reviewDetail(reviewSnippets, group.aptName)
                    if (reviewSnippets.firstOrNull()?.link?.isNotEmpty() == true) {
                        blogLink = reviewSnippets.first().link
                    }
                }
                quoteCandidates.add(
                    candidate.copy(
                        review = review,
                        reviewDetail = reviewDetail,
                        blogLink = blogLink,
                        sourceUrl = sourceUrl,
                        sourceDate = sourceDateText(best.first.snippet.postDate),
                        agency = best.second.agency,
                        platform = best.second.platform
                    )
                )
                if (quoteCandidates.size >= maxCandidates) break
            }
        }

        // 실거래 급락 — **옵션을 켰을 때만** 급매 후보 뒤에 붙인다 (기본 꺼짐·v1.9)
        val dropFindings = if (includeTradeDrops) {
            DealDropDetector.detect(
                records = inWindow,
                window = window,
                thresholdPct = thresholdPct,
                band = band,
                recentMonths = dropRecentMonths,
                maxResults = maxCandidates
            )
        } else {
            emptyList()
        }
        val takenKeys = quoteCandidates.map { candidateKey(it) }.toSet()
        val dropCandidates = dropFindings
            .filter { candidateKey(it.toCandidate()) !in takenKeys }
            .map { it.toCandidate().copy(blogLink = DealLinks.naverBlog(it.group.aptName, "급매", it.group.location)) }
            .take(maxCandidates)

        val merged = (quoteCandidates.sortedByDescending { it.bargain.diffPct } + dropCandidates)
            .distinctBy { candidateKey(it) }
            .take(maxCandidates)
            .map { withLocation(it, regions) }
        val alerts = merged.map { DealAlert.fromCandidate(it) }
        val needsQuoteKey = !quoteMode && !includeTradeDrops
        val note = agencyNote(unverifiedRejected, listRejected, strictRejected)
        val message = buildMessage(
            merged, groups.size, thresholdPct, quoteMode, dropRecentMonths, includeTradeDrops, note
        )
        return ScanResult(
            candidates = merged,
            alerts = alerts,
            message = message,
            ok = true,
            scannedRegions = regions.size,
            scannedGroups = groups.size,
            apiCalls = apiCalls,
            quoteCount = merged.count { it.mode == DealMode.QUOTE },
            dropCount = merged.count { it.mode == DealMode.TRADE_DROP },
            quoteMode = quoteMode,
            filterNote = filterNote,
            needsQuoteKey = needsQuoteKey
        )
    }

    /**
     * v1.7 — 후보 중복 판정 키에 **위치**를 넣는다.
     * 같은 이름·같은 평형이라도 동이 다르면 다른 단지라서, 하나가 다른 하나를 지우면 안 된다.
     */
    private fun candidateKey(c: DealCandidate): String =
        "${c.location}|${c.aptName}|${c.areaInfo.typeLabel}"

    /** 이 호가가 기준가 대비 이상하게 낮지 않은가 — 25% 이상 낙폭은 전세·오타·다른 단지로 본다. (v1.7 → v1.8 25%) */
    private fun isPlausibleAsking(askingWon: Long, benchmarkWon: Long): Boolean {
        if (benchmarkWon <= 0L || askingWon <= 0L) return false
        val dropPct = (benchmarkWon - askingWon).toDouble() / benchmarkWon.toDouble() * 100.0
        return dropPct < DealAnalyzer.MAX_ABNORMAL_DROP_PCT
    }

    /** 같은 글을 블로그·웹 검색에서 두 번 받았을 때 한 번만 남기기 위한 키 (v1.13) */
    private fun dedupKey(s: BlogSnippet): String = s.link.ifBlank { s.title + "|" + s.blogger }

    /** 글 작성일 `YYYYMMDD` → 카드에 보이는 `YYYY.MM.DD`. 형식이 다르면 빈 문자열. (v1.10) */
    private fun sourceDateText(raw: String): String =
        NaverBlogParser.parsePostDate(raw)?.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")).orEmpty()

    /**
     * v1.12 — 첫 검색(‘법정동 단지명 급매’)에 중개소 글이 없을 때만 쓰는 **두 번째 검색어**
     * `법정동 단지명 매매 공인중개사` — 중개소가 쓴 단일 매매 글을 더 잘 걸리게 한다.
     */
    private fun agencyQuery(group: com.balni.aptdeal.shared.calc.ComplexGroup): String =
        listOf(group.umdNm.trim(), group.aptName.trim(), "매매", "공인중개사").filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * 급매 글 검색어 — `법정동 단지명 급매 부동산` (동을 모르면 단지명만).
     * v1.7 `법정동 단지명 급매` → v1.13 `부동산`을 붙여 중개소 네이버 블로그·웹 매물이 상위에 잡히게 한다
     * (경매·시세 뉴스·재테크 글이 상위 10건을 채우던 문제를 줄인다).
     */
    private fun quoteQuery(group: com.balni.aptdeal.shared.calc.ComplexGroup): String =
        listOf(group.umdNm.trim(), group.aptName.trim(), "급매", "부동산").filter { it.isNotEmpty() }.joinToString(" ")

    /** 실거주 후기 검색어 — `법정동 단지명 실거주 후기`. (v1.7) */
    private fun reviewQuery(group: com.balni.aptdeal.shared.calc.ComplexGroup): String =
        listOf(group.umdNm.trim(), group.aptName.trim(), "실거주 후기").filter { it.isNotEmpty() }.joinToString(" ")

    /**
     * v1.5 — 실거래 응답에는 시·구가 없고 법정동(`umdNm`)만 있다.
     * 어느 지역(법정동코드)으로 조회했는지를 거래에 붙여 두어야 카드·HUD 에 `인천 서해구 청라동` 을 보여 줄 수 있다.
     * 테스트·캐시처럼 이미 붙은 값이 있으면 건드리지 않는다.
     */
    private fun withRegion(record: TradeRecord, region: Region): TradeRecord =
        if (record.regionName.isNotBlank()) record else record.copy(regionName = region.fullName)

    /**
     * v1.6 — 후보의 위치가 비어 있으면 카드 맨 윗줄 배지가 사라진다.
     * 묶음 정보로 채우고, 그것도 없으면(지역을 하나만 골랐을 때) 고른 지역 이름으로 채운다.
     */
    private fun withLocation(candidate: DealCandidate, regions: List<Region>): DealCandidate {
        if (candidate.location.isNotBlank()) return candidate
        val umdNm = candidate.recentTrades.firstOrNull { it.umdNm.isNotBlank() }?.umdNm.orEmpty()
        val regionName = regions.singleOrNull()?.fullName.orEmpty()
        val fallback = com.balni.aptdeal.shared.model.DealLocation.format(regionName, umdNm)
        return if (fallback.isBlank()) candidate else candidate.copy(location = fallback)
    }

    private fun buildMessage(
        candidates: List<DealCandidate>,
        groupCount: Int,
        thresholdPct: Double,
        quoteMode: Boolean,
        recentMonths: Int,
        dropsEnabled: Boolean,
        note: String = ""
    ): String {
        val quotes = candidates.count { it.mode == DealMode.QUOTE }
        val drops = candidates.count { it.mode == DealMode.TRADE_DROP }
        val tail = if (note.isBlank()) "" else " · $note"
        return when {
            // v1.9 — 검색 키가 없으면 급매물 대신 키 입력 안내만 보여 준다
            !quoteMode && !dropsEnabled ->
                "${DealScanner.QUOTE_KEY_GUIDE} · 단지 ${groupCount}곳 실거래가 확인"
            quotes > 0 && drops > 0 -> "급매 후보 ${quotes}건 · 실거래 급락 ${drops}건 · 단지 ${groupCount}곳 확인$tail"
            quotes > 0 -> "급매 후보 ${quotes}건 · 단지 ${groupCount}곳 확인$tail"
            drops > 0 -> "실거래 급락 ${drops}건 · 단지 ${groupCount}곳 확인 (최근 ${recentMonths}개월 vs 직전 평균)$tail"
            groupCount == 0 -> "조건에 맞는 단지를 찾지 못했습니다 (지역·기간·평형을 넓혀 보세요)"
            !quoteMode -> "단지 ${groupCount}곳을 확인했지만 직전 평균보다 ${pctText(thresholdPct)}% 이상 낮은 실거래가 없습니다$tail"
            // v1.12 → v1.13 — 중개소·직거래 글만 보다 보니 아예 글이 없는 경우를 따로 알려 준다
            note.contains("단일 매물 글 아님") || note.contains("정밀검증") || note.contains("모음") ->
                "단지 ${groupCount}곳을 확인했지만 공인중개사·직거래 단일 매매 글이 없습니다$tail"
            else -> "단지 ${groupCount}곳을 확인했지만 기준(${pctText(thresholdPct)}%)보다 낮은 블로그·웹 급매물이 없습니다"
        }
    }

    /**
     * v1.12 → v1.13 — 어떤 글이 왜 빠졌는지 한 줄로. 뺐 것이 없으면 빈 문자열.
     *   · 단일 매물 글 아님 N건 — 중개소·당근·직거래 단일 매매 글 요건을 못 채운 글
     *   · 실거래·급매 모음 글 N건 — 과거 실거래가 정리·여러 단지 모음·경매·재테크 글
     *   · 10% 이상·급매 키워드 정밀검증 N건 — 10% 넘는 급매이거나 급매·급급매 낱말이 붙은 글인데 2차 검증을 통과하지 못한 글
     */
    private fun agencyNote(unverifiedRejected: Int, listRejected: Int, strictRejected: Int): String {
        val parts = ArrayList<String>()
        if (unverifiedRejected > 0) parts.add("단일 매물 글 아님 ${unverifiedRejected}건 제외")
        if (listRejected > 0) parts.add("실거래·급매 모음 글 ${listRejected}건 제외")
        if (strictRejected > 0) parts.add("10% 이상·급매 키워드 정밀검증 ${strictRejected}건 제외")
        return parts.joinToString("·")
    }

    private fun pctText(pct: Double): String =
        if (pct == pct.toLong().toDouble()) pct.toLong().toString() else pct.toString()

    /**
     * 사용자가 직접 넣은 매물가를 실거래가와 비교한다 (단지명 부분일치 + 전용면적 가장 가까운 타입).
     */
    fun compareManual(
        regions: List<Region>,
        periodMonths: Int,
        complexName: String,
        excluUseAr: Double,
        askingWon: Long,
        thresholdPct: Double
    ): ManualCompare {
        if (regions.isEmpty()) return ManualCompare(null, "지역을 하나 이상 선택하세요")
        if (complexName.isBlank()) return ManualCompare(null, "단지명을 입력하세요")
        if (askingWon <= 0L) return ManualCompare(null, "매물 호가를 입력하세요(만원 단위)")
        val window = TradeWindow.of(today, periodMonths)
        val records = ArrayList<TradeRecord>()
        var failed = 0
        for (region in regions) {
            for (ym in window.yearMonthParams()) {
                val page = trades.month(region, ym)
                if (page == null) failed++ else records.addAll(page.map { withRegion(it, region) })
            }
        }
        if (records.isEmpty()) return ManualCompare(null, "실거래가를 받지 못했습니다 (API 키·지역 확인)")
        val groups = DealAnalyzer.group(DealAnalyzer.withinWindow(records, window))
            .filter { it.aptName.contains(complexName.trim(), ignoreCase = true) }
        if (groups.isEmpty()) {
            return ManualCompare(null, "'$complexName' 실거래가가 없습니다 (기간을 늘리거나 단지명을 확인하세요)")
        }
        val best = groups.minByOrNull { kotlin.math.abs(it.excluUseAr - excluUseAr) }!!
        val candidate = DealAnalyzer.candidate(best, askingWon, thresholdPct)
            ?: return ManualCompare(null, "기준 실거래가를 계산할 거래가 없습니다")
        return ManualCompare(withLocation(candidate, regions), null)
    }
}

data class ManualCompare(val candidate: DealCandidate?, val error: String?)

/**
 * 실제 공식 API 를 쓰는 소스. 스캔 도중 한 달이 실패해도 전체를 멈추지 않고 계속 모은다.
 * 상세 자료가 0건이면 [MolitTradeClient] 가 일반 실거래가 API 로 자동 fallback 한다.
 */
class ApiTradeSource(
    private val client: MolitTradeClient
) : TradeSource {
    constructor(serviceKey: String) : this(MolitTradeClient(serviceKey))

    var lastNote: String? = null
        private set

    override fun month(region: Region, yyyymm: String): List<TradeRecord>? {
        val data = client.month(region.lawdCd, yyyymm)
        data.note?.let { lastNote = it }
        // 응답이 정상이면 0건이어도 빈 목록 — 조회 실패(null)와 구분한다
        return if (data.ok || data.records.isNotEmpty()) data.records else null
    }
}

/** 네이버 블로그·이미지 검색 */
class ApiBlogSource(
    private val clientId: String,
    private val clientSecret: String
) : BlogSource {
    override fun blog(query: String, display: Int): List<BlogSnippet> {
        val body = ApiClients.fetchNaverBlog(clientId, clientSecret, query, display).getOrNull() ?: return emptyList()
        return NaverBlogParser.parseItems(body)
    }

    override fun image(query: String): String {
        val body = ApiClients.fetchNaverImage(clientId, clientSecret, query).getOrNull() ?: return ""
        return NaverBlogParser.firstImageLink(body)
    }

    override val available: Boolean get() = true
}

/**
 * v1.3 — 카카오/다음 블로그·웹 검색 (공식 API, REST API 키).
 * 블로그 결과가 비면 웹 문서 검색으로 한 번 더 보완한다.
 */
class ApiKakaoBlogSource(
    private val restKey: String,
    private val useWebFallback: Boolean = true
) : BlogSource {
    override fun blog(query: String, display: Int): List<BlogSnippet> {
        val body = ApiClients.fetchKakaoBlog(restKey, query, display).getOrNull() ?: return emptyList()
        val docs = KakaoSearchParser.parseBlog(body)
        if (docs.isNotEmpty() || !useWebFallback) return docs
        val web = ApiClients.fetchKakaoWeb(restKey, query, 5).getOrNull() ?: return emptyList()
        return KakaoSearchParser.parseWeb(web)
    }

    /** v1.13 — 카카오 **웹 문서 검색** 결과. 티스토리·카페·중개소 홈페이지·당근부동산 글을 보완한다. */
    override fun web(query: String, display: Int): List<BlogSnippet> {
        val body = ApiClients.fetchKakaoWeb(restKey, query, display).getOrNull() ?: return emptyList()
        return KakaoSearchParser.parseWeb(body)
    }

    /** 카카오 이미지 검색은 별도 사용 설정이 필요해 평면도는 네이버 키가 있을 때만 쓴다. */
    override fun image(query: String): String = ""

    override val available: Boolean get() = true
}
