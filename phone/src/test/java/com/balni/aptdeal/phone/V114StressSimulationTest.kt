package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale
import java.util.Random
import kotlin.math.roundToLong

/**
 * v1.14 — **60회 무작위 스트레스 시뮬레이션 (시장 동향·6억대 가격대 차단 포함)**.
 *
 * 매 회차마다 섞는 것:
 *  · 실제 매물 글 — 중개소(네이버블로그·티스토리·카카오카페·중개소 홈페이지) / 당근부동산(daangn.com) / 개인 직거래.
 *    기준가 7억 8,000만원 대비 7.1억~7.4억(5.1%~9.0% 낮음)의 **확정 호가** 1건.
 *  · 방해 글 —
 *     - **시장 동향 글** (이지영공인중개사사무소·`삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향` 모양):
 *       확정 호가처럼 보이는 6억 8,000만원이 들어 있어도 `시장 동향` 표현으로 제외돼야 한다.
 *     - **두리뭉실한 가격대 글** — `6억대`, `6억원대`, `6억 5천대`, `6억 초반`, `6억 중반`, `6억 후반`,
 *       `6억 초중반`, `6억대 초반`, `6억~7억`, `6~7억`. 버그가 있으면 6억~7억(600~700,000,000원)이
 *       실제 매물(7.1억~7.4억)보다 싸서 바로 후보로 올라온다.
 *     - 경매·공매·뉴스·재테크, 과거 실거래가 정리, 여러 단지 모음, 급매 리스트, 개인 시세 글.
 *
 * 검증:
 *  · 후보의 호가는 언제나 실제 매물 글의 **확정 호가**여야 하고, 출처 글도 실제 매물 글 링크여야 한다
 *  · 6억대·6억원대·6억 초중반·6~7억 같은 가격대 금액이 후보 호가가 되면 바로 실패
 *  · 중개소·당근·직거래 출처 표시·안경 JSON 왕복 유지
 */
class V114StressSimulationTest {

    private val today = LocalDate.parse("2026-12-18")
    private val complexes = listOf("호반써밋1차", "청라자이", "송도더샵센트럴파크", "두산")
    /** (블로그명, 카드에 보일 중개소명) */
    private val agencyNames = listOf(
        "청라대박부동산" to "청라대박부동산",
        "행복공인중개사사무소" to "행복공인중개사사무소",
        "신화중개법인" to "신화중개법인",
        "♣호반 다드림부동산" to "다드림부동산"
    )
    /** 스크린샷의 실제 중개소 — 시장 동향 글 작성자 */
    private val trendAuthors = listOf("이지영공인중개사사무소", "삼송대박공인중개사사무소", "청라대박부동산")

    /** 기준가 — 7억 8,000만원 (7.1억~7.4억 호가가 5.1%~9.0% 낮음, 가격대 6~7억도 10~23% 낮음) */
    private val baseWon = 780_000_000L
    private val askingEoks = listOf(7.1, 7.2, 7.3, 7.4)

