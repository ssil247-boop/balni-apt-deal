package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.model.RegionCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 국토교통부 실거래가 클라이언트 — **상세 API 0건 → 일반 API fallback** 과
 * **2026 인천 개편 코드(옛 28260 → 서해구 28275 + 검단구 28290)** 를 실제 호출 없이 검증한다.
 *
 * 2026-12 실측: 옛 인천 서구 28260 은 2022~2026년 전 구간 totalCount=0 이었고,
 * 서해구 28275(294건)·검단구 28290(267건)에 데이터가 있었다. 일반 API 는 사용자 키에
 * 활용신청이 없어 SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30) 이 돌아왔다.
 */
private fun item(name: String, area: Double, manWon: String, y: Int, m: Int, d: Int): String =
    "<item><aptNm>$name</aptNm><excluUseAr>$area</excluUseAr><dealAmount>$manWon</dealAmount>" +
        "<dealYear>$y</dealYear><dealMonth>$m</dealMonth><dealDay>$d</dealDay><floor>5</floor>" +
        "<umdNm>청라동</umdNm><buildYear>2016</buildYear><cdealType> </cdealType><cdealDay> </cdealDay></item>"

private fun okPage(items: List<String>, total: Int = items.size): String =
    """<?xml version="1.0" encoding="utf-8"?><response><header><resultCode>000</resultCode>""" +
        """<resultMsg>OK</resultMsg></header><body><items>${items.joinToString("")}</items>""" +
        """<numOfRows>1000</numOfRows><pageNo>1</pageNo><totalCount>$total</totalCount></body></response>"""

private const val NOT_REGISTERED =
    """<?xml version="1.0" encoding="UTF-8"?><OpenAPI_ServiceResponse><cmmMsgHeader>""" +
        """<errMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</errMsg><returnAuthMsg>등록되지 않은 서비스키</returnAuthMsg>""" +
        """<returnReasonCode>30</returnReasonCode></cmmMsgHeader></OpenAPI_ServiceResponse>"""

private const val BAD_PARAM =
    """<?xml version="1.0" encoding="utf-8"?><response><header><resultCode>22</resultCode>""" +
        """<resultMsg>LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR</resultMsg></header><body>""" +
        """<items/><numOfRows>1000</numOfRows><pageNo>1</pageNo><totalCount>0</totalCount></body></response>"""

class MolitTradeClientTest {

    /** URL 로 응답을 골라 주는 가짜 전송 계층 */
    private class FakeTransport(
        private val detail: (String) -> String,
        private val general: (String) -> String = { okPage(emptyList()) }
    ) : MolitTradeClient.Transport {
        val calls = ArrayList<String>()
        override fun get(url: String): Result<String> {
            calls.add(url)
            val code = Regex("LAWD_CD=(\\d{5})").find(url)?.groupValues?.get(1).orEmpty()
            val body = if (url.contains("RTMSDataSvcAptTradeDev")) detail(code) else general(code)
            return Result.success(body)
        }
    }

    @Test
    fun `상세 API 가 데이터를 주면 그대로 쓴다`() {
        val transport = FakeTransport(detail = {
            okPage(listOf(item("청라자이", 84.97, "61,000", 2026, 11, 12)))
        })
        val client = MolitTradeClient("KEY", transport)
        val data = client.month("28275", "202511")
        assertTrue(data.ok)
        assertEquals(1, data.records.size)
        assertEquals(MolitTradeClient.Endpoint.DETAIL, data.endpoint)
        assertFalse(data.fallback)
        assertEquals(610_000_000L, data.records.first().dealAmountWon)
        // 일반 API 는 부르지 않는다
        assertEquals(1, transport.calls.count { it.contains("RTMSDataSvcAptTradeDev") })
        assertEquals(0, transport.calls.count { it.contains("/RTMSDataSvcAptTrade/") })
    }

    @Test
    fun `상세 API 가 0건이면 일반 실거래가 API 로 자동 fallback 한다`() {
        val transport = FakeTransport(
            detail = { okPage(emptyList()) },
            general = { okPage(listOf(item("루원시티", 84.97, "58,000", 2026, 11, 3))) }
        )
        val client = MolitTradeClient("KEY", transport)
        val data = client.month("28185", "202511")
        assertTrue(data.ok)
        assertEquals(1, data.records.size)
        assertEquals(MolitTradeClient.Endpoint.GENERAL, data.endpoint)
        assertTrue(data.fallback)
        assertTrue(data.note!!.contains("일반 실거래가 API"))
        assertTrue(client.usedFallback)
    }

