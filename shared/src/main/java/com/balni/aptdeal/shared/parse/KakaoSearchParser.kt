package com.balni.aptdeal.shared.parse

/**
 * 카카오/다음 **공식 검색 API**(`dapi.kakao.com/v2/search/blog`, `/v2/search/web`) 응답 파서.
 *
 * 응답 모양:
 * ```json
 * {"documents":[{"title":"<b>청라자이</b> 급매","contents":"44평 6억...","url":"https://...",
 *                "blogname":"...","datetime":"2026-12-10T09:00:00.000+09:00"}],
 *  "meta":{"total_count":123,"is_end":false}}
 * ```
 * 네이버 파서와 같은 [BlogSnippet] 으로 바꿔, 호가 추출·후기 요약 로직을 그대로 쓴다.
 * 강조 태그(`<b>`)와 HTML 엔티티는 [NaverBlogParser.stripHtml] 로 지운다.
 */
object KakaoSearchParser {

    /** 블로그 검색 결과 → 글 목록 */
    fun parseBlog(json: String): List<BlogSnippet> = parseDocuments(json)

    /** 웹 문서 검색 결과 → 글 목록 (`contents` 대신 `contents`/`title` 만 온다) */
    fun parseWeb(json: String): List<BlogSnippet> = parseDocuments(json)

    private fun parseDocuments(json: String): List<BlogSnippet> {
        val root = runCatching { MiniJson.parseObject(json) }.getOrNull() ?: return emptyList()
        return root["documents"].asList().mapNotNull { node ->
            val m = node.asMap() ?: return@mapNotNull null
            val title = NaverBlogParser.stripHtml(m.str("title"))
            val contents = NaverBlogParser.stripHtml(m.str("contents"))
            val url = m.str("url")
            if (title.isBlank() && contents.isBlank() && url.isBlank()) return@mapNotNull null
            BlogSnippet(
                title = title,
                description = contents,
                blogger = NaverBlogParser.stripHtml(m.str("blogname")),
                postDate = normalizeDate(m.str("datetime")),
                link = url
            )
        }
    }

    /** `2026-12-10T09:00:00.000+09:00` → `20261210` (네이버 응답과 같은 모양) */
    fun normalizeDate(datetime: String): String {
        val raw = datetime.trim()
        if (raw.isEmpty()) return ""
        val digits = raw.take(10).replace("-", "")
        return if (digits.length == 8 && digits.all { it.isDigit() }) digits else ""
    }

    /**
     * 카카오 오류 응답 — 예: `{"errorType":"Unauthorized","message":"invalid api key"}`.
     * 정상 응답이면 null.
     */
    fun errorMessage(json: String): String? {
        val root = runCatching { MiniJson.parseObject(json) }.getOrNull() ?: return null
        val type = root.str("errorType")
        val message = root.str("message")
        if (type.isBlank() && message.isBlank()) return null
        return when {
            type.contains("Unauthorized", true) || message.contains("api key", true) ->
                "카카오 REST API 키가 올바르지 않습니다 (KakaoAK 인증 실패)"
            type.contains("Forbidden", true) ->
                "카카오 검색 API 사용 권한이 없습니다 — developers.kakao.com 에서 '검색' 사용 설정을 확인하세요"
            type.contains("Limit", true) || message.contains("quota", true) ->
                "카카오 API 호출 한도를 넘었습니다. 잠시 후 다시 시도하세요."
            else -> "카카오 API 오류: ${type.ifBlank { message }}"
        }
    }

    /** 응답이 정상 문서 목록인가 (오류 응답 구분용) */
    fun isSuccess(json: String): Boolean {
        val root = runCatching { MiniJson.parseObject(json) }.getOrNull() ?: return false
        return root.containsKey("documents")
    }
}
