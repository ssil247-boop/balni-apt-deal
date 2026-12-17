package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.calc.TradeRecord
import com.balni.aptdeal.shared.parse.BlogSnippet
import com.balni.aptdeal.shared.parse.MiniJson
import com.balni.aptdeal.shared.parse.NaverBlogParser
import com.balni.aptdeal.shared.parse.RtmsXmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ParserTest {

    private val naverJson = """
    {
      "lastBuildDate": "Thu, 17 Dec 2026 10:00:00 +0900",
      "total": 2,
      "start": 1,
      "display": 2,
      "items": [
        {
          "title": "[급매] <b>역삼자이</b> 34평 매매 8억5,000만원",
          "link": "https://blog.naver.com/a/1",
          "description": "실거주 후기 남깁니다. 지하철역 도보 5분이고 단지가 <b>조용</b>합니다. 주차 넉넉하고 관리 상태 좋습니다. 매매가 8억 5,000만원 급매로 나왔습니다.",
          "bloggername": "부동산일기",
          "postdate": "20261215"
        },
        {
          "title": "역삼자이 24평 6억2천 급매",
          "link": "https://blog.naver.com/b/2",
          "description": "24평형 6억2천만원 급매물. 학군 무난하고 교통 편리합니다.",
          "bloggername": "집주인",
          "postdate": "20261210"
        }
      ]
    }
    """.trimIndent()

    @Test
    fun `블로그 스니펫 HTML 태그 제거`() {
        val items = NaverBlogParser.parseItems(naverJson)
        assertEquals(2, items.size)
        assertEquals("[급매] 역삼자이 34평 매매 8억5,000만원", items[0].title)
        assertFalse(items[0].title.contains("<b>"))
        assertEquals("부동산일기", items[0].blogger)
        assertEquals("20261215", items[0].postDate)
        assertTrue(items[0].description.contains("실거주 후기"))
    }

    @Test
    fun `스니펫에서 호가를 뽑는다`() {
        val items = NaverBlogParser.parseItems(naverJson)
        val first = NaverBlogParser.extractPrices(items[0].text)
        assertTrue(first.any { it.priceWon == 850_000_000L })
        assertEquals(850_000_000L, NaverBlogParser.lowestMentionedPrice(listOf(items[0])))
        // 두 번째 글: "6억2천" → 6억 2,000만 = 620,000,000
        assertEquals(620_000_000L, NaverBlogParser.lowestMentionedPrice(listOf(items[1])))
        // 두 글 중 가장 낮은 급매 호가
        assertEquals(620_000_000L, NaverBlogParser.lowestMentionedPrice(items))
    }

    @Test
    fun `금액이 없거나 이상한 숫자는 호가로 보지 않는다`() {
        assertTrue(NaverBlogParser.extractPrices("34평 15층 남향, 역까지 5분").isEmpty())
        assertTrue(NaverBlogParser.extractPrices("").isEmpty())
        // 너무 작은 금액(300만원)·너무 큰 금액은 버린다
        assertTrue(NaverBlogParser.extractPrices("보증금 300만원").isEmpty())
        assertTrue(NaverBlogParser.extractPrices("상가 120억").isEmpty())
    }

    @Test
    fun `억과 만을 한 번에 읽는다 - 8억5천`() {
        val prices = NaverBlogParser.extractPrices("8억5천 급매, 8억 5,000만원, 85,000만원")
        assertEquals(listOf(850_000_000L), prices.map { it.priceWon }.distinct())
    }

    @Test
    fun `실거주 후기 한 줄 요약`() {
        val items = NaverBlogParser.parseItems(naverJson)
        val line = NaverBlogParser.pickReviewLine(items, complexName = "역삼자이")
        assertTrue(line.isNotEmpty())
        assertTrue(line.length <= 60)
        assertFalse(line.contains("<b>"))
        assertFalse(line.contains("역삼자이"))
        val detail = NaverBlogParser.reviewDetail(items, complexName = "역삼자이")
        assertTrue(detail.isNotEmpty())
        assertTrue(detail.length <= 240)
    }

    @Test
    fun `이미지 검색 첫 결과`() {
        val json = """{"items":[{"title":"평면도","link":"https://img.example/plan.png","thumbnail":"https://img.example/thumb.png"}]}"""
        assertEquals("https://img.example/plan.png", NaverBlogParser.firstImageLink(json))
        assertEquals("https://img.example/thumb.png", NaverBlogParser.firstImageThumbnail(json))
        assertEquals("", NaverBlogParser.firstImageLink("{\"items\":[]}"))
    }

    @Test
    fun `MiniJson 기본 파싱`() {
        val map = MiniJson.parseObject("""{"a":"x","b":12.5,"c":true,"d":null,"e":[1,2],"f":{"g":"한글 \"인용\""}}""")!!
        assertEquals("x", map["a"])
        assertEquals(12.5, map["b"] as Double, 0.0)
        assertEquals(true, map["c"])
        assertNull(map["d"])
        assertEquals(2, (map["e"] as List<*>).size)
        assertEquals("한글 \"인용\"", ((map["f"] as Map<*, *>)["g"]))
        // 이스케이프 왕복
        val quoted = MiniJson.quote("줄\n바꿈 \"따옴표\"")
        assertEquals("줄\n바꿈 \"따옴표\"", MiniJson.parse(quoted))
    }

    // ── 국토교통부 XML ──────────────────────────────────────────────

    private val rtmsXml = """
    <response>
      <header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header>
      <body>
        <items>
          <item>
            <aptNm>역삼자이</aptNm>
            <excluUseAr>84.97</excluUseAr>
            <dealAmount>86,000</dealAmount>
            <dealYear>2026</dealYear><dealMonth>11</dealMonth><dealDay>18</dealDay>
            <floor>12</floor><umdNm>역삼동</umdNm><buildYear>2008</buildYear>
            <cdealType></cdealType><cdealDay></cdealDay>
          </item>
          <item>
            <aptNm>역삼자이</aptNm>
            <excluUseAr>59.92</excluUseAr>
            <dealAmount>62,000</dealAmount>
            <dealYear>2026</dealYear><dealMonth>10</dealMonth><dealDay>2</dealDay>
            <floor>5</floor><umdNm>역삼동</umdNm><buildYear>2008</buildYear>
          </item>
          <item>
            <aptNm>역삼자이</aptNm>
            <excluUseAr>84.97</excluUseAr>
            <dealAmount>80,000</dealAmount>
            <dealYear>2026</dealYear><dealMonth>9</dealMonth><dealDay>9</dealDay>
            <cdealType>O</cdealType><cdealDay>2026-09-20</cdealDay>
          </item>
        </items>
        <numOfRows>100</numOfRows><pageNo>1</pageNo><totalCount>3</totalCount>
      </body>
    </response>
    """.trimIndent()

    @Test
    fun `실거래가 XML 파싱`() {
        val page = RtmsXmlParser.parse(rtmsXml)
        assertTrue(page.ok)
        assertEquals(3, page.totalCount)
        assertEquals(3, page.records.size)

        val first: TradeRecord = page.records[0]
        assertEquals("역삼자이", first.aptName)
        assertEquals(84.97, first.excluUseAr, 0.001)
        assertEquals(860_000_000L, first.dealAmountWon)
        assertEquals(LocalDate.parse("2026-11-18"), first.dealDate)
        assertEquals(12, first.floor)
        assertEquals("역삼동", first.umdNm)
        assertEquals(2008, first.buildYear)
        assertFalse(first.canceled)

        assertEquals(620_000_000L, page.records[1].dealAmountWon)
        assertTrue(page.records[2].canceled)
    }

    @Test
    fun `실거래가 XML - 단지명 엔티티 복원`() {
        val xml = rtmsXml.replace("역삼자이", "역삼&amp;자이")
        assertEquals("역삼&자이", RtmsXmlParser.parse(xml).records.first().aptName)
    }

    @Test
    fun `data_go_kr 오류 응답`() {
        val xml = """
        <OpenAPI_ServiceResponse>
          <cmmMsgHeader>
            <errMsg>SERVICE ERROR</errMsg>
            <returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg>
            <returnReasonCode>30</returnReasonCode>
          </cmmMsgHeader>
        </OpenAPI_ServiceResponse>
        """.trimIndent()
        val page = RtmsXmlParser.parse(xml)
        assertFalse(page.ok)
        assertEquals("30", page.resultCode)
        assertTrue(page.errorMessage()!!.contains("활용신청"))
    }

    @Test
    fun `실거래가 JSON 응답도 읽는다`() {
        val json = """
        {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
          "body":{"items":{"item":[
            {"aptNm":"역삼자이","excluUseAr":"84.97","dealAmount":"86,000","dealYear":"2026","dealMonth":"11","dealDay":"18","floor":"12","umdNm":"역삼동","buildYear":"2008"}
          ]},"numOfRows":10,"pageNo":1,"totalCount":1}}}
        """.trimIndent()
        val page = RtmsXmlParser.parse(json)
        assertTrue(page.ok)
        assertEquals(1, page.records.size)
        assertEquals(860_000_000L, page.records.first().dealAmountWon)
    }

    @Test
    fun `계약월이 비어 있으면 요청한 달로 채운다`() {
        val xml = """
        <response><header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header>
        <body><items><item><aptNm>자이</aptNm><excluUseAr>84.97</excluUseAr>
        <dealAmount>86,000</dealAmount><dealYear>2026</dealYear><dealMonth>11</dealMonth><dealDay></dealDay>
        </item></items><totalCount>1</totalCount></body></response>
        """.trimIndent()
        val page = RtmsXmlParser.parse(xml, YearMonth.of(2026, 11))
        assertEquals(LocalDate.parse("2026-11-01"), page.records.first().dealDate)
    }

    @Test
    fun `빈 목록 응답`() {
        val xml = "<response><header><resultCode>000</resultCode><resultMsg>OK</resultMsg></header><body><items></items><totalCount>0</totalCount></body></response>"
        val page = RtmsXmlParser.parse(xml)
        assertTrue(page.ok)
        assertTrue(page.records.isEmpty())
        assertNull(page.errorMessage())
    }
}
