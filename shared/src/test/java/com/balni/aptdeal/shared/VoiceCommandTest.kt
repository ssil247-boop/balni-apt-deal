package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.voice.VoiceCommand
import com.balni.aptdeal.shared.voice.VoiceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.2 — 안경·폰 음성 명령 파서 검사.
 * 조사·띄어쓰기·문장부호가 붙은 실제 발화를 명령으로 바꾼다.
 */
class VoiceCommandTest {

    @Test
    fun `다음 매물`() {
        assertEquals(VoiceCommand.NEXT, VoiceCommandParser.parse("다음"))
        assertEquals(VoiceCommand.NEXT, VoiceCommandParser.parse("다음 매물"))
        assertEquals(VoiceCommand.NEXT, VoiceCommandParser.parse("다음 매물 좀 보여줘"))
        assertEquals(VoiceCommand.NEXT, VoiceCommandParser.parse("다음거!"))
    }

    @Test
    fun `상세 보기`() {
        assertEquals(VoiceCommand.DETAIL, VoiceCommandParser.parse("상세"))
        assertEquals(VoiceCommand.DETAIL, VoiceCommandParser.parse("자세히 보여줘"))
        assertEquals(VoiceCommand.DETAIL, VoiceCommandParser.parse("후기 보여 줘"))
    }

    @Test
    fun `요약 보기`() {
        assertEquals(VoiceCommand.SUMMARY, VoiceCommandParser.parse("요약"))
        assertEquals(VoiceCommand.SUMMARY, VoiceCommandParser.parse("간단히 보여줘"))
    }

    @Test
    fun `지금 한 번 스캔`() {
        assertEquals(VoiceCommand.SCAN, VoiceCommandParser.parse("스캔"))
        assertEquals(VoiceCommand.SCAN, VoiceCommandParser.parse("스캔해줘"))
        assertEquals(VoiceCommand.SCAN, VoiceCommandParser.parse("새로고침"))
        assertEquals(VoiceCommand.SCAN, VoiceCommandParser.parse("매물 찾기"))
    }

    @Test
    fun `매물 찾기 종료는 스캔보다 먼저 알아듣는다`() {
        assertEquals(VoiceCommand.STOP_SCAN, VoiceCommandParser.parse("매물 찾기 종료"))
        assertEquals(VoiceCommand.STOP_SCAN, VoiceCommandParser.parse("스캔 중지"))
        assertEquals(VoiceCommand.STOP_SCAN, VoiceCommandParser.parse("찾기 종료해줘"))
    }

    @Test
    fun `안경 연결 중지`() {
        assertEquals(VoiceCommand.STOP_CONNECT, VoiceCommandParser.parse("연결 중지"))
        assertEquals(VoiceCommand.STOP_CONNECT, VoiceCommandParser.parse("안경 연결 끊어줘"))
    }

    @Test
    fun `종료`() {
        assertEquals(VoiceCommand.CLOSE, VoiceCommandParser.parse("종료"))
        assertEquals(VoiceCommand.CLOSE, VoiceCommandParser.parse("닫아줘"))
    }

    @Test
    fun `업데이트 확인`() {
        assertEquals(VoiceCommand.UPDATE, VoiceCommandParser.parse("업데이트"))
        assertEquals(VoiceCommand.UPDATE, VoiceCommandParser.parse("업데이트 확인해줘"))
        assertEquals(VoiceCommand.UPDATE, VoiceCommandParser.parse("펌업"))
    }

    @Test
    fun `모르는 말은 UNKNOWN`() {
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommandParser.parse("오늘 날씨 어때"))
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommandParser.parse(""))
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommandParser.parse("   "))
    }

    @Test
    fun `여러 인식 후보 중 알아들은 것을 고른다`() {
        val candidates = listOf("영수증 출력", "다음 매물", "다음")
        assertEquals(VoiceCommand.NEXT, VoiceCommandParser.parseAny(candidates))
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommandParser.parseAny(listOf("음", "그거")))
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommandParser.parseAny(emptyList()))
    }

    @Test
    fun `정규화는 공백과 문장부호를 지운다`() {
        assertEquals("다음매물", VoiceCommandParser.normalize(" 다음, 매물! "))
        assertEquals("", VoiceCommandParser.normalize(" ... "))
    }

    @Test
    fun `명령마다 확인 문구와 프로토콜 키가 있다`() {
        assertEquals("next", VoiceCommand.NEXT.key)
        assertEquals(VoiceCommand.NEXT, VoiceCommand.fromKey("next"))
        assertEquals(VoiceCommand.UNKNOWN, VoiceCommand.fromKey("없는키"))
        assertEquals("다음 매물", VoiceCommand.NEXT.confirmation())
        assertTrue(VoiceCommand.DETAIL.confirmation().contains("상세"))
        assertTrue(VoiceCommand.SCAN.confirmation().isNotBlank())
        assertTrue(VoiceCommand.UPDATE.confirmation().contains("업데이트"))
        // 안경 화면 안에서 끝나는 동작
        assertTrue(VoiceCommand.NEXT.isHudAction)
        assertTrue(VoiceCommand.DETAIL.isHudAction)
        assertTrue(VoiceCommand.SUMMARY.isHudAction)
        assertTrue(!VoiceCommand.SCAN.isHudAction)
        assertTrue(!VoiceCommand.STOP_CONNECT.isHudAction)
    }
}
