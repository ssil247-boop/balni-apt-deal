package com.balni.aptdeal.shared.parse

import com.balni.aptdeal.shared.calc.WonFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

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

    /**
     * 글 안에서 찾은 금액 하나와 **그 자리**(글자 위치). (v1.12)
     *
     * [AgencyListingFilter] 가 금액 앞뒤 문맥(`실거래`·`시세`·`급매` …)을 따로 보려면
     * 금액이 글 어디에 있었는지 알아야 해서 위치까지 돌려준다.
     */
    data class PriceSpan(val priceWon: Long, val start: Int, val end: Int, val sourceText: String)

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

    /**
     * 글의 최대 나이(일). (v1.10)
     *
     * 30일이 지난 글은 이미 팔렸거나 값을 올린 매물일 가능성이 커서 호가로 쓰지 않는다.
     * (성실님 신고: 네이버부동산·호갱노노에 없는 2억 매물 카드 — 오래된 칼럼·홍보글의 숫자를 호가로 읽었다.)
     */
    const val MAX_POST_AGE_DAYS = 30

    /**
     * 실제 매물 글이 아닌 **칼럼·분석·홍보글** 낱말. (v1.10)
     *
     * 이런 낱말이 하나라도 있으면 그 글의 숫자는 호가로 쓰지 않는다.
     * 예: "…빠르며 실거주·임대 모두에서 '체감 유동성'을 제공합니다" — 2억은 홍보 문구 속 숫자였다.
     */
    private val NON_LISTING_WORDS = listOf(
        "체감 유동성", "유동성", "입지 분석", "입지분석", "청약",
        "분양가 상한제", "분양가상한제", "상한제", "전망", "총정리", "칼럼",
        "시장 분석", "시장분석", "매크로"
    )

    /** 영문 약어는 대소문자를 구분한다 — 소문자 `ai` 가 다른 낱말 속에 섞이는 것을 막기 위해 */
    private val NON_LISTING_LATIN = listOf("AI", "프로모션", "이벤트")

    /**
     * 실제 매물 글다운 **구체 단서**. (v1.10)
     *
     * 이 중 하나도 없는 글은 추상적인 설명뿐인 글로 보고 호가에서 뺀다.
     */
    private val LISTING_CLUES = listOf(
        "급매", "매물", "층", "동", "문의", "연락", "중개", "공인중개",
        "올수리", "입주", "매매", "호가"
    )

    /** `24평` 처럼 평형을 적은 글 */
    private val AREA_IN_TEXT = Regex("\\d{1,3}\\s*평")

    /**
     * v1.13 — `34A`·`34B`·`84A`·`110A` 처럼 `평`·`㎡` 글자 없이 쓰는 **타입 표기**.
     * 숫자 뒤에 영문 대문자/소문자 한 글자가 붙고 그 뒤로 숫자·영문이 이어지지 않는 것만 본다
     * (`2026a` 같은 다른 글자·`15Pro` 같은 영문 낱말은 걸러진다).
     */
    private val AREA_TYPE_IN_TEXT = Regex("(?<!\\d)(\\d{1,3})\\s?([A-Za-z])(?![A-Za-z0-9])")

    /** `8억 5,000만원`·`7.2억` 처럼 금액을 적은 글 */
    private val PRICE_IN_TEXT = Regex("\\d[\\d,]*\\.?\\d*\\s*억|\\d[\\d,]*\\s*만\\s*원?")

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
     * 검색 결과의 작성일(`YYYYMMDD`)을 날짜로. 형식이 다르면 null. (v1.10)
     */
    fun parsePostDate(raw: String): LocalDate? {
        val digits = raw.trim().take(8)
        if (digits.length != 8 || !digits.all { it.isDigit() }) return null
        return runCatching { LocalDate.parse(digits, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
    }

    /**
     * **오늘 기준 [maxDays]일 이내 글**인가. (v1.10)
     *
     * 날짜가 비었거나 형식이 다르면(언제 쓴 글인지 알 수 없으면) 오래된 글로 보고 제외한다.
     * 미래 날짜(시계 오차·오타)도 제외한다. 경계 — 30일 전 글까지는 통과한다.
     */
    fun isRecentPost(postDate: String, today: LocalDate, maxDays: Int = MAX_POST_AGE_DAYS): Boolean {
        val date = parsePostDate(postDate) ?: return false
        if (date.isAfter(today)) return false
        return !date.isBefore(today.minusDays(maxDays.toLong()))
    }

    /**
     * 이 글이 **실제 매물 글**인가. (v1.10)
     *
     *  · 칼럼·분석·홍보 낱말([NON_LISTING_WORDS])이 있으면 매물 글이 아니다
     *  · 급매·매물·층·문의 같은 구체 단서([LISTING_CLUES])가 하나도 없으면 추상 문구뿐인 글로 본다
     */
    fun isListingPost(text: String): Boolean {
        val t = text.replace('\u00A0', ' ').trim()
        if (t.isBlank()) return false
        if (NON_LISTING_WORDS.any { t.contains(it, ignoreCase = true) }) return false
        if (NON_LISTING_LATIN.any { t.contains(it) }) return false
        // 평형과 금액을 함께 적은 글은 구체적인 매물 글이다 ("역삼자이 34평 9억" · "34A 7.2억")
        if (mentionsAnyArea(t) && PRICE_IN_TEXT.containsMatchIn(t)) return true
        return LISTING_CLUES.any { t.contains(it) }
    }

    /**
     * 호가로 쓸 수 있는 글만 — **최근 [maxDays]일 이내 + 실제 매물 글**. (v1.10)
     */
    fun listingSnippets(
        snippets: List<BlogSnippet>,
        today: LocalDate,
        maxDays: Int = MAX_POST_AGE_DAYS
    ): List<BlogSnippet> = snippets.filter {
        isRecentPost(it.postDate, today, maxDays) && isListingPost(it.text)
    }

    /** 금액 하나와 그것을 적은 글 — 카드의 출처 링크·작성일이 된다. (v1.10) */
    data class PriceSource(val priceWon: Long, val snippet: BlogSnippet)

    /**
     * 글에서 금액을 뽑는다. 금액 뒤에 '만원/억' 이 붙은 것만 인정해
     * 층수·면적·날짜 같은 숫자를 금액으로 잘못 읽지 않게 한다.
     */
    fun extractPrices(text: String): List<PriceMention> =
        priceSpans(text).map { PriceMention(it.priceWon, it.sourceText) }.distinctBy { it.priceWon }

    /**
     * v1.14 — **두리뭉실한 가격대·범위 표현**. (성실님 제보: 「부동산앱 매물검색시 블로그 등 부동산 동향으로
     * 두리뭉실 6억대 이런글은 제외해」)
     *
     *  · 금액 뒤에 `대`·`원대`·`초반`·`중반`·`후반`·`초중반` 이 붙으면 단일 호가가 아니라 가격대 표현이다
     *    — `6억대`, `6억원대`, `6억 5천대`, `6억 초반`, `6억 중반`, `6억 후반`, `6억 초중반`, `6억대 초반`
     *  · `~`·`-` 로 두 금액을 이은 범위(`6억~7억`, `6~7억`, `6억-7억`)도 단일 호가가 아니다
     *  · 반면 `6억 5,000만원`, `7.2억` 같은 확정 금액은 그대로 호가로 읽는다.
     *
     * `대` 뒤에 `비`·`출` 같은 다른 낱말이 오면(`6억 대비`, `6억 대출`) 가격대가 아니므로 막지 않는다.
     */
    private val VAGUE_PRICE_AFTER = Regex(
        "^\\s*(?:만\\s*)?(?:원\\s*)?(?:" +
            "대(?:입니다|이에요|이라서|이지만|인데|이고|이며|이면|이죠|에서|부터|까지|에는|에도|으로|" +
                "라서|라고|라면|라도|이라|인|가|는|를|의|에|도|만|로)?(?![가-힣])" +
                "|(?:초중반|초반|중반|후반|전반)" +
                ")"
    )

    /** 금액 **앞**이 범위의 앞쪽 금액과 이어진 경우 — `6~7억` 의 `7억`, `6억~7억` 의 `7억` */
    private val VAGUE_PRICE_BEFORE = Regex(
        "\\d[\\d,.]*\\s*(?:억|만|천)?\\s*(?:[~\\-–—]|에서|부터)\\s*$"
    )

    /** 두 금액 사이만 범위 표시로 이어진 경우 — `6억~7억`, `6억 - 7억`, `6억부터 7억` */
    private val PRICE_RANGE_GAP = Regex(
        "^\\s*(?:만\\s*)?(?:원\\s*)?(?:[~\\-–—]|에서|부터)\\s*$"
    )

    /** 범위·가격대 판정을 위해 금액 앞뒤로 살펴볼 글자 수 */
    private const val VAGUE_LOOKAHEAD = 16
    private const val VAGUE_LOOKBEHIND = 24

    /**
     * 글에서 금액과 **그 위치**를 함께 뽑는다. (v1.12 → v1.14)
     *
     * 규칙은 [extractPrices] 와 같다 — 금액 뒤에 '만원/억' 이 붙은 것만, 앞 문맥이 전세·보증금·대출이면 뺀다.
     * v1.14 — `6억대`·`6억 초중반`·`6~7억` 같은 **가격대·범위 표현은 호가에서 뺀다**.
     * 위치는 원문 [text] 기준 글자 index 다(가운데 `\u00A0` 만 공백으로 바꾼 문자열에서 잰다).
     */
    fun priceSpans(text: String): List<PriceSpan> =
        scanPriceSpans(text).filter { !it.second }.map { it.first }

    /**
     * v1.14 — 글에 적힌 **가격대·범위 표현**의 금액들 (`6억대` → 600,000,000원, `6억~7억` → 6억·7억).
     * 호가로 쓰지 않으며, 왜 빠졌는지 안내·검증([AgencyListingFilter.verifyPrice])에만 쓴다.
     */
    fun vaguePriceSpans(text: String): List<PriceSpan> =
        scanPriceSpans(text).filter { it.second }.map { it.first }

    /** 금액 스캔 한 번 — (금액, 가격대·범위 표현 여부) (v1.14) */
    private fun scanPriceSpans(text: String): List<Pair<PriceSpan, Boolean>> {
        if (text.isBlank()) return emptyList()
        val normalized = text.replace('\u00A0', ' ')
        val spans = ArrayList<PriceSpan>()

        // 한 번의 스캔으로 읽는다 — "8억 5,000만" 을 억+만 따로 세어 두 번 잡?는 실수를 막기 위해
        //  ① 억(뒤에 만/천이 붙을 수 있음) ② 만원 단독  순서로 왼쪽부터 가장 길게 매칭한다.
        //  v1.13 — `7.2억`·`6.7억` 같은 **소수점 억** 표기도 한 금액으로 읽는다.
        //           (`7.2억` 의 `2억` 만 따로 잡지 않도록 소수점까지 한 덩어리로 매칭)
        val pattern = Regex(
            "(?<![\\d.,])(\\d{1,4}(?:\\.\\d{1,3})?)\\s*억(?:\\s*(\\d{1,4}(?:,\\d{3})*)\\s*(만|천)?)?" +
                "|(?<![\\d.,])(\\d{1,3}(?:,\\d{3})+|\\d{4,6})\\s*만\\s*원?"
        )
        for (m in pattern.findAll(normalized)) {
            // v1.7 — 전세·보증금·대출 같은 금액은 매매 호가가 아니다
            if (isNonSaleAmount(normalized, m.range.first)) continue
            if (m.groupValues[1].isNotEmpty()) {
                val eokText = m.groupValues[1]
                val eokWon = if ('.' in eokText) {
                    val eok = eokText.toDoubleOrNull() ?: continue
                    (eok * 100_000_000.0).roundToLong()
                } else {
                    (eokText.toLongOrNull() ?: continue) * 100_000_000L
                }
                var won = eokWon
                val tailRaw = m.groupValues[2].replace(",", "")
                if (tailRaw.isNotEmpty()) {
                    val tail = tailRaw.toLongOrNull() ?: 0L
                    won += if (m.groupValues[3] == "천") tail * 10_000_000L else tail * 10_000L
                }
                addSpan(spans, won, m.range.first, m.range.last + 1, m.value)
            } else {
                val man = m.groupValues[4].replace(",", "").toLongOrNull() ?: continue
                addSpan(spans, man * 10_000L, m.range.first, m.range.last + 1, m.value)
            }
        }
        if (spans.isEmpty()) return emptyList()
        // v1.14 — 가격대(`6억대`·`6억 초중반`)·범위(`6억~7억`·`6~7억`) 표현이면 호가로 보지 않는다
        return spans.mapIndexed { i, span ->
            val after = normalized.substring(span.end, minOf(normalized.length, span.end + VAGUE_LOOKAHEAD))
            val before = normalized.substring(maxOf(0, span.start - VAGUE_LOOKBEHIND), span.start)
            var vague = VAGUE_PRICE_AFTER.containsMatchIn(after) || VAGUE_PRICE_BEFORE.containsMatchIn(before)
            if (!vague && i > 0) {
                val gap = normalized.substring(spans[i - 1].end, span.start)
                if (PRICE_RANGE_GAP.matches(gap)) vague = true
            }
            if (!vague && i < spans.lastIndex) {
                val gap = normalized.substring(span.end, spans[i + 1].start)
                if (PRICE_RANGE_GAP.matches(gap)) vague = true
            }
            span to vague
        }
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

    private fun addSpan(list: MutableList<PriceSpan>, won: Long, start: Int, end: Int, source: String) {
        if (won in MIN_WON..MAX_WON) list.add(PriceSpan(won, start, end, source.trim()))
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
     * v1.13 — 글 안의 **타입 표기 숫자**(`34A`→34, `84B`→84, `110A/84㎡`→110·84).
     * `평`·`㎡` 글자가 없어도 평형/면적 표기로 본다.
     */
    fun areaTypeNumbers(text: String): List<Int> =
        AREA_TYPE_IN_TEXT.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()

    /** 글에 `34A` 같은 타입 표기가 하나라도 있는가 (v1.13) */
    fun hasAreaTypeNotation(text: String): Boolean = AREA_TYPE_IN_TEXT.containsMatchIn(text)

    /**
     * 글 하나가 이 타입(평형/전용면적)을 언급하는지 — 같은 단지라도 **다른 평형 급매 글**을
     * 잘못 집어 비교하지 않도록 걸러 낸다.
     *  예) 24평형 → 글에 "24평"·"23평"·"25평" 또는 "59㎡"·"59.92" 또는 "24A"·"59A"
     *  v1.13 — `34A`·`34B`·`84A`·`110A/84㎡` 처럼 `평`·`㎡` 가 붙지 않은 타입 표기도 인식한다.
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
        // v1.13 — 타입 표기(34A·84B·110A 등)도 해당 평형/면적으로 보정한다
        for (n in areaTypeNumbers(text)) {
            if (pyeong > 0 && n in (pyeong - 1)..(pyeong + 1)) return true
            if (excluUseAr > 0.0) {
                val m2 = Math.round(excluUseAr).toInt()
                if (n == m2 || n == m2 - 1) return true
            }
        }
        return false
    }

    /** 글에 어떤 평형이든(예: "24평", "84㎡", "34A") 언급됐는지 */
    fun mentionsAnyArea(text: String): Boolean {
        if (text.isEmpty()) return false
        if (Regex("\\d{1,3}\\s*평").containsMatchIn(text)) return true
        if (hasAreaTypeNotation(text)) return true
        return Regex("\\d{2,3}(\\.\\d+)?\\s*(㎡|m2|제곱)").containsMatchIn(text)
    }

    /**
     * 해당 평형의 호가만 추린다.
     *  · 이 평형을 언급한 글이 있으면 그 글만 쓴다(다른 평형 급매 글을 잘못 집지 않게).
     *  · 평형을 전혀 언급하지 않은 글은 쓸 수 있다(글쓴이가 평수를 안 적은 경우).
     *  · 다른 평형만 언급한 글뿐이면 null — 이 타입의 호가로 볼 수 없다.
     */
    fun pricesForArea(snippets: List<BlogSnippet>, excluUseAr: Double, pyeong: Int): List<Long>? =
        priceSources(snippets, excluUseAr, pyeong)?.map { it.priceWon }

    /**
     * [pricesForArea] 와 같은 규칙으로 금액을 뽑되, **그 금액을 적은 글**까지 함께 돌려준다. (v1.10)
     * 카드의 `출처 글` 링크·작성일을 정확히 그 글에서 가져오기 위해서다.
     */
    fun priceSources(snippets: List<BlogSnippet>, excluUseAr: Double, pyeong: Int): List<PriceSource>? {
        val matched = snippets.filter { mentionsArea(it.text, excluUseAr, pyeong) }
        val pool = if (matched.isNotEmpty()) matched else snippets.filter { !mentionsAnyArea(it.text) }
        if (pool.isEmpty()) return null
        return pool.flatMap { s -> extractPrices(s.text).map { PriceSource(it.priceWon, s) } }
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
