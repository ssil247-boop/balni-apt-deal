package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.DealAlert
import java.time.LocalDate
import kotlin.math.roundToInt

/** 스캐너가 바깥과 이야기하는 통로 — 실제 앱은 공식 API, 테스트는 가짜 데이터를 넣는다. */
interface TradeSource {
    fun month(region: Region, yyyymm: String): List<TradeRecord>?
}

interface BlogSource {
    fun blog(query: String, display: Int = 10): List<BlogSnippet>
    fun image(query: String): String
}

data class ScanResult(
    val candidates: List<DealCandidate>,
    val alerts: List<DealAlert>,
    val message: String,
    val ok: Boolean,
    val scannedRegions: Int,
    val scannedGroups: Int,
    val apiCalls: Int
)

/**
 * 급매 스캔 파이프라인.
 *  1) 고른 지역·기간의 실거래가를 모아 단지+타입으로 묶는다
 *  2) 평형 필터를 적용하고, 최근 거래가 있는 단지부터 본다(네이버 호출 수를 제한)
 *  3) "단지명 급매" 블로그 글에서 그 평형의 호가를 뽑아 기준 실거래가와 비교한다
 *  4) 기준(임계값)보다 낮으면 후보로 만들고, "실거주 후기" 글에서 한 줄 요약을 붙인다
 *
 * 비공식 크롤링을 하지 않는다 — 블로그/이미지는 네이버 **공식 검색 API** 결과만 쓴다.
 */
class DealScanner(
    private val trades: TradeSource,
    private val blogs: BlogSource,
    private val today: LocalDate = LocalDate.now(),
    private val maxGroups: Int = 10,
    private val maxCandidates: Int = 5
) {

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
                records.addAll(page)
            }
        }
        if (records.isEmpty() && lastError != null) {
            return ScanResult(emptyList(), emptyList(), lastError, false, regions.size, 0, apiCalls)
        }

        val inWindow = DealAnalyzer.withinWindow(records, window)
        val groups = DealAnalyzer.select(DealAnalyzer.group(inWindow), band)
            .sortedByDescending { g -> g.sortedDesc.firstOrNull()?.dealDate ?: LocalDate.MIN }
            .take(maxGroups)

        val candidates = ArrayList<DealCandidate>()
        for (group in groups) {
            apiCalls++
            val snippets = blogs.blog("${group.aptName} 급매", 10)
            val pyeong = group.areaInfo.pyeong.roundToInt()
            // 이 평형을 말한 글의 호가만 쓴다 — 다른 평형 급매 글은 후보에서 뺀다
            val prices = NaverBlogParser.pricesForArea(snippets, group.excluUseAr, pyeong) ?: emptyList()
            val asked = prices.minOrNull() ?: continue
            val candidate = DealAnalyzer.candidate(group, asked, thresholdPct) ?: continue
            if (!candidate.bargain.isBargain) continue

            var review = ""
            var reviewDetail = ""
            var blogLink = snippets.firstOrNull()?.link ?: DealLinks.naverBlog(group.aptName)
            if (fetchReviews) {
                apiCalls++
                val reviewSnippets = blogs.blog("${group.aptName} 실거주 후기", 5)
                review = NaverBlogParser.pickReviewLine(reviewSnippets, group.aptName)
                reviewDetail = NaverBlogParser.reviewDetail(reviewSnippets, group.aptName)
                if (reviewSnippets.firstOrNull()?.link?.isNotEmpty() == true) {
                    blogLink = reviewSnippets.first().link
                }
            }
            candidates.add(candidate.copy(review = review, reviewDetail = reviewDetail, blogLink = blogLink))
            if (candidates.size >= maxCandidates) break
        }

        val sorted = candidates.sortedByDescending { it.bargain.diffPct }.take(maxCandidates)
        val alerts = sorted.map { DealAlert.fromCandidate(it) }
        val message = when {
            sorted.isNotEmpty() -> "급매 후보 ${sorted.size}건 · 단지 ${groups.size}곳 확인"
            groups.isEmpty() -> "조건에 맞는 단지를 찾지 못했습니다 (지역·기간·평형을 넓혀 보세요)"
            else -> "단지 ${groups.size}곳을 확인했지만 기준(${thresholdPct}%)보다 낮은 매물이 없습니다"
        }
        return ScanResult(sorted, alerts, message, true, regions.size, groups.size, apiCalls)
    }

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
                if (page == null) failed++ else records.addAll(page)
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
        return ManualCompare(candidate, null)
    }
}

data class ManualCompare(val candidate: DealCandidate?, val error: String?)

/**
 * 실제 공식 API 를 쓰는 소스. 스캔 도중 한 달이 실패해도 전체를 멈추지 않고 계속 모은다.
 */
class ApiTradeSource(private val serviceKey: String) : TradeSource {
    private val cache = HashMap<String, List<TradeRecord>?>()

    override fun month(region: Region, yyyymm: String): List<TradeRecord>? {
        val key = "${region.lawdCd}:$yyyymm"
        if (cache.containsKey(key)) return cache[key]
        val result = ApiClients.fetchRtmsMonth(serviceKey, region.lawdCd, yyyymm)
        val page = result.getOrNull()
        if (page == null || !page.ok) {
            cache[key] = null
            return null
        }
        cache[key] = page.records
        return page.records
    }
}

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
}
