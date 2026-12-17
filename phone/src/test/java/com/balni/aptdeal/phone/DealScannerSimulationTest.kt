package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.hud.HudLayoutEngine
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.Region
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 빌드 후 통합 시뮬레이션 — 실제 네트워크 없이 같은 파이프라인을 끝까지 돌린다.
 *   지역(단일·다중) → 6/9/12개월 필터 → 단지·타입 묶음 → 기준 실거래가 → 급매 판정
 *   → 네이버 블로그 호가·후기 파싱 → 안경 알림 JSON → HUD 좌표
 * 실제 API 없이도 이 경로가 깨지면 여기서 먼저 잡힌다.
 */
class DealScannerSimulationTest {

    private val today = LocalDate.parse("2026-12-17")

    /** 지역·월별 실거래가를 만들어 주는 가짜 소스 (원하는 달만 실패시킬 수 있다) */
    private class FakeTrades(
        private val data: Map<String, List<TradeRecord>>,
        private val failing: Set<String> = emptySet()
    ) : TradeSource {
        var calls = 0
        override fun month(region: Region, yyyymm: String): List<TradeRecord>? {
            calls++
            val key = "${region.lawdCd}:$yyyymm"
            if (key in failing) return null
            return data[key] ?: emptyList()
        }
    }

    private class FakeBlogs(private val data: Map<String, List<BlogSnippet>>) : BlogSource {
        val queries = ArrayList<String>()
        override fun blog(query: String, display: Int): List<BlogSnippet> {
            queries.add(query)
            return data[query] ?: emptyList()
        }

        override fun image(query: String): String = "https://img.example/${query.hashCode()}.png"
    }

    private fun record(name: String, area: Double, manWon: Long, date: String, umdNm: String = ""): TradeRecord = TradeRecord(
        aptName = name,
        excluUseAr = area,
        dealAmountWon = manWon * 10_000L,
        dealDate = LocalDate.parse(date),
        umdNm = umdNm
    )

    private fun snippet(title: String, desc: String, link: String = "https://blog.naver.com/x/1") =
        BlogSnippet(title = title, description = desc, blogger = "청라대박부동산", postDate = "20261210", link = link)

    private val gangnam = RegionCatalog.find("11680")!!       // 서울 강남구
    private val yeonsu = RegionCatalog.find("28185")!!        // 인천 연수구
    private val suji = RegionCatalog.find("41465")!!          // 경기 용인시 수지구

    // ── 1. 기간 필터 ────────────────────────────────────────────────

