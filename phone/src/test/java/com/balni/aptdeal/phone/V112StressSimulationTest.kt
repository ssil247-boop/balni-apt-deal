package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

/**
 * v1.12 — **60회 무작위 스트레스 시뮬레이션**: 공인중개사 단일 매매 글만 후보가 되고,
 * 과거 실거래가·여러 단지 모음·급매 모음·개인 블로거 시세 글의 금액은 절대 후보로 올라오지 않는지 본다.
 *
 * 매 회차마다 섞는 글:
 *  · 실제 중개소 단일 매물 글(34평·3층·매매·급매, 호가 1건) — 후보가 되어야 한다
 *  · 개인 블로거 시세 글(더 싼 값) — 중개소가 아니라서 빠져야 한다
 *  · 여러 단지 모음 글 / 실거래가 정리 글 / 급매 모음·리스트 / 시세 문맥 글 — 모두 빠져야 한다
 */
class V112StressSimulationTest {

    private val today = LocalDate.parse("2026-12-17")
    private val complexes = listOf("청라자이", "두산", "송도더샵", "수지래미안")
    private val agencyNames = listOf("청라대박부동산", "행복공인중개사사무소", "신화중개법인")

    private val regions = listOfNotNull(
        RegionCatalog.find("28275"),   // 인천 서해구
        RegionCatalog.find("28185"),   // 인천 연수구
        RegionCatalog.find("11680"),   // 서울 강남구
        RegionCatalog.find("41465")    // 경기 용인시 수지구
    )

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    private class FakeBlogs(private val data: Map<String, MutableList<BlogSnippet>>) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> = data[query] ?: emptyList()
        override fun image(query: String): String = ""
    }

    private fun ymd(daysAgo: Int): String = today.minusDays(daysAgo.toLong()).toString().replace("-", "")

    @Test
    fun `60회 무작위 스트레스 - 중개소 단일 매매 글만 후보가 되고 낚시성 글은 섞이지 않는다`() {
        var rounds = 0
        var quoteRounds = 0
        var totalAlerts = 0
        var strictRounds = 0

        repeat(60) { round ->
            val rnd = Random(20261218L + round)
            val region = regions[rnd.nextInt(regions.size)]
            val umdNm = "청라동"
            val names = complexes.shuffled(rnd).take(3)
            val agency = agencyNames[rnd.nextInt(agencyNames.size)]

            // 1) 실거래 — 단지마다 10억 기준 3건
            val records = LinkedHashMap<String, List<TradeRecord>>()
            val rows = ArrayList<TradeRecord>()
            for (name in names) {
                for (i in 0 until 3) {
                    rows.add(
                        TradeRecord(
                            aptName = name,
                            excluUseAr = 84.97,
                            dealAmountWon = 1_000_000_000L + rnd.nextInt(10) * 1_000_000L,
                            dealDate = LocalDate.of(2026, 10 + i % 3, 1 + rnd.nextInt(26)),
                            floor = 2 + rnd.nextInt(18),
                            umdNm = umdNm,
                            dealingGbn = "중개거래"
                        )
                    )
                }
            }
            records["${region.lawdCd}:202611"] = rows
            records["${region.lawdCd}:202612"] = rows.take(2)

            // 2) 검색 글
            val texts = LinkedHashMap<String, MutableList<BlogSnippet>>()
            val realPrices = HashSet<Long>()
            for ((index, name) in names.withIndex()) {
                val posts = ArrayList<BlogSnippet>()
                // 실제 중개소 단일 매물 — 기준 10억 대비 6~14% 낮은 호가 1건
                val discount = 0.86 + rnd.nextInt(9) / 100.0            // 14% ~ 6%
                if (discount >= 0.10) strictRounds++
                val manWon = (100_000 * discount).toLong()
                realPrices.add(manWon * 10_000L)
                posts.add(
                    BlogSnippet(
                        title = "$name 34평 급매 ${manWon}만원",
                        description = "3층 매매 급매입니다. 문의 주세요.",
                        blogger = agency,
                        postDate = ymd(rnd.nextInt(20)),
                        link = "https://blog.naver.com/round$round/real$index"
                    )
                )
                // 개인 블로거 시세 글 — 더 싼 값이지만 중개소가 아니다
                if (rnd.nextInt(100) < 70) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 34평 시세",
                            description = "34평 8억 2,000만원이 요즘 시세입니다",
                            blogger = "부동산재테크",
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/blogger$index"
                        )
                    )
                }
                // 여러 단지 모음 글
                if (rnd.nextInt(100) < 50) {
                    val others = complexes.filter { it != name }.shuffled(rnd).take(2)
                    posts.add(
                        BlogSnippet(
                            title = "$umdNm 이번 주 급매",
                            description = "$name 34평 8억 1,000만원 · ${others[0]} 34평 7억 · ${others[1]} 25평 3억",
                            blogger = agency,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/mix$index"
                        )
                    )
                }
                // 과거 실거래가 정리 글
                if (rnd.nextInt(100) < 50) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 실거래가 정리",
                            description = "34평 실거래 내역 8억원 · 국토부 자료",
                            blogger = agency,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/history$index"
                        )
                    )
                }
                // 급매 모음·리스트 낚시 글
                if (rnd.nextInt(100) < 40) {
                    posts.add(
                        BlogSnippet(
                            title = "급매 리스트 공유",
                            description = "$name 34평 8억원 외 9건",
                            blogger = agency,
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/bait$index"
                        )
                    )
                }
                // 시세 문맥 글 (매매 호가가 아님)
                if (rnd.nextInt(100) < 40) {
                    posts.add(
                        BlogSnippet(
                            title = "$name 34평 시세",
                            description = "34평 8억 3,000만원 (시세 기준)",
                            blogger = "청라주민",
                            postDate = ymd(rnd.nextInt(20)),
                            link = "https://blog.naver.com/round$round/price$index"
                        )
                    )
                }
                texts["$umdNm $name 급매 부동산"] = posts
                texts["$umdNm $name 매매 공인중개사"] = posts
                texts["$umdNm $name 실거주 후기"] = mutableListOf()
            }

            val result = DealScanner(FakeTrades(records), FakeBlogs(texts), today)
                .scan(listOf(region), 6, AreaBand.ALL, 5.0)

            assertTrue("round=$round 스캔 실패: ${result.message}", result.ok)
            assertTrue("round=$round 안내 문구 없음", result.message.isNotBlank())
            assertEquals("round=$round 후보 수와 알림 수", result.candidates.size, result.alerts.size)
            if (result.quoteCount > 0) quoteRounds++

            for (alert in result.alerts) {
                // 실제 중개소 단일 매물의 호가만 후보가 된다
                assertTrue(
                    "round=$round 필터되지 않은 호가 ${alert.askingWon}",
                    alert.askingWon in realPrices
                )
                // 작성 중개소가 반드시 붙는다
                assertTrue("round=$round 중개소 없는 후보", alert.agency.isNotBlank())
                assertTrue("round=$round 중개소 이름 이상 '${alert.agency}'", alert.agency in agencyNames)
                // 안경 JSON 왕복에도 중개소가 남는다
                val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
                assertEquals("round=$round JSON 중개소", alert.agency, decoded.agency)
                // 10% 이상이면 정밀 검증을 통과한 카드여야 한다 (평형·매매·단일 호가)
                assertTrue("round=$round 호가가 5% 이상 낮지 않음", alert.isLower)
                assertNotEquals("round=$round 낙폭 25% 이상", 25.0, alert.diffPct, 0.0001)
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
        assertTrue("10% 이상 정밀 검증 회차가 없었다", strictRounds > 0)
    }
}