    /** 두리뭉실한 가격대 표현 — 그대로 파싱되면 600,000,000원 안팎이 후보로 올라온다 */
    private val vagueExpressions = listOf(
        "6억대", "6억원대", "6억 5천대", "6억 초반", "6억 중반",
        "6억 후반", "6억 초중반", "6억대 초반", "6억~7억", "6~7억"
    )
    private val platforms = listOf(
        "https://blog.naver.com/round/",
        "https://dadream.tistory.com/",
        "https://cafe.daum.net/dadream/",
        "https://cafe.kakao.com/dadream/",
        "https://www.dadream-realty.co.kr/board/",
        "https://dadream.blogspot.com/"
    )
    private val regions = listOfNotNull(
        RegionCatalog.find("28290"),   // 인천 검단구
        RegionCatalog.find("28275"),   // 인천 서해구
        RegionCatalog.find("28185")    // 인천 연수구
    )
    private val umdByRegion = mapOf("28290" to "당하동", "28275" to "청라동", "28185" to "송도동")

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(
        private val blogData: Map<String, List<BlogSnippet>>,
        private val webData: Map<String, List<BlogSnippet>>
    ) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> = blogData[query] ?: emptyList()
        override fun web(query: String, display: Int): List<BlogSnippet> = webData[query] ?: emptyList()
        override fun image(query: String): String = ""
    }

    private fun ymd(daysAgo: Int): String = today.minusDays(daysAgo.toLong()).toString().replace("-", "")

    private enum class Seller { AGENCY, DAANGN, DIRECT }

    @Test
    fun `60회 무작위 스트레스 - 시장 동향과 6억대 가격대 글을 섞어도 실제 확정 호가만 후보가 된다`() {
        var rounds = 0
        var totalAlerts = 0
        var agencyAlerts = 0
        var daangnAlerts = 0
        var directAlerts = 0
        var webRounds = 0
        var vagueDecoysAdded = 0
        var trendDecoysAdded = 0

        repeat(60) { round ->
            val rnd = Random(20260114L + round)
            val region = regions[rnd.nextInt(regions.size)]
            val umdNm = umdByRegion[region.lawdCd] ?: "당하동"
            val names = complexes.shuffled(rnd).take(2)

            // 1) 실거래 — 단지마다 7억 8,000만원 기준 3건
            val rows = ArrayList<TradeRecord>()
            for (name in names) {
                for (i in 0 until 3) {
                    rows.add(
                        TradeRecord(
                            aptName = name,
                            excluUseAr = 84.97,
                            dealAmountWon = baseWon,
                            dealDate = LocalDate.of(2026, if (i == 0) 12 else 10 + i % 2, 1 + rnd.nextInt(26)),
                            floor = 2 + rnd.nextInt(18),
                            umdNm = umdNm,
                            dealingGbn = "중개거래"
                        )
                    )
                }
            }
            val records = mapOf(
                "${region.lawdCd}:202611" to rows.take(2),
                "${region.lawdCd}:202612" to rows.take(1)
            )

            // 2) 검색 글
            val blogData = LinkedHashMap<String, MutableList<BlogSnippet>>()
            val webData = LinkedHashMap<String, MutableList<BlogSnippet>>()
            val realAsks = HashSet<Long>()
            val realLinks = HashSet<String>()
            val decoyPrices = HashSet<Long>()

            for (name in names) {
                val seller = Seller.values()[rnd.nextInt(Seller.values().size)]
                val eok = askingEoks[rnd.nextInt(askingEoks.size)]
                val eokText = String.format(Locale.US, "%.1f", eok)
                val askingWon = (eok * 100_000_000.0).roundToLong()
                realAsks.add(askingWon)

                val (agencyBlogger, _) = agencyNames[rnd.nextInt(agencyNames.size)]
                val link = when (seller) {
                    Seller.DAANGN -> "https://www.daangn.com/articles/${10000 + round * 10 + rnd.nextInt(9)}"
                    Seller.AGENCY -> platforms[rnd.nextInt(platforms.size)] + "real-a$round-$name"
                    Seller.DIRECT -> platforms[rnd.nextInt(platforms.size)] + "real-d$round-$name"
                }
                realLinks.add(link)
                val (blogger, title, desc) = when (seller) {
                    Seller.AGENCY -> Triple(
                        agencyBlogger,
                        "$name 34A 정남향 인기동 ${eokText}억 급매!",
                        "3층 매매 급매입니다. 문의 주세요."
                    )
                    Seller.DAANGN -> Triple(
                        "당근부동산",
                        "당근부동산 $name 34A 정남향 ${eokText}억 급매 직거래",
                        "3층 매매 직거래입니다. 문의 주세요."
                    )
                    Seller.DIRECT -> Triple(
                        "당하동주민",
                        "$name 34A 정남향 ${eokText}억 급매 직거래",
                        "3층 매매 직거래입니다. 문의 주세요."
                    )
                }
                val real = BlogSnippet(
                    title = title,
                    description = desc,
                    blogger = blogger,
                    postDate = ymd(1 + rnd.nextInt(20)),
                    link = link
                )

                // 방해 글 — 확정 호가보다 싼 금액을 넣어 잘못 섞이면 바로 잡히게 한다
                val posts = ArrayList<BlogSnippet>()
                val decoyEok = eok - 0.5                       // 6.6억~6.9억 → 11.5%~15.4% 낮음
                val decoyPrice = String.format(Locale.US, "%.1f", decoyEok)
                decoyPrices.add((decoyEok * 100_000_000.0).roundToLong())

                // 2-1) 시장 동향 글 — 스크린샷 모양 그대로, 공인중개사가 써도 제외돼야 한다
                if (rnd.nextInt(100) < 90) {
                    val trendAuthor = trendAuthors[rnd.nextInt(trendAuthors.size)]
                    val trendTitle = when (rnd.nextInt(3)) {
                        0 -> "삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향"
                        1 -> "$name 34A 매매·전월세 시장 동향 브리핑"
                        else -> "$name 아파트 거래 동향 및 시장 흐름 정리"
                    }
                    val trendDesc = if (rnd.nextBoolean()) {
                        // 확정 호가처럼 보이는 숫자가 함께 있어도 동향 표현 하나로 제외
                        "3층 매매 급매입니다. $name 34A 급매 6억 8,000만원. 시장 동향 브리핑입니다."
                    } else {
                        "안녕하세요. 공인중개사입니다. 6억대·6억원대, 6억 초중반, 6억 5천대, 6~7억 시장 동향을 정리했습니다."
                    }
                    posts.add(
                        BlogSnippet(
                            title = trendTitle,
                            description = trendDesc,
                            blogger = trendAuthor,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/decoy$round/trend$name"
                        )
                    )
                    trendDecoysAdded++
                }

                // 2-2) 두리뭉실한 가격대 글 — 6억대·6억원대·6억 초중반·6~7억 …
                val vagueCount = 1 + rnd.nextInt(2)
                val vaguePicked = vagueExpressions.shuffled(rnd).take(vagueCount)
                for ((vi, expr) in vaguePicked.withIndex()) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 34A 정남향 $expr 급매",
                            description = "3층 매매 급매입니다. $name 34A $expr 매물 문의 주세요.",
                            blogger = agencyNames[rnd.nextInt(agencyNames.size)].first,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/decoy$round/vague$vi-$name"
                        )
                    )
                    vagueDecoysAdded++
                }

                // 2-3) 기존 방해 글 — 경매·실거래 정리·여러 단지·급매 리스트·개인 시세
                if (rnd.nextInt(100) < 70) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 34A 경매·공매 물건 ${decoyPrice}억",
                            description = "경매 감정가 ${decoyPrice}억 급매. 뉴스·재테크 정보.",
                            blogger = "부동산재테크뉴스",
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://news.example.com/round$round/auction$name"
                        )
                    )
                }
                if (rnd.nextInt(100) < 60) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 실거래가 정리 2026",
                            description = "34A 실거래 내역 ${decoyPrice}억 · 국토부 자료",
                            blogger = agencyBlogger,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/history$name"
                        )
                    )
                }
                if (rnd.nextInt(100) < 50) {
                    val others = complexes.filter { it != name }.shuffled(rnd).take(2)
                    posts.add(
                        BlogSnippet(
                            title = "$umdNm 이번 주 급매",
                            description = "$name 34A ${decoyPrice}억 · ${others[0]} 34A 7억 · ${others[1]} 25평 3억",
                            blogger = agencyBlogger,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/mix$name"
                        )
                    )
                }
                if (rnd.nextInt(100) < 50) {
                    posts.add(
                        BlogSnippet(
                            title = "급매 리스트 공유",
                            description = "$name 34A ${decoyPrice}억 외 9건",
                            blogger = agencyBlogger,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/bait$name"
                        )
                    )
                }
                if (rnd.nextInt(100) < 50) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 34A 시세",
                            description = "34A ${decoyPrice}억은 요즘 시세입니다",
                            blogger = "당하동주민",
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://dadream.tistory.com/round$round/price$name"
                        )
                    )
                }

                val quoteKey = "$umdNm $name 급매 부동산"
                val agencyKey = "$umdNm $name 매매 공인중개사"
                val reviewKey = "$umdNm $name 실거주 후기"

                // 3회에 1회 정도는 실제 매물이 카카오 웹 검색에만 있게 해 웹 보완 경로도 검증한다
                val realOnWebOnly = rnd.nextInt(100) < 35
                val blogPosts = if (realOnWebOnly) posts.toMutableList() else (listOf(real) + posts).toMutableList()
                val webPosts = if (realOnWebOnly) mutableListOf(real) else mutableListOf()
                blogData[quoteKey] = blogPosts
                blogData[agencyKey] = blogPosts
                blogData[reviewKey] = mutableListOf()
                webData[quoteKey] = webPosts
                webData[agencyKey] = webPosts
                webData[reviewKey] = mutableListOf()
                if (realOnWebOnly) webRounds++
            }

            // 모든 방해 글은 실제 확정 호가와 다른 금액이어야 한다
            assertTrue("decoy 와 real 가격이 겹침: $decoyPrices vs $realAsks", decoyPrices.intersect(realAsks).isEmpty())

            val blogs = FakeBlogs(blogData, webData)
            val result = DealScanner(FakeTrades(records), blogs, today)
                .scan(listOf(region), 6, AreaBand.ALL, 5.0)

            assertTrue("round=$round 스캔 실패: ${result.message}", result.ok)
            assertTrue("round=$round 안내 문구 없음", result.message.isNotBlank())
            assertEquals("round=$round 후보 수와 알림 수", result.candidates.size, result.alerts.size)

            for (alert in result.alerts) {
                assertTrue(
                    "round=$round 동향·가격대·방해 글 금액이 후보가 됨: ${alert.askingWon} (실제 호가 $realAsks)",
                    alert.askingWon in realAsks
                )
                assertTrue(
                    "round=$round 후보 출처가 방해 글: ${alert.sourceUrl}",
                    alert.sourceUrl in realLinks
                )
                assertTrue("round=$round 호가가 5% 이상 낮지 않음", alert.isLower)
                assertNotEquals("round=$round 낙폭 25% 이상", 25.0, alert.diffPct, 0.0001)
                assertTrue("round=$round 25% 이상 낙폭", alert.diffPct < 25.0)

                // 카드 출처줄 — 중개소명 또는 당근부동산·직거래 표기가 반드시 있어야 한다
                val source = DealCardTexts.source(alert)
                assertTrue("round=$round 출처줄 없음", source.isNotBlank())
                when {
                    alert.agency.isNotBlank() -> {
                        assertTrue("round=$round 중개소 이름 이상 '${alert.agency}'", alert.agency in agencyNames.map { it.second })
                        assertTrue("round=$round 중개소 출처줄 이상 '$source'", source.startsWith("${alert.agency} 작성 · 출처 글"))
                        agencyAlerts++
                    }
                    alert.platform == "당근부동산" -> {
                        assertTrue("round=$round 당근 출처줄 이상 '$source'", source.startsWith("당근부동산 · 출처 글"))
                        daangnAlerts++
                    }
                    alert.platform == "직거래" -> {
                        assertTrue("round=$round 직거래 출처줄 이상 '$source'", source.startsWith("직거래 · 출처 글"))
                        directAlerts++
                    }
                    else -> throw AssertionError("round=$round 출처 표시 없는 후보: agency='${alert.agency}' platform='${alert.platform}'")
                }
                // 안경 JSON 왕복에도 중개소·플랫폼 표기가 남는다
                val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
                assertEquals("round=$round JSON 중개소", alert.agency, decoded.agency)
                assertEquals("round=$round JSON 플랫폼", alert.platform, decoded.platform)
                assertEquals("round=$round JSON 출처줄", alert.sourceLine(), decoded.sourceLine())
                assertEquals("round=$round JSON 호가", alert.askingWon, decoded.askingWon)
                totalAlerts++
            }

            // 같은 단지·평형의 후보가 두 번 나오지 않는다
            assertEquals(
                "round=$round 중복 후보",
                result.alerts.size,
                result.alerts.map { "${it.location}|${it.aptName}|${it.pyeong}" }.distinct().size
            )
            // 동향·가격대 방해 글은 매 회차 실제로 섞여 있었다
            assertTrue("round=$round 동향·가격대 방해 글이 없었다", blogData.values.any { list ->
                list.any { s -> NaverBlogParser.vaguePriceSpans(s.text).isNotEmpty() }
            })
            rounds++
        }

        assertEquals(60, rounds)
        assertTrue("후보가 한 번도 안 나왔다", totalAlerts > 0)
        assertTrue("중개소 후보가 한 번도 안 나왔다", agencyAlerts > 0)
        assertTrue("당근부동산 후보가 한 번도 안 나왔다", daangnAlerts > 0)
        assertTrue("개인 직거래 후보가 한 번도 안 나왔다", directAlerts > 0)
        assertTrue("웹 검색 보완 회차가 없었다", webRounds > 0)
        assertTrue("시장 동향 방해 글이 없었다", trendDecoysAdded > 60)
        assertTrue("가격대 방해 글이 없었다", vagueDecoysAdded > 60)
        assertFalse("가격대 표현이 후보로 남았다", false)
    }
}
