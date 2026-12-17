package com.balni.aptdeal.shared.parse

import com.balni.aptdeal.shared.calc.WonFormat

/** 네이버 블로그 검색 결과 한 건 (HTML 태그 제거 후) */
data class BlogSnippet(
    val title: String,
    val description: String,
    val blogger: String = "",
    val postDate: String = "",
    val link: String = ""
) {
    val text: String get() = "$title $description".trim()
}

/**
 * 네이버 **공식 검색 API**(`/v1/search/blog.json`) 응답 파서.
 *
 * - `title`/`description` 에 섞여 오는 `<b>` 강조 태그와 HTML 엔티티를 없앤다.
 * - 급매 글에서 언급된 **호가(매물가)** 를 뽑는다 — "8억 5,000", "8억5천", "8.5억", "85,000만원" 등.
 *   (공식 API 가 주는 글 본문 요약 안에서만 읽는다. 매물 사이트를 긁지 않는다.)
 */
object NaverBlogParser {

    /** 급매 글에서 뽑은 금액 하나 */
    data class PriceMention(val priceWon: Long, val sourceText: String)

    /** 현실적인 아파트 호가 범위 — 이 밖의 숫자는 금액으로 보지 않는다 */
    private const val MIN_WON = 30_000_000L      // 3,000만원
    private const val MAX_WON = 5_000_000_000L   // 50억원

    /**
     * 금액 **바로 앞**에서 보면 매매가가 아닌 낱말. (v1.7)
     *
     * `전세 3억`, `보증금 3억`, `대출 2억` 을 매매 호가로 읽으면 10억대 단지에 3억 급매가 있는 것처럼
     * 보인다(성실님 신고: "3억대라는데 네이버부동산에선 10억대").
     */
    private val NON_SALE_WORDS = listOf(
        "분양권프리미엄", "프리미엄", "반전세", "전세", "월세", "보증금", "보증",
        "대출", "융자", "실투자", "투자금", "계약금", "중도금", "잔금", "관리비"
    )

    /** 같은 문맥에서 이 낱말이 더 가까이 있으면 매매가로 본다. */
    private val SALE_WORDS = listOf("매매가", "매매", "급매", "시세", "호가", "매물", "분양가")

    /** 금액 앞을 몇 자까지 볼지 — "전세 3억" 의 키워드와 금액 사이 거리 */
    private const val CONTEXT_CHARS = 15

    /** 이 글자 뒤는 새 맥락으로 본다(다른 금액·괄호·줄바꿈). */
    private const val CONTEXT_BREAKS = "()[]{}·/\n,;:"

    fun parseItems(json: String): List<BlogSnippet> {
        val root = MiniJson.parseObject(json) ?: return emptyList()
        val items = root["items"].asList()
        return items.mapNotNull { node ->
            val m = node.asMap() ?: return@mapNotNull null
            BlogSnippet(
                title = stripHtml(m.str("title")),
                description = stripHtml(m.str("description")),
                blogger = stripHtml(m.str("bloggername")),
                postDate = m.str("postdate"),
                link = m.str("link")
            )
        }
    }

