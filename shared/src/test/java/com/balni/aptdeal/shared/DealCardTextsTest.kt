package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealDropDetector
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.ui.DealCardTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v1.5 — 폰 급매 후보 카드에 **찾은 매물의 시·구·동이 빠지지 않는지** 종류별로 확인한다.
 *   · 일반 급매(호가 비교)  · 실거래 급락  · 매물 직접 비교  · 테스트 가상 알림
 */
class DealCardTextsTest {

    private val today = LocalDate.parse("2026-12-17")

    private fun record(name: String, area: Double, manWon: Long, date: String, umdNm: String, region: String) =
        TradeRecord(
            aptName = name,
            excluUseAr = area,
            dealAmountWon = manWon * 10_000L,
            dealDate = LocalDate.parse(date),
            umdNm = umdNm,
            regionName = region
        )

    /** 일반 급매 — 같은 단지·타입 최근 거래 8억 5,000만원, 매물 7억 9,500만원 */
    private fun quoteAlert(): DealAlert {
        val records = listOf(record("청라자이", 84.97, 85_000, "2026-11-18", "청라동", "인천 서해구"))
        val group = DealAnalyzer.group(records).single()
        val candidate = DealAnalyzer.candidate(group, 795_000_000L)!!
        return DealAlert.fromCandidate(candidate)
    }

    /** 실거래 급락 — 최근 3개월 최저가가 직전 평균보다 5% 이상 낮은 경우 */
    private fun dropAlert(): DealAlert {
        val records = listOf(
            record("청라자이", 145.32, 60_000, "2026-12-02", "청라동", "인천 서해구"),
            record("청라자이", 145.32, 61_500, "2026-11-11", "청라동", "인천 서해구"),
            record("청라자이", 145.32, 63_200, "2026-09-28", "청라동", "인천 서해구"),
            record("청라자이", 145.32, 64_000, "2026-08-10", "청라동", "인천 서해구")
        )
        val window = TradeWindow.of(today, 6)
        val finding = DealDropDetector.detect(records, window, thresholdPct = 5.0, band = AreaBand.ALL).single()
        return DealAlert.fromCandidate(finding.toCandidate())
    }

    /** 매물 직접 비교 — 단지명 + 면적 + 호가로 만든 후보 */
    private fun manualAlert(): DealAlert {
        val records = listOf(
            record("상현마을래미안", 84.97, 100_000, "2026-11-20", "상현동", "경기 용인시 수지구")
        )
        val group = DealAnalyzer.group(records).single()
        val candidate = DealAnalyzer.candidate(group, 900_000_000L)!!
        return DealAlert.fromCandidate(candidate)
    }

    @Test
    fun `폰 카드 맨 윗줄은 언제나 시·구·동이다`() {
        val cases = mapOf(
            "일반 급매" to quoteAlert(),
            "실거래 급락" to dropAlert(),
            "직접 비교" to manualAlert(),
            "테스트 가상 알림" to DealAlert.sample()
        )
        for ((label, alert) in cases) {
            val lines = DealCardTexts.lines(alert)
            assertTrue("$label — 카드가 비어 있다", lines.isNotEmpty())
            assertEquals("$label — 첫 줄이 위치가 아니다: $lines", DealCardTexts.location(alert), lines.first())
            assertFalse("$label — 위치가 비었다", lines.first().isBlank())
            assertTrue("$label — 시·도가 없다: ${lines.first()}", lines.first().contains(" "))
        }
    }

    @Test
    fun `카드 위치는 스캔에서 붙은 지역과 법정동 그대로다`() {
        assertEquals("인천 서해구 청라동", DealCardTexts.location(quoteAlert()))
        assertEquals("인천 서해구 청라동", DealCardTexts.location(dropAlert()))
        assertEquals("경기 용인시 수지구 상현동", DealCardTexts.location(manualAlert()))
        assertEquals("인천 연수구 송도동", DealCardTexts.location(DealAlert.sample()))
    }

    @Test
    fun `나머지 카드 줄도 그대로 채워진다`() {
        val alert = quoteAlert()
        assertEquals("6.5% 낮음", DealCardTexts.badge(alert))
        assertTrue(DealCardTexts.area(alert).contains("84.97"))
        assertEquals("매물 7억 9,500만원", DealCardTexts.price(alert))
        assertTrue(DealCardTexts.compare(alert).contains("낮음"))
        assertTrue(DealCardTexts.review(alert).isNotBlank())
        assertTrue(DealCardTexts.trades(alert).startsWith("최근 실거래"))
        assertEquals(7, DealCardTexts.lines(alert).size)
        // 급락 카드는 기준가 이름이 다르다
        val drop = dropAlert()
        assertEquals(DealMode.TRADE_DROP, drop.mode)
        assertEquals("최근 3개월 최저 실거래 6억원", DealCardTexts.price(drop))
        assertTrue(DealCardTexts.badge(drop).startsWith("실거래 급락"))
    }

    @Test
    fun `위치를 모르는 후보는 빈 위치줄을 만들지 않는다`() {
        val noLocation = DealAlert.sample().copy(location = "")
        assertEquals("", DealCardTexts.location(noLocation))
        // 카드 줄에서는 위치가 빠지고 단지명부터 보인다
        assertEquals(noLocation.aptName + " " + DealCardTexts.badge(noLocation), DealCardTexts.lines(noLocation).first())
    }
}