    @Test
    fun `일반 API 활용신청이 없으면 이유를 남긴다 (실측 code 30)`() {
        val transport = FakeTransport(detail = { okPage(emptyList()) }, general = { NOT_REGISTERED })
        val client = MolitTradeClient("KEY", transport)
        val data = client.month("28185", "202510")
        assertTrue(data.records.isEmpty())
        assertTrue(data.ok)                                   // 상세 응답 자체는 정상(0건)
        assertTrue(data.note!!.contains("활용신청"))
        assertTrue(client.lastNote!!.contains("활용신청"))
    }

    @Test
    fun `옛 인천 서구 28260 은 서해구·검단구로 펼쳐 조회한다`() {
        // 폐지 코드 28260 은 두 API 모두 0건 — 실제 서버가 그렇게 답한다
        val transport = FakeTransport(
            detail = { code ->
                when (code) {
                    "28275" -> okPage(listOf(item("청라자이", 84.97, "60,000", 2025, 10, 2)))
                    "28290" -> okPage(
                        listOf(
                            item("검단힐스테이트", 84.97, "32,000", 2025, 10, 1),
                            item("마전동풍림", 59.92, "27,500", 2025, 10, 5)
                        )
                    )
                    else -> okPage(emptyList())
                }
            }
        )
        val client = MolitTradeClient("KEY", transport)
        val data = client.month("28260", "202510")
        assertTrue(data.ok)
        assertEquals(3, data.records.size)
        assertEquals(setOf("청라자이", "검단힐스테이트", "마전동풍림"), data.records.map { it.aptName }.toSet())
        assertTrue(data.note!!.contains("28260"))
        assertTrue(data.note!!.contains("서해구"))
        assertTrue(data.note!!.contains("검단구"))
        // 실제 요청은 새 코드로만 나간다
        assertTrue(transport.calls.none { it.contains("LAWD_CD=28260") })
        assertTrue(transport.calls.any { it.contains("LAWD_CD=28275") })
        assertTrue(transport.calls.any { it.contains("LAWD_CD=28290") })
    }

    @Test
    fun `옛 인천 중구 28110 은 제물포구와 영종구로 펼친다`() {
        assertEquals(listOf("28125", "28155"), RegionCatalog.aliasesOf("28110"))
        val transport = FakeTransport(detail = { code ->
            when (code) {
                "28125" -> okPage(listOf(item("송림동주공", 59.92, "22,000", 2025, 10, 7)))
                "28155" -> okPage(listOf(item("영종하늘도시", 84.97, "45,000", 2025, 10, 8)))
                else -> okPage(emptyList())
            }
        })
        val data = MolitTradeClient("KEY", transport).month("28110", "202510")
        assertEquals(2, data.records.size)
        assertTrue(data.note!!.contains("제물포구"))
    }

    @Test
    fun `두 API 모두 실패하면 실패로 알린다`() {
        val transport = FakeTransport(detail = { BAD_PARAM }, general = { NOT_REGISTERED })
        val data = MolitTradeClient("KEY", transport).month("28185", "202510")
        assertFalse(data.ok)
        assertTrue(data.records.isEmpty())
        assertTrue(data.note!!.contains("실거래가"))
        assertTrue(data.describe().isNotBlank())
    }

    @Test
    fun `같은 달을 두 번 부르면 캐시를 쓴다`() {
        val transport = FakeTransport(detail = { okPage(listOf(item("청라자이", 84.97, "60,000", 2026, 11, 2))) })
        val client = MolitTradeClient("KEY", transport)
        client.month("28275", "202511")
        val before = transport.calls.size
        client.month("28275", "202511")
        assertEquals(before, transport.calls.size)
    }

    @Test
    fun `1000건을 넘으면 다음 페이지를 이어 받는다`() {
        val first = (1..1000).map { item("단지$it", 84.97, "60,000", 2026, 11, 1) }
        val transport = object : MolitTradeClient.Transport {
            override fun get(url: String): Result<String> {
                val page = Regex("pageNo=(\\d+)").find(url)?.groupValues?.get(1)?.toInt() ?: 1
                return Result.success(
                    if (page == 1) okPage(first, total = 1200)
                    else okPage((1..200).map { item("추가$it", 84.97, "60,000", 2026, 11, 1) }, total = 1200)
                )
            }
        }
        val data = MolitTradeClient("KEY", transport).month("28275", "202511")
        assertEquals(1200, data.records.size)
    }
}