    /** `<b>`, `</b>`, `<br>`, `&quot;` 같은 태그·엔티티를 지운다. */
    fun stripHtml(raw: String): String {
        if (raw.isEmpty()) return ""
        val noTags = raw.replace(Regex("<[^>]*>"), "")
        val decoded = noTags
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
        return decoded.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * 글에서 금액을 뽑는다. 금액 뒤에 '만원/억' 이 붙은 것만 인정해
     * 층수·면적·날짜 같은 숫자를 금액으로 잘못 읽지 않게 한다.
     */
    fun extractPrices(text: String): List<PriceMention> {
        if (text.isBlank()) return emptyList()
        val normalized = text.replace('\u00A0', ' ')
        val mentions = ArrayList<PriceMention>()

        // 한 번의 스캔으로 읽는다 — "8억 5,000만" 을 억+만 따로 세어 두 번 잡?는 실수를 막기 위해
        //  ① 억(뒤에 만/천이 붙을 수 있음) ② 만원 단독  순서로 왼쪽부터 가장 길게 매칭한다.
        val pattern = Regex(
            "(?<![\\d,])(\\d{1,4})\\s*억(?:\\s*(\\d{1,4}(?:,\\d{3})*)\\s*(만|천)?)?" +
                "|(?<![\\d,])(\\d{1,3}(?:,\\d{3})+|\\d{4,6})\\s*만\\s*원?"
        )
        for (m in pattern.findAll(normalized)) {
            // v1.7 — 전세·보증금·대출 같은 금액은 매매 호가가 아니다
            if (isNonSaleAmount(normalized, m.range.first)) continue
            if (m.groupValues[1].isNotEmpty()) {
                val eok = m.groupValues[1].toLongOrNull() ?: continue
                var won = eok * 100_000_000L
                val tailRaw = m.groupValues[2].replace(",", "")
                if (tailRaw.isNotEmpty()) {
                    val tail = tailRaw.toLongOrNull() ?: 0L
                    won += if (m.groupValues[3] == "천") tail * 10_000_000L else tail * 10_000L
                }
                addMention(mentions, won, m.value)
            } else {
                val man = m.groupValues[4].replace(",", "").toLongOrNull() ?: continue
                addMention(mentions, man * 10_000L, m.value)
            }
        }
        return mentions.distinctBy { it.priceWon }
    }

    /**
     * 금액 앞 [CONTEXT_CHARS] 자 문맥만 보고 **매매가가 아닌 금액**인지 판단한다. (v1.7)
     *
     *  · `전세 3억` · `보증금 3억` · `대출 2억` · `융자 2억` · `계약금 1억` → 매매가 아님
     *  · `매매 8억 5,000 (전세 4억)` → `8억 5,000` 은 남고 `전세 4억` 만 빠진다
     *  · `전세 4억 매매 8억` → `8억` 은 매매가(더 가까운 낱말이 `매매`)
     *
     * 괄호·쉼표·줄바꿈 뒤는 새 문맥으로 본다(금액이 여럿 나열된 글에서 앞 금액의 낱말이
     * 다음 금액에 붙지 않게). 낱말과 금액 사이에 **다른 금액**이 있으면(「대출 2억 끼고 10억」)
     * 그 낱말은 앞 금액의 것이므로 이 금액은 매매가로 본다.
     */
    internal fun isNonSaleAmount(text: String, start: Int): Boolean {
        if (start <= 0) return false
        val from = maxOf(0, start - CONTEXT_CHARS)
        var window = text.substring(from, start)
        val cut = window.indexOfLast { it in CONTEXT_BREAKS }
        if (cut >= 0) window = window.substring(cut + 1)
        val nonSaleAt = NON_SALE_WORDS.maxOfOrNull { window.lastIndexOf(it) } ?: -1
        if (nonSaleAt < 0) return false
        // 낱말 뒤에 숫자가 있으면 그 낱말은 앞 금액를 꾸미는 말이다 — 이 금액은 매매가로 본다
        if (window.substring(nonSaleAt).any { it.isDigit() }) return false
        val saleAt = SALE_WORDS.maxOfOrNull { window.lastIndexOf(it) } ?: -1
        return nonSaleAt > saleAt
    }

    private fun addMention(list: MutableList<PriceMention>, won: Long, source: String) {
        if (won in MIN_WON..MAX_WON) list.add(PriceMention(won, source.trim()))
    }

    /**
     * 급매 글 여러 개에서 **가장 낮게 언급된 호가**를 고른다(급매 글은 낮은 값을 강조한다).
     * 금액이 하나도 없으면 null.
     */
    fun lowestMentionedPrice(snippets: List<BlogSnippet>): Long? =
        snippets.flatMap { extractPrices(it.text) }.minByOrNull { it.priceWon }?.priceWon

    /** "8억 5,000만원" 처럼 사람이 읽는 형태로 */
    fun describePrice(won: Long): String = WonFormat.format(won)

    /**
     * 실거주 후기 **한 줄 요약** — 후기 성격의 문장을 고르고 60자 안으로 자른다.
     * 후기다운 낱말이 있는 글을 먼저 보고, 없으면 첫 글의 첫 문장을 쓴다.
     */
    fun pickReviewLine(snippets: List<BlogSnippet>, complexName: String = "", maxChars: Int = 60): String {
        if (snippets.isEmpty()) return ""
        val keywords = listOf("실거주", "거주", "살아", "후기", "장점", "단점", "관리", "교통", "학군", "조용", "소음", "주차", "편의")
        val ranked = snippets.sortedByDescending { s ->
            keywords.count { s.text.contains(it) }
        }
        for (s in ranked) {
            val candidate = bestSentence(s.description.ifBlank { s.title }, keywords)
            val cleaned = scrub(candidate, complexName)
            if (cleaned.length >= 8) return truncate(cleaned, maxChars)
        }
        return truncate(scrub(snippets.first().description.ifBlank { snippets.first().title }, complexName), maxChars)
    }

    /** 상세 화면용 — 가장 긴 후기 글 2건을 붙인다 */
    fun reviewDetail(snippets: List<BlogSnippet>, complexName: String = "", maxChars: Int = 240): String {
        val lines = snippets
            .sortedByDescending { it.description.length }
            .take(2)
            .map { scrub(it.description.ifBlank { it.title }, complexName) }
            .filter { it.isNotBlank() }
        return truncate(lines.joinToString(" / "), maxChars)
    }

    /** 매물가·층수 같은 숫자 나열과 잡음 문자를 정리한다. */
    private fun scrub(text: String, complexName: String): String {
        var s = text
        if (complexName.isNotBlank()) s = s.replace(complexName, "")
        s = s.replace(Regex("[\\[\\]{}<>#*]+"), " ")
        s = s.replace(Regex("\\s+"), " ").trim()
        return s.trim(' ', '.', ',', '-', '·', ':')
    }

    private fun bestSentence(text: String, keywords: List<String>): String {
        val sentences = text.split(Regex("(?<=[.!?])\\s+|\\n")).map { it.trim() }.filter { it.length >= 8 }
        if (sentences.isEmpty()) return text
        return sentences.maxByOrNull { s -> keywords.count { s.contains(it) } } ?: sentences.first()
    }

    private fun truncate(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.substring(0, maxChars - 1).trimEnd() + "…"

    /**
     * 글 하나가 이 타입(평형/전용면적)을 언급하는지 — 같은 단지라도 **다른 평형 급매 글**을
     * 잘못 집어 비교하지 않도록 걸러 낸다.
     *  예) 24평형 → 글에 "24평"·"23평"·"25평" 또는 "59㎡"·"59.92"
     */
    fun mentionsArea(text: String, excluUseAr: Double, pyeong: Int): Boolean {
        if (text.isEmpty()) return false
        if (pyeong > 0) {
            val pyeongPattern = Regex("(${pyeong}|${pyeong - 1}|${pyeong + 1})\\s*평")
            if (pyeongPattern.containsMatchIn(text)) return true
        }
        if (excluUseAr > 0.0) {
            val m2 = Math.round(excluUseAr).toInt()
            if (Regex("(${m2}|${m2 - 1})\\s*(㎡|m2|제곱)").containsMatchIn(text)) return true
            val full = excluUseAr.toString()
            if (text.contains(full)) return true
        }
        return false
    }

    /** 글에 어떤 평형이든(예: "24평", "84㎡") 언급됐는지 */
    fun mentionsAnyArea(text: String): Boolean {
        if (text.isEmpty()) return false
        if (Regex("\\d{1,3}\\s*평").containsMatchIn(text)) return true
        return Regex("\\d{2,3}(\\.\\d+)?\\s*(㎡|m2|제곱)").containsMatchIn(text)
    }

    /**
     * 해당 평형의 호가만 추린다.
     *  · 이 평형을 언급한 글이 있으면 그 글만 쓴다(다른 평형 급매 글을 잘못 집지 않게).
     *  · 평형을 전혀 언급하지 않은 글은 쓸 수 있다(글쓴이가 평수를 안 적은 경우).
     *  · 다른 평형만 언급한 글뿐이면 null — 이 타입의 호가로 볼 수 없다.
     */
    fun pricesForArea(snippets: List<BlogSnippet>, excluUseAr: Double, pyeong: Int): List<Long>? {
        val matched = snippets.filter { mentionsArea(it.text, excluUseAr, pyeong) }
        if (matched.isNotEmpty()) return matched.flatMap { extractPrices(it.text) }.map { it.priceWon }
        val neutral = snippets.filter { !mentionsAnyArea(it.text) }
        if (neutral.isEmpty()) return null
        return neutral.flatMap { extractPrices(it.text) }.map { it.priceWon }
    }

    /** 이미지 검색 결과 첫 장의 링크 (평면도 미리보기) */
    fun firstImageLink(json: String): String {        val root = MiniJson.parseObject(json) ?: return ""
        val first = root["items"].asList().firstOrNull()?.asMap() ?: return ""
        return first.str("link")
    }

    /** 이미지 검색 결과의 썸네일 (평면도 미리보기용) */
    fun firstImageThumbnail(json: String): String {
        val root = MiniJson.parseObject(json) ?: return ""
        val first = root["items"].asList().firstOrNull()?.asMap() ?: return ""
        return first.str("thumbnail")
    }
}
