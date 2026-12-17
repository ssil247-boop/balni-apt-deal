package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

/** 스트레스 시뮬레이션에서 쓰는 단지 이름 (테스트 회차마다 같은 목록, 값은 무작위) */
private val STRESS_COMPLEXES = listOf("청라자이", "두산", "공작아파트", "송도더샵", "역삼자이", "수지래미안")

/**
 * v1.9 — **60회 무작위 스트레스 시뮬레이션** (브리프: 50회 이상, 실패 0건).
 *
 * 실제 앱이 쓰는 코드를 그대로 이어 붙인다 —
 *   국토교통부 XML 생성 → [RtmsXmlParser] → [com.balni.aptdeal.shared.calc.DealAnalyzer]
 *   → [DealScanner] → 안경 JSON([DealCodec]) → HUD 좌표.
 *
 * 매 회차마다 단지·타입·층·금액·직거래·해제·이상치·검색 키 유무·급락 옵션을 다르게 만들어,
 * 1층 거래·상한 이상치·면적 소수점 같은 실제 데이터가 섞여도 예외 없이 같은 규칙으로 판정되는지 본다.
 */
class V19StressSimulationTest {

    private val today = LocalDate.parse("2026-12-17")
    private val regions = listOfNotNull(
        RegionCatalog.find("28275"),   // 인천 서해구
        RegionCatalog.find("28185"),   // 인천 연수구
        RegionCatalog.find("11680"),   // 서울 강남구
        RegionCatalog.find("41465")    // 경기 용인시 수지구
    )

    private val areas = listOf(59.84, 59.93, 84.97, 84.99, 101.2)
    private val months = listOf("202607", "202608", "202609", "202610", "202611", "202612")

    private fun item(
        name: String,
        area: Double,
        amountManWon: Long,
        floor: Int,
        month: String,
        day: Int,
        canceled: Boolean,
        direct: Boolean
    ): String =
        "<item><aptNm>$name</aptNm><excluUseAr>$area</excluUseAr><dealAmount>$amountManWon</dealAmount>" +
            "<dealYear>2026</dealYear><dealMonth>${month.takeLast(2)}</dealMonth><dealDay>$day</dealDay>" +
            "<floor>$floor</floor><umdNm>청라동</umdNm><buildYear>2016</buildYear>" +
            "<cdealType>${if (canceled) "O" else " "}</cdealType>" +
            "<dealingGbn>${if (direct) "직거래" else "중개거래"}</dealingGbn></item>"

    private fun page(items: List<String>, total: Int = items.size): String =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?><response><header><resultCode>000</resultCode>" +
            "<resultMsg>OK</resultMsg></header><body><items>${items.joinToString("")}</items>" +
            "<numOfRows>1000</numOfRows><pageNo>1</pageNo><totalCount>$total</totalCount></body></response>"

    /** 한 달치 XML — 회차·달마다 단지·층·금액이 달라진다 */
    private fun monthXml(rnd: Random, month: String): Pair<String, Int> {
        val items = ArrayList<String>()
        for (name in STRESS_COMPLEXES) {
            if (rnd.nextInt(100) < 25) continue                    // 이 달에 거래가 없는 단지
            val area = areas[rnd.nextInt(areas.size)]
            val baseManWon = when (area) {
                in 59.0..60.0 -> 60_000L + rnd.nextInt(20_000)
                in 84.0..85.0 -> 90_000L + rnd.nextInt(30_000)
                else -> 120_000L + rnd.nextInt(40_000)
            }
            repeat(1 + rnd.nextInt(3)) {
                val floor = 1 + rnd.nextInt(20)
                val jitter = 1.0 - rnd.nextInt(12) / 100.0         // 0~11% 흔들림
                val outlier = rnd.nextInt(100) < 8
                val amount = when {
                    outlier -> (baseManWon * 0.55).toLong()        // 25% 넘는 이상치
                    floor <= 1 -> (baseManWon * 0.93).toLong()     // 저층
                    else -> (baseManWon * jitter).toLong()
                }
                val day = 1 + rnd.nextInt(28)
                items.add(
                    item(
                        name = name,
                        area = area,
                        amountManWon = amount,
                        floor = floor,
                        month = month,
                        day = day,
                        canceled = rnd.nextInt(100) < 4,
                        direct = rnd.nextInt(100) < 6
                    )
                )
            }
        }
        return page(items) to items.size
    }

    private class FakeTrades(private val data: Map<String, List<TradeRecord>>) : TradeSource {
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? =
            data["${region.lawdCd}:$yyyymm"] ?: emptyList()
    }

    /** 검색 키가 있는 회차용 — 급매 글이 실제로 호가를 주도록 여러 가격대를 함께 돌려준다 */
    private class FakeBlogs(private val rnd: Random) : BlogSource {
        override fun blog(query: String, display: Int): List<BlogSnippet> {
            if (rnd.nextInt(100) < 10) return emptyList()
            val name = STRESS_COMPLEXES.firstOrNull { query.contains(it) } ?: STRESS_COMPLEXES[0]
            val prices = listOf(58_000L, 68_000L, 78_000L, 92_000L, 105_000L, 125_000L, 145_000L)
                .shuffled(rnd).take(3)
            return prices.mapIndexed { i, price ->
                BlogSnippet(
                    title = "$name 급매 ${price}만원",
                    description = "${name} 3층 ${price}만원 급매입니다. ${if (i == 0) "역 5분 조용합니다." else ""}",
                    blogger = "청라대박부동산",
                    postDate = "20261210",
                    link = "https://blog.naver.com/x/$i"
                )
            }
        }

