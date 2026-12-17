package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.Protocol
import com.balni.aptdeal.shared.protocol.ScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {

    @Test
    fun `급매 알림 JSON 왕복`() {
        val alert = DealAlert.sample()
        val line = DealCodec.encodeDeal(alert)
        assertTrue(line.startsWith("{"))
        assertTrue(line.contains("\"t\":\"deal\""))
        assertEquals(Protocol.MessageType.DEAL, DealCodec.typeOf(line))

        val decoded = DealCodec.decodeDeal(line)
        assertNotNull(decoded)
        decoded!!
        assertEquals(alert.id, decoded.id)
        assertEquals(alert.aptName, decoded.aptName)
        assertEquals(alert.askingWon, decoded.askingWon)
        assertEquals(alert.baseWon, decoded.baseWon)
        assertEquals(alert.baseDate, decoded.baseDate)
        assertEquals(alert.diffWon, decoded.diffWon)
        assertEquals(alert.diffPct, decoded.diffPct, 0.001)
        assertEquals(alert.review, decoded.review)
        assertEquals(alert.sampleCount, decoded.sampleCount)
        assertEquals(alert.recentTrades, decoded.recentTrades)
    }

    @Test
    fun `v1_5 위치가 알림 JSON 을 거쳐도 그대로다`() {
        val alert = DealAlert.sample().copy(location = "경기 용인시 수지구 상현동")
        val line = DealCodec.encodeDeal(alert)
        assertTrue("위치 키가 빠졌다: $line", line.contains("\"loc\":\"경기 용인시 수지구 상현동\""))
        val decoded = DealCodec.decodeDeal(line)!!
        assertEquals("경기 용인시 수지구 상현동", decoded.location)
        assertEquals("경기 용인시 수지구 상현동", decoded.locationLine())
    }

    @Test
    fun `v1_5 위치 키가 없는 예전 알림도 읽힌다`() {
        val legacy = DealCodec.encodeDeal(DealAlert.sample()).replace(Regex("\"loc\":\"[^\"]*\","), "")
        assertTrue("loc 키를 지우지 못했다", !legacy.contains("\"loc\""))
        val decoded = DealCodec.decodeDeal(legacy)
        assertNotNull(decoded)
        assertEquals("", decoded!!.location)
        assertEquals("", decoded.locationLine())
        assertEquals(DealAlert.sample().aptName, decoded.aptName)
    }

    @Test
    fun `v1_5 음성 안내가 시·구·동을 함께 읽는다`() {
        val alert = DealAlert.sample().copy(aptName = "청라자이", location = "인천 서해구 청라동", pyeong = 59)
        val spoken = alert.speakText()
        assertTrue(spoken, spoken.startsWith("급매 알림. 인천 서해구 청라동. 청라자이. 59평형."))
        assertTrue(spoken, spoken.contains("매물 7억 9,500만원"))
        assertTrue(spoken, spoken.contains("6.5퍼센트 낮음"))
        // 급락 모드는 제목·가격 이름이 다르다
        val drop = DealAlert.sampleDrop().copy(location = "인천 서해구 청라동")
        assertTrue(drop.speakText().startsWith("실거래 급락 알림. 인천 서해구 청라동. 청라자이."))
        assertTrue(drop.speakText().contains("최근 3개월 최저 실거래 6억원"))
        // 위치가 없으면 읽지 않는다 (문장이 자연스럽게 이어진다)
        assertTrue(alert.copy(location = "").speakText().startsWith("급매 알림. 청라자이."))
    }

    @Test
    fun `특수문자가 들어간 단지명도 깨지지 않는다`() {
        val alert = DealAlert.sample().copy(aptName = "역삼 \"자이\" & 래미안", review = "줄바꿈\n포함 · 5,000만원 낮음")
        val decoded = DealCodec.decodeDeal(DealCodec.encodeDeal(alert))!!
        assertEquals("역삼 \"자이\" & 래미안", decoded.aptName)
        assertEquals("줄바꿈\n포함 · 5,000만원 낮음", decoded.review)
    }

    @Test
    fun `HUD 표시 문자열`() {
        val alert = DealAlert.sample()
        assertEquals("35평형 · 84.97㎡", alert.areaLine())
        assertEquals("7억 9,500만원", alert.priceText())
        assertTrue(alert.comparisonLine().contains("6.5%"))
        assertTrue(alert.comparisonLine().startsWith("2026.11.18 실거래 8억 5,000만원 대비"))
        assertTrue(alert.comparisonLine().contains("5,500만원(6.5%) 낮음"))
    }

    @Test
    fun `상태 메시지`() {
        val line = DealCodec.encodeStatus(ScanStatus(scanLabel = "1일", count = 3, message = "정상"))
        assertEquals(Protocol.MessageType.STATUS, DealCodec.typeOf(line))
        val status = DealCodec.decodeStatus(line)!!
        assertEquals("1일", status.scanLabel)
        assertEquals(3, status.count)
        assertEquals("정상", status.message)
        assertNull(DealCodec.decodeDeal(line))
    }

    @Test
    fun `안경에서 보내는 메시지`() {
        assertEquals(Protocol.MessageType.HELLO, DealCodec.typeOf(DealCodec.encodeHello()))
        assertEquals(Protocol.MessageType.NEXT, DealCodec.typeOf(DealCodec.encodeNext()))
        val ack = DealCodec.encodeAck("abc")
        assertEquals(Protocol.MessageType.ACK, DealCodec.typeOf(ack))
        assertTrue(ack.contains("\"id\":\"abc\""))
        assertEquals(Protocol.MessageType.CLEAR, DealCodec.typeOf(DealCodec.encodeClear()))
    }

    @Test
    fun `바로가기 링크`() {
        assertEquals("https://m.land.naver.com/search/result/%EC%97%AD%EC%82%BC%EC%9E%90%EC%9D%B4", DealLinks.naverLand("역삼자이"))
        assertEquals("https://hogangnono.com/search?q=%EC%97%AD%EC%82%BC%EC%9E%90%EC%9D%B4", DealLinks.hogangnono("역삼자이"))
        assertTrue(DealLinks.naverBlog("역삼자이").contains("%EA%B8%89%EB%A7%A4"))  // "급매"
        // 띄어쓰기는 %20 으로
        assertEquals("https://hogangnono.com/search?q=%EC%97%AD%EC%82%BC%20%EC%9E%90%EC%9D%B4", DealLinks.hogangnono("역삼 자이"))
    }
}
