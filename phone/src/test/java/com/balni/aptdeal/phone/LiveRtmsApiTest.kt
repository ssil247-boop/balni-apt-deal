package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **실제 국토교통부 API 호출 검증** (v1.9).
 *
 * 네트워크·서비스키가 있어야 도는 검증이라 기본 테스트 실행에서는 건너뛴다 —
 * `RTMS_SERVICE_KEY` 환경변수가 있을 때만 실제로 호출한다.
 * ```
 * RTMS_SERVICE_KEY=... ./gradlew :phone:test --tests '*LiveRtmsApiTest'
 * ```
 *
 * 확인하는 것
 *  · 상세 API 응답을 [RtmsXmlParser] 가 끝까지 읽는가 (필드 누락·금액 환산)
 *  · `totalCount` 만큼 **페이지를 모두** 받는가 (v1.8 까지 1페이지만 읽어 잘리던 문제)
 *  · [DealAnalyzer] 가 그 달 실제 거래로 단지·타입 기준가를 만드는가
 */
class LiveRtmsApiTest {

    /** 2026-11 — 이미 마감된 달(오늘 2026-12-17) */
    private val dealYmd = "202611"
    private val lawdCd = "28275"   // 인천 서해구

    @Test
    fun `실제 API - 한 달 전체 페이지와 파서와 기준가가 정상이다`() {
        val key = System.getenv("RTMS_SERVICE_KEY")?.trim().orEmpty()
        if (key.isBlank()) {
            println("[live] RTMS_SERVICE_KEY 없음 — 실 API 검증을 건너뜁니다")
            return
        }
        val result = ApiClients.fetchRtmsMonth(key, lawdCd, dealYmd)
        assertTrue("요청 실패: ${result.exceptionOrNull()?.message}", result.isSuccess)
        val page = result.getOrThrow()
        println("[live] resultCode=${page.resultCode} totalCount=${page.totalCount} records=${page.records.size}")
        assertEquals("000", page.resultCode)
        assertTrue("레코드 0건", page.records.isNotEmpty())

        // 페이지 누락 없음 — totalCount 만큼 받았다 (10,000건 이하일 때)
        if (page.totalCount in 1..10_000) {
            assertEquals("페이지가 잘렸습니다", page.totalCount, page.records.size)
        }
        // 필드가 살아 있다
        assertTrue("단지명 없음", page.records.all { it.aptName.isNotBlank() })
        assertTrue("면적 0", page.records.all { it.excluUseAr > 0.0 })
        assertTrue("금액 0", page.records.all { it.dealAmountWon > 0L })
        assertTrue("층 정보 없음", page.records.any { it.floor >= 2 })
        assertTrue("금액이 비정상", page.records.all { it.dealAmountWon in 10_000_000L..10_000_000_000L })

        // 앱이 실제로 쓰는 경로(MolitTradeClient)도 같은 결과를 준다
        val viaClient = MolitTradeClient(key).month(lawdCd, dealYmd)
        assertTrue("MolitTradeClient 실패: ${viaClient.note}", viaClient.ok)
        assertEquals(page.totalCount, viaClient.totalCount)
        println("[live] client records=${viaClient.records.size} endpoint=${viaClient.endpoint} note=${viaClient.note}")

        // 분석기 — 단지·타입 묶음과 기준 실거래가
        val groups = DealAnalyzer.group(viaClient.records)
        assertTrue("묶음 0", groups.isNotEmpty())
        val sample = groups.maxByOrNull { it.records.size }!!
        val bm = DealAnalyzer.benchmark(sample.records)!!
        println(
            "[live] 표본 ${sample.aptName} ${sample.excluUseAr}㎡ ${sample.records.size}건 " +
                "→ 기준 ${bm.priceWon / 10_000}만원 (${bm.date}), 중위 ${bm.medianWon / 10_000}만원"
        )
        assertTrue(bm.priceWon > 0L)
        assertTrue(bm.sampleCount > 0)
        // 기준가 날짜는 '최근 2층 이상 정상 거래일' — 1층 거래에 끌려가지 않는다
        val upperFloors = sample.records.filter { it.floor >= 2 }
        if (upperFloors.isNotEmpty()) {
            val latestUpper = upperFloors.maxByOrNull { it.dealDate }!!.dealDate
            assertEquals("기준가 날짜가 최근 2층 이상 거래일이 아닙니다", latestUpper, bm.date)
        }
        // 같은 달을 다시 불러도 같은 결과 (파서 결정성)
        val again = ApiClients.fetchRtmsMonth(key, lawdCd, dealYmd).getOrThrow()
        assertEquals(page.records.size, again.records.size)
    }
}