        override fun image(query: String): String = ""
    }

    @Test
    fun `60회 무작위 스트레스 - 파서와 분석기와 스캐너가 예외 없이 같은 규칙으로 판정한다`() {
        var rounds = 0
        var totalAlerts = 0
        var quoteRounds = 0
        var dropRounds = 0

        repeat(60) { round ->
            val rnd = Random(20261217L + round)
            val region = regions[rnd.nextInt(regions.size)]
            val withKey = rnd.nextBoolean()
            val dropsEnabled = rnd.nextInt(4) == 0          // 25% 회차만 급락 옵션

            // 1) XML → 파서 (달마다 다른 응답)
            val records = LinkedHashMap<String, List<TradeRecord>>()
            for (month in months) {
                val (xml, expected) = monthXml(rnd, month)
                val parsed = RtmsXmlParser.parse(xml)
                assertEquals("round=$round $month resultCode", "000", parsed.resultCode)
                assertEquals("round=$round $month 건수", expected, parsed.records.size)
                assertTrue("round=$round $month 해석 실패", parsed.records.all { it.aptName.isNotBlank() })
                records["${region.lawdCd}:$month"] = parsed.records
            }

            // 2) 스캐너 (키가 없으면 EmptyBlogSource)
            val blogs: BlogSource = if (withKey) FakeBlogs(rnd) else EmptyBlogSource
            val scanner = DealScanner(
                trades = FakeTrades(records),
                blogs = blogs,
                today = today,
                includeTradeDrops = dropsEnabled
            )
            val result = scanner.scan(listOf(region), 6, AreaBand.ALL, 5.0)

            assertTrue("round=$round 스캔 실패: ${result.message}", result.ok)
            assertTrue("round=$round 안내 문구 없음", result.message.isNotBlank())
            if (!withKey && !dropsEnabled) {
                assertTrue("round=$round 키 없이 후보가 나옴", result.alerts.isEmpty())
                assertTrue("round=$round 키 안내 없음", result.needsQuoteKey)
                assertTrue(result.message.contains(DealScanner.QUOTE_KEY_GUIDE))
            }
            if (result.quoteCount > 0) quoteRounds++
            if (result.dropCount > 0) dropRounds++

            // 3) 후보 불변식
            assertEquals("round=$round 후보 수와 알림 수", result.candidates.size, result.alerts.size)
            assertEquals("round=$round 위치 없는 후보", result.alerts.size, result.alerts.count { it.location.isNotBlank() })
            assertEquals("round=$round 중복 후보", result.alerts.size, result.alerts.map { it.id }.distinct().size)
            for (alert in result.alerts) {
                assertTrue("round=$round 호가 0", alert.askingWon > 0L)
                assertTrue("round=$round 기준가 0", alert.baseWon > 0L)
                assertTrue("round=$round 낙폭 25% 이상", alert.diffPct < 25.0)
                assertTrue("round=$round 평형 0", alert.pyeong > 0)
                if (alert.mode == DealMode.QUOTE) assertTrue("round=$round 급매 아님", alert.isLower)
                // 폰 → 안경 JSON 왕복이 값을 그대로 옮긴다
                val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))
                assertTrue("round=$round JSON 왕복 실패", decoded != null)
                assertEquals("round=$round JSON 호가", alert.askingWon, decoded!!.askingWon)
                assertEquals("round=$round JSON 기준가", alert.baseWon, decoded.baseWon)
                assertEquals("round=$round JSON 위치", alert.location, decoded.location)
                // HUD 좌표가 화면 안에 들어간다
                val frame = HudLayoutEngine.build(decoded, index = 0, total = result.alerts.size, width = 480, height = 640)
                for (t in frame.texts) {
                    assertTrue("round=$round HUD 위로 벗어남 '${t.text}'", t.top >= 0f)
                    assertTrue("round=$round HUD 아래로 벗어남 '${t.text}'", t.bottom <= 640.001f)
                }
                totalAlerts++
            }

            // 4) 같은 매물을 두 번 알리지 않는다
            assertEquals(
                "round=$round 같은 매물 중복 알림",
                result.alerts.size,
                result.alerts.map { "${it.location}|${it.aptName}|${it.pyeong}" }.distinct().size
            )

            rounds++
        }

        assertEquals(60, rounds)
        // 무작위 데이터라도 호가·급락 경로가 실제로 돌았는지 확인한다 (한 번도 안 돌면 테스트가 비어 있는 것)
        assertTrue("호가 후보가 한 번도 안 나옴", quoteRounds > 0)
        assertTrue("급락 후보가 한 번도 안 나옴", dropRounds > 0)
        assertTrue("후보가 한 번도 안 나옴", totalAlerts > 0)
    }
}
