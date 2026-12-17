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
        val line = DealCodec.encodeStatus(ScanStatus(scanLabel = "15분", count = 3, message = "정상"))
        assertEquals(Protocol.MessageType.STATUS, DealCodec.typeOf(line))
        val status = DealCodec.decodeStatus(line)!!
        assertEquals("15분", status.scanLabel)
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
