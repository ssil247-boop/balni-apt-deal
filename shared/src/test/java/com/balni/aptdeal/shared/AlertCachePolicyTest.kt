package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.6 — **구버전 캐시 정리 · 위치 없는 카드 차단**.
 *
 * 성실님 스크린샷에서 카드 맨 위 위치 배지가 보이지 않은 원인은 v1.4 이하에서 저장된 캐시에
 * `"loc"` 키가 없었던 것이었다. 캐시 형식 번호로 옛 캐시를 통째로 비우고,
 * 읽을 때 위치가 빈 알림은 화면으로 내보내지 않는다.
 */
class AlertCachePolicyTest {

    @Test
    fun `위치가 들어간 형식보다 낮은 캐시는 비운다`() {
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_LEGACY, 3))
        assertFalse(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_CURRENT, 3))
        // 남은 알림이 없으면 비울 것도 없다
        assertFalse(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_LEGACY, 0))
        // 형식 번호를 아직 저장하지 않았던 v1.5 이하도 옛 캐시로 본다
        assertEquals(AlertCachePolicy.FORMAT_LEGACY, 1)
        // v1.7 — v1.6 캐시(형식 2, 알림 id 에 위치 없음)도 한 번 비운다
        assertEquals(AlertCachePolicy.FORMAT_WITH_LOCATION, 2)
        assertEquals(AlertCachePolicy.FORMAT_SPLIT_BY_DONG, 3)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_WITH_LOCATION, 2))
        // v1.8 — 낙폭 상한 25%: v1.7 이하 캐시(형식 3 포함)를 첫 실행 때 모두 비운다
        assertEquals(AlertCachePolicy.FORMAT_DROP_CAP_25, 4)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_SPLIT_BY_DONG, 1))
        // v1.9 — 급매물=호가 전용: v1.8 이하 캐시(형식 4, 키 없이 만든 급락 카드)도 한 번 더 비운다
        assertEquals(AlertCachePolicy.FORMAT_QUOTE_ONLY, 5)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_DROP_CAP_25, 1))
        // v1.10 — 출처 글 링크·작성일: v1.9 이하 캐시(형식 5)도 첫 실행 때 한 번 더 비운다
        assertEquals(AlertCachePolicy.FORMAT_SOURCE_LINK, 6)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_QUOTE_ONLY, 2))
        // v1.12 — 작성 중개소 표식: 중개소 확인 전 카드(형식 6)도 첫 실행 때 한 번 더 비운다
        assertEquals(AlertCachePolicy.FORMAT_AGENCY_VERIFIED, 7)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_SOURCE_LINK, 2))
        // v1.14 — 시장 동향·가격대(6억대·6~7억) 글 차단: 형식 7 캐시(동향 글 오탐 카드)도 첫 실행 때 비운다
        assertEquals(AlertCachePolicy.FORMAT_TREND_AND_PRICE_BAND, 8)
        assertEquals(8, AlertCachePolicy.FORMAT_CURRENT)
        assertTrue(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_AGENCY_VERIFIED, 2))
        assertFalse(AlertCachePolicy.shouldPurge(AlertCachePolicy.FORMAT_TREND_AND_PRICE_BAND, 2))
    }

    @Test
    fun `실거래 급락 카드는 옵션을 켜야 캐시에서도 내보낸다`() {
        val drop = DealAlert.sampleDrop().copy(id = "d-opt", diffPct = 6.0)
        assertFalse(AlertCachePolicy.keeps(drop))
        assertTrue(AlertCachePolicy.keeps(drop, allowTradeDrops = true))
        assertTrue(AlertCachePolicy.sanitize(listOf(drop)).isEmpty())
        assertEquals(1, AlertCachePolicy.sanitize(listOf(drop), allowTradeDrops = true).size)
        assertEquals(1, AlertCachePolicy.droppedCount(listOf(drop)))
    }

    @Test
    fun `25퍼센트 이상 낙폭 알림은 캐시에서도 내보내지 않는다`() {
        val drop24 = DealAlert.sampleDrop().copy(id = "d-24", diffPct = 24.0)
        val drop25 = DealAlert.sampleDrop().copy(id = "d-25", diffPct = 25.0)
        val drop39 = DealAlert.sampleDrop().copy(id = "d-39", diffPct = 39.0)
        // 급락 옵션을 켜도 25% 이상 낙폭은 보여 주지 않는다
        assertTrue(AlertCachePolicy.keeps(drop24, allowTradeDrops = true))
        assertFalse(AlertCachePolicy.keeps(drop25, allowTradeDrops = true))
        assertFalse(AlertCachePolicy.keeps(drop39, allowTradeDrops = true))
        assertEquals(
            listOf("d-24"),
            AlertCachePolicy.sanitize(listOf(drop24, drop25, drop39), allowTradeDrops = true).map { it.id }
        )
        assertEquals(2, AlertCachePolicy.droppedCount(listOf(drop24, drop25, drop39), allowTradeDrops = true))
    }

    @Test
    fun `위치가 빈 알림은 화면으로 내보내지 않는다`() {
        val located = DealAlert.sample()
        val blank = DealAlert.sample().copy(id = "old-1", location = "")
        assertTrue(AlertCachePolicy.keeps(located))
        assertFalse(AlertCachePolicy.keeps(blank))
        assertEquals(listOf("sample-1"), AlertCachePolicy.sanitize(listOf(blank, located)).map { it.id })
        assertEquals(1, AlertCachePolicy.droppedCount(listOf(blank, located)))
    }

    @Test
    fun `v1_4 형식 캐시 - loc 키가 없어 디코드하면 위치가 비고 정리 대상이 된다`() {
        // v1.4 이전 폰이 저장했던 알림 (loc 키 없음)
        val legacyJson = """{"t":"deal","id":"old-2","apt":"두산","m2":59.94,"py":25,"type":"25평형(20평대)",""" +
            """"price":89000000,"base":9835700000,"baseDate":"2026.09.05","diff":-9746700000,"pct":-99.1,""" +
            """"samples":2,"thr":5,"ts":1}"""
        val decoded = DealCodec.decodeDeal(legacyJson)!!
        assertEquals("", decoded.location)
        assertFalse(AlertCachePolicy.keeps(decoded))
        assertTrue(AlertCachePolicy.sanitize(listOf(decoded)).isEmpty())
    }

    @Test
    fun `v1_6 형식 캐시 - 위치가 있으면 그대로 보여 준다`() {
        val alert = DealAlert.sample()
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("인천 연수구 송도동", decoded.location)
        assertTrue(AlertCachePolicy.keeps(decoded))
        assertEquals(1, AlertCachePolicy.sanitize(listOf(decoded)).size)
    }

    @Test
    fun `안내 문구는 다시 스캔하도록 이끈다`() {
        assertTrue(AlertCachePolicy.PURGE_NOTICE.contains("지금 한 번 스캔"))
        // v1.12 → v1.13 — 무엇을 다시 찾는지(공인중개사·직거래 단일 매매 글)를 그대로 알려 준다
        assertTrue(AlertCachePolicy.PURGE_NOTICE.contains("공인중개사·직거래 단일 매매 글"))
    }
}
