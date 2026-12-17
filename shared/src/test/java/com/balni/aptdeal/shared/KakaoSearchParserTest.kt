package com.balni.aptdeal.shared

import com.balni.aptdeal.shared.parse.KakaoSearchParser
import com.balni.aptdeal.shared.parse.NaverBlogParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 카카오/다음 **공식 검색 API** 응답 파싱·가격 추출 시뮬레이션.
 * 실제 응답 모양(documents[].title/contents/url/blogname/datetime)을 그대로 넣고
 * 네이버 파서와 같은 경로(호가 추출·평형 필터)로 이어지는지 확인한다.
 */
class KakaoSearchParserTest {

    private val blogJson = """
        {
          "documents": [
            {
              "title": "<b>청라자이</b> 44평 급매 나왔습니다",
              "contents": "청라자이 44평 B타입 <b>6억</b> 급매. 최근 실거래 6억 1,000만원 대비 낮습니다. &quot;급하신 분&quot; 연락 주세요.",
              "url": "https://blog.example.com/chunra/1",
              "blogname": "인천부동산",
              "datetime": "2026-12-10T09:30:00.000+09:00"
            },
            {
              "title": "청라자이 34평 시세",
              "contents": "34평은 7억 1,000만원 정도입니다. 34평 매물 있습니다.",
              "url": "https://blog.example.com/chunra/2",
              "blogname": "청라주민",
              "datetime": "2026-12-08T18:05:00.000+09:00"
            }
          ],
          "meta": {"total_count": 2, "pageable_count": 2, "is_end": true}
        }
    """.trimIndent()

    @Test
    fun `카카오 블로그 응답을 글 목록으로 읽는다`() {
        val docs = KakaoSearchParser.parseBlog(blogJson)
        assertEquals(2, docs.size)
        val first = docs.first()
        assertEquals("청라자이 44평 급매 나왔습니다", first.title)          // <b> 제거
        assertFalse(first.description.contains("<b>"))
        assertTrue(first.description.contains("\"급하신 분\""))              // &quot; 해제
        assertEquals("인천부동산", first.blogger)
        assertEquals("20261210", first.postDate)                             // 네이버와 같은 날짜 모양
        assertEquals("https://blog.example.com/chunra/1", first.link)
    }

    @Test
    fun `카카오 응답의 호가를 그대로 뽑아 쓸 수 있다`() {
        val docs = KakaoSearchParser.parseBlog(blogJson)
        // 44평(전용 약 107.6㎡) 글의 호가 = 6억원
        val prices = NaverBlogParser.pricesForArea(docs, 107.6, 44)
        assertNotNull(prices)
        assertTrue(prices!!.contains(600_000_000L))
        // 34평 글만 골라도 다른 평형 호가가 섞이지 않는다
        val mid = NaverBlogParser.pricesForArea(docs, 84.97, 35)
        assertNotNull(mid)
        assertEquals(listOf(710_000_000L), mid)
        // 급매 글에서 가장 낮은 금액
        assertEquals(600_000_000L, NaverBlogParser.lowestMentionedPrice(docs))
    }

    @Test
    fun `웹 문서 검색 응답도 같은 모양으로 읽는다`() {
        val webJson = """
            {"documents":[{"title":"청라자이 급매","contents":"44평 6억","url":"https://cafe.example.com/1","datetime":"2026-12-01T10:00:00.000+09:00"}],"meta":{"total_count":1}}
        """.trimIndent()
        val docs = KakaoSearchParser.parseWeb(webJson)
        assertEquals(1, docs.size)
        assertEquals("청라자이 급매", docs.first().title)
        assertEquals("20261201", docs.first().postDate)
        assertEquals("", docs.first().blogger)
    }

    @Test
    fun `오류 응답을 사람이 읽는 문구로 바꾼다`() {
        val unauthorized = """{"errorType":"Unauthorized","message":"invalid api key"}"""
        assertNotNull(KakaoSearchParser.errorMessage(unauthorized))
        assertTrue(KakaoSearchParser.errorMessage(unauthorized)!!.contains("카카오 REST API 키"))
        assertFalse(KakaoSearchParser.isSuccess(unauthorized))

        val limit = """{"errorType":"LimitExceeded","message":"quota exceeded"}"""
        assertTrue(KakaoSearchParser.errorMessage(limit)!!.contains("호출 한도"))

        assertNull(KakaoSearchParser.errorMessage(blogJson))
        assertTrue(KakaoSearchParser.isSuccess(blogJson))
    }

    @Test
    fun `빈 응답·깨진 JSON 은 빈 목록`() {
        assertTrue(KakaoSearchParser.parseBlog("").isEmpty())
        assertTrue(KakaoSearchParser.parseBlog("not json").isEmpty())
        assertTrue(KakaoSearchParser.parseBlog("""{"documents":[]}""").isEmpty())
        assertEquals("", KakaoSearchParser.normalizeDate(""))
        assertEquals("", KakaoSearchParser.normalizeDate("2026-12"))
    }

    @Test
    fun `문서에 제목·본문·주소가 모두 없으면 버린다`() {
        val json = """{"documents":[{"title":"","contents":"","url":""},{"title":"ok","contents":"6억","url":"https://x"}]}"""
        val docs = KakaoSearchParser.parseBlog(json)
        assertEquals(1, docs.size)
        assertEquals("ok", docs.first().title)
    }
}