    @Test
    fun `6개월 스캔은 기간 밖 거래를 기준가에서 제외한다`() {
        val trades = FakeTrades(
            mapOf(
                "11680:202612" to listOf(record("역삼자이", 84.97, 86_000, "2026-12-05")),
                // 9개월 전(2026-03) 거래 — 6개월 창(2026-07~12) 밖
                "11680:202603" to listOf(record("역삼자이", 84.97, 120_000, "2026-03-10"))
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("[급매] 역삼자이 34평", "34평 8억원 급매 나왔습니다")),
                "역삼자이 실거주 후기" to listOf(snippet("역삼자이 실거주", "역 5분이고 조용합니다. 관리 상태 좋아요."))
            )
        )
        val scanner = DealScanner(trades, blogs, today)
        val result = scanner.scan(listOf(gangnam), periodMonths = 6, band = AreaBand.ALL, thresholdPct = 5.0)

        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
        val alert = result.alerts.first()
        // 기준가는 6개월 안의 8억 6,000만원 — 9개월 전 12억이 섞이면 안 된다
        assertEquals(860_000_000L, alert.baseWon)
        assertEquals("2026.12.05", alert.baseDate)
        assertEquals(60_000_000L, alert.diffWon)          // 8억 6,000 - 8억
    }

    @Test
    fun `9개월·1년은 더 이전 거래까지 본다`() {
        val data = mapOf(
            "11680:202612" to listOf(record("역삼자이", 84.97, 86_000, "2026-12-05")),
            "11680:202604" to listOf(record("역삼자이", 84.97, 91_000, "2026-04-11")),
            "11680:202601" to listOf(record("역삼자이", 84.97, 95_000, "2026-01-09"))
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평 급매", "34평 8억원 급매")),
                "역삼자이 실거주 후기" to emptyList()
            )
        )
        val six = DealScanner(FakeTrades(data), blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertEquals(6, six.apiCalls - 2)   // 6개월 호출 + 블로그 2회
        val nine = DealScanner(FakeTrades(data), blogs, today).scan(listOf(gangnam), 9, AreaBand.ALL, 5.0)
        val year = DealScanner(FakeTrades(data), blogs, today).scan(listOf(gangnam), 12, AreaBand.ALL, 5.0)
        assertEquals(6 + 2, six.apiCalls)
        assertEquals(9 + 2, nine.apiCalls)
        assertEquals(12 + 2, year.apiCalls)
        // 기준가는 언제나 가장 최근 거래
        assertEquals(860_000_000L, six.alerts.first().baseWon)
        assertEquals(860_000_000L, year.alerts.first().baseWon)
        assertTrue(six.alerts.first().comparisonLine().contains("낮음"))
    }

    @Test
    fun `v1_5 찾은 매물마다 시·구·동 위치가 붙는다`() {
        val trades = FakeTrades(
            mapOf("28185:202612" to listOf(record("송도더샵", 84.97, 100_000, "2026-12-02", umdNm = "송도동")))
        )
        val blogs = FakeBlogs(
            mapOf(
                // v1.7 — 급매·후기 검색어에 법정동이 붙는다 ("송도동 송도더샵 급매")
                "송도동 송도더샵 급매 부동산" to listOf(snippet("송도더샵 34평", "34평 9억 매매")),
                "송도동 송도더샵 실거주 후기" to emptyList()
            )
        )
        val alert = DealScanner(trades, blogs, today).scan(listOf(yeonsu), 6, AreaBand.ALL, 5.0).alerts.first()
        // 거래에는 법정동만 있고 시·구는 조회한 지역에서 붙는다
        assertEquals("인천 연수구 송도동", alert.location)
        // 카드 맨 위층과 안경 HUD 에 모두 나온다
        assertEquals("인천 연수구 송도동", com.balni.aptdeal.shared.ui.DealCardTexts.location(alert))
        val frame = HudLayoutEngine.build(alert, width = 480, height = 480)
        assertTrue(frame.lines().any { it == "위치 인천 연수구 송도동" })
        assertTrue(alert.speakText().contains("인천 연수구 송도동"))
    }

    @Test
    fun `v1_5 여러 지역을 함께 스캔하면 매물마다 자기 지역이 붙는다`() {
        val trades = FakeTrades(
            mapOf(
                "28185:202612" to listOf(record("송도더샵", 84.97, 90_000, "2026-12-01", umdNm = "송도동")),
                "11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02", umdNm = "역삼동")),
                "41465:202612" to listOf(record("수지래미안", 84.97, 100_000, "2026-12-03", umdNm = "상현동"))
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "송도동 송도더샵 급매 부동산" to listOf(snippet("송도더샵 34평 급매", "34평 8억 3,000만원")),
                "역삼동 역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평 급매", "34평 9억")),
                "상현동 수지래미안 급매 부동산" to listOf(snippet("수지래미안 34평 급매", "34평 9억"))
            )
        )
        val alerts = DealScanner(trades, blogs, today)
            .scan(listOf(gangnam, yeonsu, suji), 6, AreaBand.ALL, 5.0).alerts
        assertEquals(3, alerts.size)
        assertEquals(
            mapOf(
                "송도더샵" to "인천 연수구 송도동",
                "역삼자이" to "서울 강남구 역삼동",
                "수지래미안" to "경기 용인시 수지구 상현동"
            ),
            alerts.associate { it.aptName to it.location }
        )
        // 위치가 서로 섞이지 않는다
        assertEquals(alerts.size, alerts.map { it.location }.distinct().size)
    }

    @Test
    fun `v1_5 직접 비교한 매물에도 위치가 붙고 안경 HUD 에 나온다`() {
        val trades = FakeTrades(
            mapOf("11680:202611" to listOf(record("역삼자이", 84.92, 98_000, "2026-11-20", umdNm = "역삼동")))
        )
        val result = DealScanner(trades, FakeBlogs(emptyMap()), today).compareManual(
            regions = listOf(gangnam),
            periodMonths = 6,
            complexName = "역삼자이",
            excluUseAr = 85.0,
            askingWon = 900_000_000L,
            thresholdPct = 5.0
        )
        val candidate = result.candidate!!
        assertEquals("서울 강남구 역삼동", candidate.location)
        val alert = com.balni.aptdeal.shared.protocol.DealAlert.fromCandidate(candidate)
        assertEquals("서울 강남구 역삼동", alert.location)
        val line = DealCodec.encodeDeal(alert)
        assertEquals("서울 강남구 역삼동", DealCodec.decodeDeal(line)!!.location)
        val frame = HudLayoutEngine.build(DealCodec.decodeDeal(line), width = 480, height = 640)
        assertTrue(frame.lines().any { it == "위치 서울 강남구 역삼동" })
    }

    @Test
    fun `v1_5 법정동이 없는 응답에는 지역만 보여 준다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평", "34평 9억 매매")),
                "역삼자이 실거주 후기" to emptyList()
            )
        )
        val alert = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0).alerts.first()
        assertEquals("서울 강남구", alert.location)
        val frame = HudLayoutEngine.build(alert, width = 480, height = 480)
        assertTrue(frame.lines().any { it == "위치 서울 강남구" })
    }

    // ── 2. 지역 선택 ────────────────────────────────────────────────

    @Test
    fun `단일 지역만 스캔하면 다른 지역 단지는 나오지 않는다`() {
        val trades = FakeTrades(
            mapOf(
                "28185:202612" to listOf(record("송도더샵", 84.97, 90_000, "2026-12-01")),
                "11680:202612" to listOf(record("역삼자이", 84.97, 120_000, "2026-12-02"))
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "송도더샵 급매 부동산" to listOf(snippet("송도더샵 34평 급매", "34평 8억 3,000만원")),
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평 급매", "34평 5억"))
            )
        )
        val result = DealScanner(trades, blogs, today).scan(listOf(yeonsu), 6, AreaBand.ALL, 5.0)
        assertEquals(1, result.alerts.size)
        assertEquals("송도더샵", result.alerts.first().aptName)
        assertFalse(blogs.queries.any { it.contains("역삼자이") })
    }

    @Test
    fun `서울과 인천을 함께 고르면 두 지역 후보가 모두 잡힌다`() {
        val trades = FakeTrades(
            mapOf(
                "28185:202612" to listOf(record("송도더샵", 84.97, 90_000, "2026-12-01")),
                "11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")),
                "41465:202612" to listOf(record("수지래미안", 84.97, 100_000, "2026-12-03"))
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "송도더샵 급매 부동산" to listOf(snippet("송도더샵 34평 급매", "34평 8억 3,000만원")),
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평 급매", "34평 9억")),
                "수지래미안 급매 부동산" to listOf(snippet("수지래미안 34평 급매", "34평 9억"))
            )
        )
        val result = DealScanner(trades, blogs, today)
            .scan(listOf(gangnam, yeonsu), 6, AreaBand.ALL, 5.0)
        assertEquals(2, result.alerts.size)
        assertEquals(setOf("송도더샵", "역삼자이"), result.alerts.map { it.aptName }.toSet())
        // 시도 전체 선택도 같은 방식으로 동작한다(코드 목록이 그대로 들어온다)
        val seoulAll = RegionCatalog.resolve(RegionCatalog.codesOf(Sido.SEOUL))
        assertEquals(25, seoulAll.size)
    }

    // ── 3. 평형·타입 묶음 ───────────────────────────────────────────

    @Test
    fun `평형 필터를 걸면 다른 평형대는 후보에서 빠진다`() {
        val trades = FakeTrades(
            mapOf(
                "11680:202612" to listOf(
                    record("역삼자이", 84.97, 100_000, "2026-12-02"),   // 35평형 → 30평대
                    record("역삼자이", 59.92, 70_000, "2026-12-01")     // 24평형 → 20평대
                )
            )
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(
                    snippet("역삼자이 24평 급매", "24평 6억"),
                    snippet("역삼자이 34평 급매", "34평 9억")
                )
            )
        )
        val only30 = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.BAND_30, 5.0)
        assertEquals(1, only30.alerts.size)
        assertEquals(35, only30.alerts.first().pyeong)      // 84.97㎡ → 35평형
        assertTrue(only30.alerts.first().areaLine().contains("84.97"))

        val only20 = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.BAND_20, 5.0)
        assertEquals(1, only20.alerts.size)
        assertEquals(24, only20.alerts.first().pyeong)
        assertEquals("6억원", only20.alerts.first().priceText())
    }

    @Test
    fun `다른 평형 급매 글의 호가를 가져다 쓰지 않는다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        // 24평(6억) 글만 있고 34평 글은 없다 → 34평 그룹 후보가 되면 안 된다
        val blogs = FakeBlogs(
            mapOf("역삼자이 급매 부동산" to listOf(snippet("역삼자이 24평 급매", "24평 6억 급매")))
        )
        val result = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.BAND_30, 5.0)
        assertTrue(result.ok)
        assertTrue(result.alerts.isEmpty())
    }

    // ── 4. 급매 판정 ────────────────────────────────────────────────

    @Test
    fun `기준보다 낮은 매물만 급매로 알린다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평", "34평 9억 8,000만원")),
                "역삼자이 실거주 후기" to emptyList()
            )
        )
        // 2% 낮음 → 기준 5% 미달
        val strict = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertTrue(strict.alerts.isEmpty())
        // 기준을 1%로 낮추면 잡힌다
        val loose = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 1.0)
        assertEquals(1, loose.alerts.size)
        assertEquals(20_000_000L, loose.alerts.first().diffWon)
        assertEquals(2.0, loose.alerts.first().diffPct, 0.05)
    }

    @Test
    fun `기준가보다 비싼 매물은 알리지 않는다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        val blogs = FakeBlogs(mapOf("역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평", "34평 12억"))))
        val result = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertTrue(result.alerts.isEmpty())
        assertTrue(result.message.contains("없습니다"))
    }

    // ── 5. 오류 처리 ────────────────────────────────────────────────

    @Test
    fun `지역을 고르지 않으면 안내 문구를 돌려준다`() {
        val result = DealScanner(FakeTrades(emptyMap()), FakeBlogs(emptyMap()), today)
            .scan(emptyList(), 6, AreaBand.ALL, 5.0)
        assertFalse(result.ok)
        assertTrue(result.message.contains("지역"))
    }

    @Test
    fun `모든 달이 실패하면 실패로 알린다`() {
        val failing = (1..6).map { "11680:2026${it.toString().padStart(2, '0')}" }.toSet() +
            (7..12).map { "11680:2026${it.toString().padStart(2, '0')}" }
        val result = DealScanner(FakeTrades(emptyMap(), failing), FakeBlogs(emptyMap()), today)
            .scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertFalse(result.ok)
        assertTrue(result.message.contains("실거래가"))
    }

    @Test
    fun `일부 달이 실패해도 나머지로 계속한다`() {
        val trades = FakeTrades(
            mapOf("11680:202611" to listOf(record("역삼자이", 84.97, 100_000, "2026-11-20"))),
            failing = setOf("11680:202612")
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평", "34평 9억 매매")),
                "역삼자이 실거주 후기" to emptyList()
            )
        )
        val result = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertTrue(result.ok)
        assertEquals(1, result.alerts.size)
    }

    // ── 6. 알림 → 안경 HUD 까지 ──────────────────────────────────────

    @Test
    fun `스캔 결과가 안경 JSON 을 거쳐 HUD 화면까지 이어진다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(
                    snippet("[급매] 역삼자이 34평", "실거주 후기: 역 5분, 조용하고 주차 넉넉. 34평 급매 8억 4,000만원")
                ),
                "역삼자이 실거주 후기" to listOf(
                    snippet("역삼자이 실거주 후기", "지하철역 도보 5분이고 단지가 조용합니다. 관리 상태 좋습니다.", "https://blog.naver.com/review/9")
                )
            )
        )
        val result = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        val alert = result.alerts.first()

        // 폰 → 안경 JSON 왕복
        val line = DealCodec.encodeDeal(alert)
        val decoded = DealCodec.decodeDeal(line)
        assertNotNull(decoded)
        assertEquals(alert.aptName, decoded!!.aptName)
        assertEquals(alert.askingWon, decoded.askingWon)
        assertEquals(alert.diffWon, decoded.diffWon)

        // 안경 HUD 480x480 좌표 안에 모두 표시
        val frame = HudLayoutEngine.build(decoded, index = 0, total = 1, width = 480, height = 480)
        val text = frame.lines().joinToString(" | ")
        assertTrue(text.contains("[급매 알림]"))
        assertTrue(text.contains("역삼자이"))
        assertTrue(text.contains("35평형"))
        assertTrue(text.contains("8억 4,000만원"))
        assertTrue(text.contains("기준 10억원"))
        assertTrue(text.contains("낮음"))
        assertTrue(frame.texts.all { it.bottom <= 480f && it.top >= 0f })
        assertTrue(frame.texts.any { it.baseline == 60f })
        // 상세 화면(길게 누르기)에서도 거래 이력·후기가 보인다
        val detail = HudLayoutEngine.build(decoded, index = 0, total = 1, detail = true, width = 480, height = 480)
        assertTrue(detail.lines().any { it.contains("최근 실거래") })
        assertTrue(detail.lines().any { it.contains("후기") })
        assertTrue(detail.texts.all { it.bottom <= 480f })
    }

    @Test
    fun `같은 데이터를 다시 스캔해도 후보 id 는 같다`() {
        val trades = FakeTrades(
            mapOf("11680:202612" to listOf(record("역삼자이", 84.97, 100_000, "2026-12-02")))
        )
        val blogs = FakeBlogs(
            mapOf(
                "역삼자이 급매 부동산" to listOf(snippet("역삼자이 34평", "34평 9억 매매")),
                "역삼자이 실거주 후기" to emptyList()
            )
        )
        val first = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        val second = DealScanner(trades, blogs, today).scan(listOf(gangnam), 6, AreaBand.ALL, 5.0)
        assertEquals(first.alerts.map { it.id }, second.alerts.map { it.id })
    }

    // ── 7. 매물 직접 비교 ───────────────────────────────────────────

    @Test
    fun `직접 넣은 매물가를 실거래가와 비교한다`() {
        val trades = FakeTrades(
            mapOf(
                "11680:202611" to listOf(record("역삼자이", 84.92, 98_000, "2026-11-20")),
                "11680:202610" to listOf(record("역삼자이", 59.92, 70_000, "2026-10-11"))
            )
        )
        val scanner = DealScanner(trades, FakeBlogs(emptyMap()), today)
        val ok = scanner.compareManual(
            regions = listOf(gangnam),
            periodMonths = 6,
            complexName = "역삼자이",
            excluUseAr = 85.0,
            askingWon = 900_000_000L,
            thresholdPct = 5.0
        )
        val candidate = ok.candidate
        assertNotNull(candidate)
        assertEquals(84.92, candidate!!.excluUseAr, 0.01)    // 85㎡와 가장 가까운 타입
        assertEquals(980_000_000L, candidate.bargain.benchmark.priceWon)
        assertTrue(candidate.bargain.isBargain)              // 8.2% 낮음

        val missing = scanner.compareManual(listOf(gangnam), 6, "없는단지", 85.0, 900_000_000L, 5.0)
        assertTrue(missing.candidate == null)
        assertTrue(missing.error!!.contains("실거래가"))
    }
}
