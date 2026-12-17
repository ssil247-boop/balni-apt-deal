package com.balni.aptdeal.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.9 — **페이지네이션 누락 수정** 검증.
 *
 * v1.8 까지 [ApiClients.fetchRtmsMonth] 는 `pageNo = 1` 만 읽었다. 한 달 거래가 1,000건을 넘는 구는
 * 뒤 페이지가 통째로 잘려 기준 실거래가가 흔들렸다(성실님: 「실거래가 틀려」).
 * 이제 `totalCount` 를 보고 **최대 10페이지**까지 이어 받는다.
 */
class RtmsPaginationTest {

    private fun item(name: String, manWon: Int, day: Int) =
        "<item><aptNm>$name</aptNm><excluUseAr>84.97</excluUseAr><dealAmount>$manWon</dealAmount>" +
            "<dealYear>2026</dealYear><dealMonth>12</dealMonth><dealDay>$day</dealDay><floor>7</floor>" +
            "<umdNm>청라동</umdNm><buildYear>2016</buildYear><cdealType> </cdealType>" +
            "<dealingGbn>중개거래</dealingGbn></item>"

    private fun page(pageNo: Int, items: List<String>, total: Int): String =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?><response><header><resultCode>000</resultCode>" +
            "<resultMsg>OK</resultMsg></header><body><items>${items.joinToString("")}</items>" +
            "<numOfRows>1000</numOfRows><pageNo>$pageNo</pageNo><totalCount>$total</totalCount></body></response>"

    @Test
    fun `totalCount 가 남아 있으면 다음 페이지까지 이어 받는다`() {
        val requests = ArrayList<String>()
        val result = ApiClients.fetchRtmsMonth("KEY", "28275", "202612", request = { url ->
            requests.add(url)
            val pageNo = Regex("pageNo=(\\d+)").find(url)!!.groupValues[1].toInt()
            val count = if (pageNo < 3) 5 else 2
            Result.success(page(pageNo, (1..count).map { item("단지$pageNo-$it", 60_000 + pageNo, it) }, total = 12))
        })

        assertTrue(result.isSuccess)
        assertEquals(12, result.getOrThrow().records.size)
        assertEquals(3, requests.size)
        assertEquals(listOf(1, 2, 3), requests.map { Regex("pageNo=(\\d+)").find(it)!!.groupValues[1].toInt() })
    }

    @Test
    fun `totalCount 를 채우면 더 부르지 않는다`() {
        val requests = ArrayList<String>()
        val result = ApiClients.fetchRtmsMonth("KEY", "28275", "202612", request = { url ->
            requests.add(url)
            Result.success(page(1, (1..1000).map { item("단지$it", 60_000, 1) }, total = 1000))
        })
        assertEquals(1000, result.getOrThrow().records.size)
        assertEquals(1, requests.size)
    }

    @Test
    fun `아무리 커도 최대 10페이지까지만 받는다`() {
        val requests = ArrayList<String>()
        val result = ApiClients.fetchRtmsMonth("KEY", "28275", "202612", request = { url ->
            requests.add(url)
            val pageNo = Regex("pageNo=(\\d+)").find(url)!!.groupValues[1].toInt()
            Result.success(page(pageNo, listOf(item("단지$pageNo", 60_000, 1)), total = 100_000))
        })
        assertEquals(ApiClients.MAX_RTMS_PAGES, requests.size)
        assertEquals(10, requests.size)
        assertEquals(10, result.getOrThrow().records.size)
        // 잘렸다는 사실은 totalCount 로 알 수 있다 (화면·로그용)
        assertEquals(100_000, result.getOrThrow().totalCount)
    }

    @Test
    fun `첫 페이지가 오류 응답이면 다음 장을 부르지 않는다`() {
        val requests = ArrayList<String>()
        val result = ApiClients.fetchRtmsMonth("KEY", "28275", "202612", request = { url ->
            requests.add(url)
            Result.success(
                "<?xml version=\"1.0\"?><response><header><resultCode>30</resultCode>" +
                    "<resultMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</resultMsg></header>" +
                    "<body><items/><totalCount>0</totalCount></body></response>"
            )
        })
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().errorMessage()!!.contains("활용신청"))
        assertEquals(1, requests.size)
    }

    @Test
    fun `중간 페이지가 실패해도 받은 만큼 돌려준다`() {
        val result = ApiClients.fetchRtmsMonth("KEY", "28275", "202612", request = { url ->
            val pageNo = Regex("pageNo=(\\d+)").find(url)!!.groupValues[1].toInt()
            if (pageNo == 2) Result.failure(java.io.IOException("timeout"))
            else Result.success(page(pageNo, (1..5).map { item("단지$it", 60_000, 1) }, total = 12))
        })
        assertTrue(result.isSuccess)
        assertEquals(5, result.getOrThrow().records.size)
    }
}
