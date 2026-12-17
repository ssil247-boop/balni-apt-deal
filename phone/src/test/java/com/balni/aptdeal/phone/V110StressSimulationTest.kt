package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

/**
 * v1.10 — **60회 무작위 스트레스 시뮬레이션**: 최근 글·매물 글 필터와 출처 링크가
 * 무작위 데이터에서도 무너지지 않는지 본다.
 *
 * 매 회차마다 섞는 글:
 *  · 최근 30일 이내 실제 매물 글 — 호가로 쓰여야 한다
 *  · 30일이 지난 "급매 3억" 글 — 호가로 쓰이면 안 된다
 *  · "체감 유동성" 홍보글의 2억 — 호가로 쓰이면 안 된다
 *  · 작성일 없는 매물 글 — 언제 쓴 글인지 알 수 없으므로 쓰이면 안 된다
 */
class V110StressSimulationTest {

    private val today = LocalDate.parse("2026-12-17")
    private val complexes = listOf("청라자이", "두산", "송도더샵", "수지래미안")

    private val regions = listOfNotNull(
        RegionCatalog.find("28275"),   // 인천 서해구
        RegionCatalog.find("28185"),   // 인천 연수구
        RegionCatalog.find("11680"),   // 서울 강남구
        RegionCatalog.find("41465")    // 경기 용인시 수지구
    )

    /** 실제 매물 글의 호가 범위(원) — 7억 5,000만 ~ 15억 */
    private val realMin = 750_000_000L
    private val realMax = 1_500_000_000L

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>>) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> = data[query] ?: emptyList()
        override fun image(query: String): String = ""
    }

    private fun ymd(daysAgo: Int): String = today.minusDays(daysAgo.toLong()).toString().replace("-", "")

    @Test
    fun `60회 무작위 스트레스 - 오래된 글과 홍보글은 호가로 쓰이지 않고 출처가 늘 붙는다`() {
        var rounds = 0
        var quoteRounds = 0
        var totalAlerts = 0

        repeat(60) { round ->
            val rnd = Random(20261217L + round)
            val region = regions[rnd.nextInt(regions.size)]
            val texts = LinkedHashMap<String, List<BlogSnippet>>()

            // 1) 실거래 — 단지 3곳, 최근 6개월에 3~4건씩, 기준가 9억~11억 근처
            val records = LinkedHashMap<String, List<TradeRecord>>()
            val perMonth = ArrayList<TradeRecord>()
            for ((index, name) in complexes.take(3).withIndex()) {
                val area = listOf(59.93, 84.97, 101.2)[index]
                repeat(4) { n ->
                    val base = 1_000_000_000L + rnd.nextInt(100_000_000)
                    val price = base - rnd.nextInt(40) * 1_000_000L
                    val day = 1 + rnd.nextInt(26)
                    val month = 10 + n % 3
                    perMonth.add(
                        TradeRecord(
                            aptName = name,
                            excluUseAr = area,
                            dealAmountWon = price,
                            dealDate = LocalDate.of(2026, month, day),
                            floor = 2 + rnd.nextInt(18),
                            umdNm = "청라동",
                            dealingGbn = "중개거래"
                        )
                    )
                }
            }
            records["${region.lawdCd}:202611"] = perMonth

            // 2) 검색 글 — 매물 / 오래된 글 / 홍보글 / 날짜 없는 글을 섞는다
            for (name in complexes.take(3)) {
                val posts = ArrayList<BlogSnippet>()
                val realCount = rnd.nextInt(4)
                repeat(realCount) { i ->
                    val manWon = 75_000L + rnd.nextInt(75_000)
                    posts.add(
                        BlogSnippet(
                            title = "$name 급매 ${manWon}만원",
                            description = "문의 환영합니다. ${if (rnd.nextBoolean()) "층 좋고 올수리 완료." else ""}",
                            blogger = "테스터",
                            postDate = ymd(rnd.nextInt(30)),
                            link = "https://blog.naver.com/round$round/$i"
                        )
                    )
                }
                if (rnd.nextInt(100) < 60) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 매물 2억원",
                            description = "빠르며 실거주·임대 모두에서 체감 유동성을 제공합니다",
                            blogger = "홍보",
                            postDate = ymd(rnd.nextInt(10)),
                            link = "https://blog.naver.com/round$round/promo"
                        )
                    )
                }
                if (rnd.nextInt(100) < 60) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 급매 3억원",
                            description = "문의 주세요",
                            blogger = "오래된글",
                            postDate = ymd(31 + rnd.nextInt(60)),
                            link = "https://blog.naver.com/round$round/old"
                        )
                    )
                }
                if (rnd.nextInt(100) < 40) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 급매 8억원",
                            description = "문의 주세요",
                            blogger = "날짜없음",
                            postDate = "",
                            link = "https://blog.naver.com/round$round/nodate"
                        )
                    )
                }
                texts["청라동 $name 급매"] = posts
                texts["청라동 $name 실거주 후기"] = listOf(
                    BlogSnippet(
                        title = "$name 실거주 후기",
                        description = "역 5분 조용합니다. 주차 넉넉해요.",
                        postDate = ymd(10 + rnd.nextInt(20)),
                        link = "https://blog.naver.com/round$round/review"
                    )
                )
            }

            val result = DealScanner(FakeTrades(records), FakeBlogs(texts), today)
                .scan(listOf(region), 6, AreaBand.ALL, 5.0)

            assertTrue("round=$round 스캔 실패: ${result.message}", result.ok)
            assertEquals("round=$round 후보 수와 알림 수", result.candidates.size, result.alerts.size)
            if (result.quoteCount > 0) quoteRounds++

            for (alert in result.alerts) {
                assertEquals("round=$round 호가 모드가 아님", DealMode.QUOTE, alert.mode)
                // 홍보글 2억·오래된 글 3억·날짜 없는 글 8억은 모두 걸러져야 한다
                assertTrue(
                    "round=$round 필터되지 않은 호가 ${alert.askingWon}",
                    alert.askingWon in realMin..realMax
                )
                assertTrue("round=$round 호가가 5% 이상 낮지 않음", alert.isLower)
                // 출처 — 최근 30일 이내 글의 주소·작성일이 반드시 붙는다
                assertTrue("round=$round 출처 링크 없음", alert.sourceUrl.startsWith("https://blog.naver.com/round$round/"))
                val sourceDate = NaverBlogParser.parsePostDate(alert.sourceDate.replace(".", ""))
                assertTrue("round=$round 출처 작성일 형식 오류 '${alert.sourceDate}'", sourceDate != null)
                assertTrue(
                    "round=$round 출처 작성일이 30일 밖 ${alert.sourceDate}",
                    NaverBlogParser.isRecentPost(alert.sourceDate.replace(".", ""), today)
                )
                // 안경 JSON 왕복에서도 출처가 유지된다
                val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
                assertEquals("round=$round JSON 출처", alert.sourceUrl, decoded.sourceUrl)
                assertEquals("round=$round JSON 작성일", alert.sourceDate, decoded.sourceDate)
                totalAlerts++
            }

            // 같은 단지·평형의 후보가 두 번 나오지 않는다
            assertEquals(
                "round=$round 중복 후보",
                result.alerts.size,
                result.alerts.map { "${it.location}|${it.aptName}|${it.pyeong}" }.distinct().size
            )
            rounds++
        }

        assertEquals(60, rounds)
        assertTrue("호가 후보가 한 번도 안 나왔다 — 테스트가 비어 있다", quoteRounds > 0)
        assertTrue("후보가 한 번도 안 나왔다", totalAlerts > 0)
    }
}
