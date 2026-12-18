package com.balni.aptdeal.shared.parse

/**
 * v1.12 → v1.13 — **블로그·웹(온라인 플랫폼)의 단일 아파트 매매글**을 급매 호가로 인정한다.
 *
 * 성실님 지적(v1.12): 「과거 실거래된 가격을 매물로 등록하는 문제」 · 「하나의 아파트 매물만 매매한다는 글」 ·
 * 「작성자가 ㅇㅇ부동산에서 작성한 것만」 · 「10% 이상 급매는 오류일 가능성이 커」 ·
 * 「급매·급급매 키워드 글도 조금 더 확인」.
 * v1.13(사용자 지시): **네이버 블로그·티스토리·카카오 카페·중개소 홈페이지·당근부동산(daangn.com) 등
 * 온라인 플랫폼을 가리지 않고** 찾되, 아래 검증은 그대로 엄격히 유지한다.
 *  · **개인 직거래·당근부동산 글**도 단지명 + 평형/층/동 + 매매 호가 1건이 확인되고
 *    실거래·시세·경매·뉴스·재테크 낱말이 없으면 후보로 통과시킨다.
 *
 * 그래서 세 가지를 본다.
 *  ① **작성자/출처** — 블로그명·작성자(또는 제목)가 실제 중개소인가 ([agencyName] / [sourceOf])
 *     · 통과: `청라대박부동산`, `행복공인중개사사무소`, `신화중개법인`, `당근부동산`·`직거래` 단일 매물 글
 *     · 차단: `부동산재테크`·`부동산시세` 같은 주제 블로그, 뉴스·분양·경매 홍보, 개인 시세 글
 *     · `당근부동산`·`당근` 은 플랫폼 표기로 보고, 그와 함께 `ㅇㅇ부동산`·`공인중개사` 상호가 있으면 중개소 글로 본다
 *  ② **글** — 과거 실거래가·시세 정리 글이 아닌, 한 단지 한 매매가의 매물 글인가 ([checkSingleSalePost])
 *     · `실거래가`·`국토부`·`시세표`·`총정리`·`모음`·`경매` 같은 낱말이 있으면 탈락
 *     · 다른 아파트 이름이 함께 나오거나 매매 호가가 2건 이상 나열되면 탈락
 *  ③ **금액 문맥** — 그 금액이 `매매`·`급매`·`호가`·`직거래` 로 쓰였는가 ([priceRole])
 *     · `실거래`·`시세`·`신고가`·`전세`·`대출` 문맥의 금액은 호가가 아니다
 *
 * 10% 이상 급매([STRICT_DISCOUNT_PCT])는 오류 가능성이 커서 [verifyPrice] 의 `strict` 검증을 한 번 더 통과해야 한다
 * — 해당 단지명 + 평형/층/동 + 매매 호가 1건이 모두 확인돼야 한다.
 * 비중개소(직거래·당근) 글은 할인율과 관계없이 항상 이 정밀 검증을 받는다.
 */
object AgencyListingFilter {

    /** 이만큼(%) 이상 낮은 후보는 2차 정밀 검증을 한 번 더 받는다. */
    const val STRICT_DISCOUNT_PCT = 10.0

    // ── ① 작성자(중개소) 판별 ────────────────────────────────────────────

    /** 중개소 이름 뒤에 붙는 표식 — 앞에 상호(2자 이상)가 있어야 중개소로 본다. */
    private val AGENCY_MARKS = listOf("공인중개사", "부동산중개", "부동산")

    /** 그 자체로 사무소 이름인 표식 — 앞에 상호가 없어도 사무소 형태면 인정한다. */
    private val OFFICE_FORMS = listOf("공인중개사사무소", "중개사무소", "중개법인")

    /**
     * `부동산` 이 상호가 아니라 **주제어**로 쓰인 낱말.
     * 하나라도 있으면 중개소 블로그가 아니다 — 재테크·시세 분석·뉴스·분양 홍보 블로그를 막는다.
     */
    private val TOPIC_WORDS = listOf(
        "재테크", "시세", "시세표", "투자", "분석", "뉴스", "정보", "카페", "스터디", "전망", "정책",
        "공부", "강의", "아카데미", "스쿨", "유튜브", "일기", "칼럼", "매거진", "타임즈", "리포트",
        "자료", "사전", "용어", "상식", "노하우", "꿀팁", "시험", "자격증", "학원", "합격", "문제",
        "요약", "노트", "블로그", "포스팅", "구독", "채널", "방송", "인터뷰", "토크", "썰", "이슈",
        "트렌드", "리뷰", "후기", "비교", "순위", "랭킹", "특집", "기획", "모음", "정리", "총정리",
        "분양", "청약", "경매", "세금", "법률", "노무", "회계", "컨설팅", "마케팅", "광고", "홍보",
        "네이버부동산", "다음부동산", "호갱노노", "직방", "다방", "부동산뱅크", "밸류맵", "아실"
    )

    /** 상호가 아니라 지역·일반명뿐인 이름 — `인천부동산`, `아파트부동산` 같은 정보 블로그로 본다. */
    private val GENERIC_NAMES = listOf(
        "부동산", "아파트", "공인중개사", "중개", "중개사", "집", "우리동네", "동네", "오늘", "내일",
        "진짜", "그냥", "대한", "한국", "전국", "수도권", "서울", "경기", "인천", "부산", "대구",
        "대전", "광주", "울산", "세종", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주",
        // v1.13 — 플랫폼 이름 자체는 중개소 상호로 보지 않는다 (`당근부동산`·`당근마켓`)
        "당근", "당근마켓", "daangn", "Daangn"
    )

    /** 표식 뒤에 붙어도 상호로 봐 주는 조사·꼬리말 */
    private val NAME_TAILS = listOf(
        "에서", "부터", "까지", "처럼", "보다", "입니다", "이에요", "예요", "입니다만",
        "의", "은", "는", "이", "가", "을", "를", "와", "과", "도", "만", "에", "로", "으로"
    )

    /** 이름과 표식을 붙여 보여 줄 때의 최대 길이 */
    private const val MAX_AGENCY_CHARS = 24

    /**
     * 블로그명/작성자에서 **중개소 이름**을 찾는다. 중개소가 아니면 null.
     *
     * 예) `청라대박부동산` → `대박부동산`, `행복 공인중개사사무소` → `행복공인중개사사무소`,
     *     `부동산재테크` → null, `테스터` → null
     */
    fun agencyName(author: String): String? {
        val text = normalize(author)
        if (text.length < 3) return null
        if (TOPIC_WORDS.any { text.contains(it) }) return null
        // 띄어 쓴 이름이면 상호가 붙은 낱말 하나만 카드에 보여 준다 (`인천 서해구 청라대박부동산` → `청라대박부동산`)
        text.split(" ").forEach { token ->
            if (token.length >= 3) tokenAgencyName(token)?.let { return it }
        }
        return tokenAgencyName(text)
    }

    /** 낱말 하나에서 중개소 이름 찾기 — 상호가 함께 있을 때만 */
    private fun tokenAgencyName(token: String): String? {
        // 그 자체로 사무소 이름인 형태
        for (form in OFFICE_FORMS) {
            val at = token.indexOf(form)
            if (at < 0) continue
            val head = nameTail(token.substring(0, at))
            if (head.length < 2 || head in GENERIC_NAMES) return null
            return (head + form).take(MAX_AGENCY_CHARS)
        }
        // 상호 + 표식
        for (mark in AGENCY_MARKS) {
            val at = token.lastIndexOf(mark)
            if (at < 0) continue
            val after = token.substring(at + mark.length)
            if (after.isNotEmpty() && after.first().isHangul() &&
                NAME_TAILS.none { after.startsWith(it) }
            ) {
                // 표식 뒤에 다른 낱말이 이어진다(`부동산공부`) — 상호로 보지 않는다
                return null
            }
            val head = nameTail(token.substring(0, at))
            if (head.length < 2 || head in GENERIC_NAMES) return null
            return (head + mark).take(MAX_AGENCY_CHARS)
        }
        return null
    }

    /** 중개소가 쓴 글인가 — 블로그명/작성자를 본다. */
    fun isAgencyAuthor(author: String): Boolean = agencyName(author) != null

    /**
     * 글의 작성 중개소 이름. 블로그명이 비었거나(웹 문서 검색 결과) `당근부동산` 같은 플랫폼 표기뿐이면
     * 제목에서 한 번 더 찾는다. 중개소가 아니면 null.
     */
    fun agencyOf(snippet: BlogSnippet): String? {
        agencyName(snippet.blogger)?.let { return it }
        if (snippet.blogger.isBlank() || isPlatformName(snippet.blogger)) {
            agencyName(snippet.title)?.let { return it }
        }
        return null
    }

    // ── ①-1 출처 플랫폼·직거래 판별 (v1.13) ───────────────────────────

    /** 당근부동산 글의 출처 표시 */
    const val PLATFORM_DAANGN = "당근부동산"

    /** 중개소 이름이 없는 개인 직거래 글의 출처 표시 */
    const val PLATFORM_DIRECT = "직거래"

    /** 글 출처의 종류 */
    enum class SellerKind { AGENCY, DAANGN, DIRECT }

    /** 이 글이 어떤 출처(중개소·당근·직거래)로 통과했는지 */
    data class ListingSource(
        val agency: String = "",
        val platform: String = "",
        val kind: SellerKind = SellerKind.DIRECT
    ) {
        /** 카드에 보여 줄 이름 — 중개소가 있으면 중개소명, 없으면 `당근부동산`·`직거래` */
        val label: String get() = agency.ifBlank { platform }
    }

    /** 블로그명이 플랫폼 이름(당근부동산·당근마켓) 자체인가 */
    fun isPlatformName(name: String): Boolean {
        val flat = normalize(name).replace(" ", "").lowercase()
        if (flat.isEmpty()) return false
        return flat == "당근" || flat == "당근부동산" || flat == "당근마켓" ||
            flat.contains("daangn") || flat.startsWith("당근부동산") || flat.startsWith("당근마켓")
    }

    /** 글의 링크가 당근부동산(daangn.com)인가 */
    fun isDaangnLink(link: String): Boolean =
        link.contains("daangn.com", ignoreCase = true)

    /**
     * 글의 출처 플랫폼 표기 — `당근부동산`(링크가 daangn.com 이거나 글에 당근 표기가 있을 때),
     * `직거래`(글에 직거래 표기가 있을 때), 아니면 빈 문자열.
     */
    fun platformOf(snippet: BlogSnippet): String {
        if (isDaangnLink(snippet.link)) return PLATFORM_DAANGN
        val all = snippet.blogger + " " + snippet.title + " " + snippet.description
        if (isPlatformName(snippet.blogger) ||
            all.contains("당근부동산") || all.contains("당근마켓") ||
            all.contains("daangn.com", ignoreCase = true)
        ) return PLATFORM_DAANGN
        if (all.contains("직거래")) return PLATFORM_DIRECT
        return ""
    }

    /**
     * 글의 판매 출처 — 중개소(상호 확인) → 당근부동산 → 직거래(개인·단일 매물).
     * 중개소 이름이 없어도 당근·직거래 글은 [isSingleSalePost] 의 단일 매물 조건을 통과하면 받아 준다.
     */
    fun sourceOf(snippet: BlogSnippet): ListingSource {
        val agency = agencyOf(snippet)
        val platform = platformOf(snippet)
        if (agency != null) return ListingSource(agency = agency, platform = platform, kind = SellerKind.AGENCY)
        if (platform == PLATFORM_DAANGN) return ListingSource(platform = PLATFORM_DAANGN, kind = SellerKind.DAANGN)
        return ListingSource(platform = PLATFORM_DIRECT, kind = SellerKind.DIRECT)
    }

    // ── ② 과거 실거래·목록 글 걸러 내기 ────────────────────────────────

    /**
     * **과거 실거래가·시세 정리 글** 표시. 하나라도 있으면 매물 글이 아니다.
     *
     * 성실님 지적의 핵심 — 「과거 실거래된 가격을 매물로 등록하는 문제」.
     * `TOP` 은 영문 대문자만 본다(`top` 이 다른 영문 낱말 안에 섞이는 것을 막는다).
     */
    private val HISTORY_WORDS = listOf(
        "실거래가", "실거래 내역", "실거래내역", "실거래", "국토부", "국토교통부", "최근 거래",
        "거래 완료", "거래완료", "계약 완료", "계약완료", "매매 동향", "매매동향", "시세표",
        "총정리", "리스트", "모음", "TOP", "랭킹", "순위", "특집", "일람", "거래 내역", "거래내역",
        "시세 정리", "시세정리", "매물 목록", "매물목록",
        // v1.13 — 경매·공매·재테크 글은 매물 글이 아니다
        "경매", "공매", "재테크",
        // v1.14 — 시장 동향·시황·브리핑 글은 공인중개사가 써도 매물 글이 아니다
        //   (성실님 제보: 이지영공인중개사사무소 「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」)
        "시장 동향", "시장동향", "부동산 동향", "부동산동향", "거래 동향", "거래동향",
        "전월세 동향", "전월세동향", "전월세 시장", "전월세시장", "아파트 동향", "아파트동향",
        "시장 흐름", "시장흐름", "월간 동향", "월간동향", "주간 동향", "주간동향",
        "최근 실거래 자료", "최근실거래자료", "시장 브리핑", "시장브리핑", "부동산 브리핑", "부동산브리핑",
        "시황", "동향"
    )

    /** 10% 이상 정밀 검증에서 **추가로** 막는 낱말 — 시세·분석 글의 냄새 */
    private val STRICT_WORDS = listOf(
        "시세", "비교", "분석", "요약", "전망", "뉴스", "칼럼", "통계", "기획", "참고", "평균",
        "신고가", "최고가", "직전가", "매매 동향", "매매동향", "정리해", "알아보",
        "경매", "공매", "재테크",
        // v1.14 — 시장 동향·시황·브리핑 글
        "시장 동향", "시장동향", "부동산 동향", "부동산동향", "거래 동향", "거래동향",
        "전월세 시장", "전월세시장", "시장 흐름", "시장흐름", "월간 동향", "주간 동향",
        "최근 실거래 자료", "시황", "동향", "브리핑"
    )

    /** 다른 단지 이름을 찾는 꼬리표 — 흔한 아파트 브랜드만 본다. */
    private val COMPLEX_SUFFIXES = listOf(
        "아파트", "자이", "더샵", "힐스테이트", "푸르지오", "래미안", "아이파크", "롯데캐슬",
        "편한세상", "주공", "센트럴파크"
    )

    private val COMPLEX_PATTERN = Regex(
        "([가-힣A-Za-z0-9]{2,12}(?:" + COMPLEX_SUFFIXES.joinToString("|") + "))"
    )

    /**
     * 글에 함께 나온 **다른 아파트 이름**. 비어 있으면 한 단지만 다룬 글이다.
     * (여러 단지를 나열한 목록형 글을 막는다.)
     */
    fun otherComplexNames(text: String, aptName: String): List<String> {
        val target = squeeze(aptName)
        if (target.isEmpty()) return emptyList()
        val flat = squeeze(text)
        return COMPLEX_PATTERN.findAll(flat)
            .map { it.value }
            .filter { name -> !name.contains(target) && !target.contains(name) }
            .distinct()
            .toList()
    }

    // ── ②-1 급매·급급매 키워드 (v1.12 추가 요청) ─────────────────────

    /** 가장 흔한 낚시성 키워드 */
    const val URGENT_WORD = "급매"

    /** `급급매` — 급매보다 한 단계 더 급하다는 홍보 문구 */
    const val URGENT_DOUBLE_WORD = "급급매"

    /**
     * 글에 **급매·급급매** 가 들어 있는가. (성실님 추가 요청: 「키워드 급매, 급급매라는것도 필터링하고
     * 이러한글은 조금 더 확인하면 좋을듯해」)
     *
     * 이 낱말이 붙은 글은 낚시성 홍보글·시세 모음글·과거 실거래가 요약글일 위험이 커서
     * 10% 이상 급매와 **똑같이 2차 정밀 검증**을 받는다([DealScanner] 가 `strict=true` 로 본다).
     */
    fun hasUrgentKeyword(text: String): Boolean = urgentKeyword(text).isNotEmpty()

    /** 글에 쓰인 급매 키워드 — `급급매` → `급급매`, `급매` → `급매`, 없으면 빈 문자열 */
    fun urgentKeyword(text: String): String {
        val flat = squeeze(text)
        return when {
            flat.contains(URGENT_DOUBLE_WORD) -> URGENT_DOUBLE_WORD
            flat.contains(URGENT_WORD) -> URGENT_WORD
            else -> ""
        }
    }

    /**
     * `급매 모음`·`급매 리스트`·`급매 추천` 처럼 **여러 건을 모아 소개하는 글** 표시.
     * 급매라는 낱말을 달고 여러 단지를 나열하는 낚시성 글을 막는다.
     */
    private val URGENT_BAIT_WORDS = listOf(
        "급매모음", "급매리스트", "급매추천", "급매정리", "급매총정리", "급매정보", "급매특가",
        "급매순위", "급매사이트", "급매카페", "급매공유", "급매알려", "급매찾아", "급매만모",
        "급급매모음", "급급매리스트", "급급매추천", "급급매정리", "급급매정보", "급급매특가",
        "급매 매물 리스트", "급매 BEST", "급매 best", "급매 TOP", "급매 랭킹", "급매 떴다", "급매 정보",
        "급매만 모은", "급매를 모아", "급매 총집합", "급매 몰아보기"
    )

    /** 급매·급급매를 달고 여러 건을 소개하는 낚시성 글인가 */
    fun isUrgentBaitPost(text: String): Boolean {
        if (!hasUrgentKeyword(text)) return false
        val flat = squeeze(text)
        return URGENT_BAIT_WORDS.any { word ->
            if (word.contains(" ") || word.contains("BEST") || word.contains("best") || word.contains("TOP") || word.contains("랭킹")) {
                text.contains(word, ignoreCase = word.all { it.isLetter() })
            } else {
                flat.contains(word)
            }
        }
    }

    /**
     * 한 단지·한 매매가의 매물 글인지 검사한다. 통과면 null, 탈락이면 [Reason].
     *
     * v1.13 — 중개소 글이든 당근부동산·개인 직거래 글이든 **모든 온라인 플랫폼**을 후보로 보되,
     *  · 공통 — 과거 실거래/목록 글 아님, 급매 낚시 글 아님, 다른 단지 없음, 매매 호가 1건 이하
     *  · 비중개소(당근·직거래) — 단지명 + 평형/층/동 + 매매 호가 1건이 확인되고
     *    시세·분석·경매·뉴스 같은 낱말이 없어야 한다.
     */
    fun checkSingleSalePost(snippet: BlogSnippet, aptName: String): String? {
        val text = snippet.text
        if (text.isBlank()) return Reason.HISTORY
        if (HISTORY_WORDS.any { text.contains(it, ignoreCase = it != "TOP") }) return Reason.HISTORY
        if (isUrgentBaitPost(text)) return Reason.URGENT_BAIT
        if (otherComplexNames(text, aptName).isNotEmpty()) return Reason.MANY_COMPLEXES
        val listing = listingPrices(text)
        if (listing.size > 1) return Reason.MANY_PRICES
        // v1.14 — `6억대`·`6억 초중반`·`6~7억` 같은 가격대·범위 표현만 있고 확정 호가가 없는 글은 매물 글이 아니다
        if (listing.isEmpty() && NaverBlogParser.vaguePriceSpans(text).isNotEmpty()) return Reason.VAGUE_PRICE
        val source = sourceOf(snippet)
        if (source.kind == SellerKind.AGENCY) return null
        // 비중개소(당근부동산·직거래)는 할인율과 무관하게 단일 매매 글 요건을 확인한다
        if (STRICT_WORDS.any { text.contains(it) }) return Reason.STRICT_WORD
        if (aptName.isNotBlank() && !containsName(text, aptName)) return Reason.NO_COMPLEX
        if (!hasAnyUnitSignal(text)) return Reason.NO_UNIT
        if (!hasSaleIntent(text)) return Reason.NO_SALE_INTENT
        if (listing.size != 1) return Reason.NO_ASKING
        return null
    }

    /** 한 단지·한 매매가의 매물 글인가 — 중개소 작성 또는 당근·직거래 단일 매매 글. */
    fun isSingleSalePost(snippet: BlogSnippet, aptName: String): Boolean =
        checkSingleSalePost(snippet, aptName) == null

    /** 평형·면적·층·동 중 무엇이든 글에 있는가 (특정 타입과 무관한 일반 검사) */
    fun hasAnyUnitSignal(text: String): Boolean {
        if (NaverBlogParser.mentionsAnyArea(text)) return true
        if (Regex("\\d{1,3}\\s*층").containsMatchIn(text)) return true
        if (Regex("\\d{1,4}\\s*동").containsMatchIn(text)) return true
        return false
    }

    // ── ③ 금액 문맥 ─────────────────────────────────────────────────

    /** 금액이 글에서 어떤 역할로 쓰였는가 */
    enum class PriceRole { ASKING, NEUTRAL, NON_ASKING }

    /** 매매 호가가 **아닌** 문맥 — 실거래·시세·신고가·전세·대출 … */
    private val NON_ASKING_WORDS = listOf(
        "실거래가", "실거래", "거래가", "신고가", "최고가", "직전가", "평균가", "중위가", "시세",
        "분양가", "감정가", "공시가", "공시지가", "전세가", "전세", "월세", "보증금", "보증",
        "대출", "융자", "계약금", "중도금", "잔금", "관리비", "프리미엄", "투자금",
        "거래 완료", "거래완료", "계약 완료", "계약완료", "매매 동향", "매매동향", "시세표"
    )

    /** 매매 호가 문맥 (v1.13 — 직거래·판매 글도 매매 호가 문맥으로 본다) */
    private val ASKING_WORDS = listOf(
        "급매", "매매가", "매도가", "호가", "매물가", "매매", "매도", "매물",
        "직거래", "판매", "팝니다", "급처"
    )

    /** 이 글자 뒤는 새 문맥으로 본다(다른 금액·괄호·줄바꿈·문장 끝). */
    private const val CONTEXT_BREAKS = "()[]{}·/\n,;:.!?~"

    /** 금액처럼 보이는 덩어리 — 문맥을 볼 때 다른 금액 너머로 넘어가지 않게 자른다 (v1.13 소수점 억 포함) */
    private val PRICE_TOKEN = Regex("\\d[\\d,]*(?:\\.\\d+)?\\s*(?:억|만)")

    /** 금액 앞을 몇 자까지 볼지 */
    private const val BEFORE_CHARS = 24

    /** 금액 뒤를 몇 자까지 볼지 */
    private const val AFTER_CHARS = 12

    /** 글에서 **매매 호가로 읽히는** 금액들(글에 나온 순서) */
    fun askingPrices(text: String): List<Long> =
        NaverBlogParser.priceSpans(text)
            .filter { priceRole(text, it) == PriceRole.ASKING }
            .map { it.priceWon }
            .distinct()

    /**
     * 글에 **여러 건이 나열됐다고 볼 금액**들. (v1.12)
     *
     *  · 매매 호가 문맥인 금액은 모두 센다
     *  · 문맥이 중립이어도 바로 앞에 `34평`·`84㎡` 같은 평형 표시가 붙어 있으면
     *    다른 매물로 나열됐다고 본다 (`청라자이 34평 8억 · 두산 25평 3억`)
     *  · `전세 3억`·`시세 10억` 처럼 매매가 아닌 문맥은 세지 않는다
     */
    fun listingPrices(text: String): List<Long> =
        NaverBlogParser.priceSpans(text)
            .filter { span ->
                when (priceRole(text, span)) {
                    PriceRole.ASKING -> true
                    PriceRole.NON_ASKING -> false
                    PriceRole.NEUTRAL -> hasAreaBefore(text, span)
                }
            }
            .map { it.priceWon }
            .distinct()

    /** 금액 바로 앞에 평형·면적 표시(평·㎡·34A 같은 타입 표기)가 있는가 */
    private fun hasAreaBefore(text: String, span: NaverBlogParser.PriceSpan): Boolean {
        val before = text.substring(maxOf(0, span.start - AREA_LOOKBACK), span.start)
        return NaverBlogParser.mentionsAnyArea(before)
    }

    /** 금액 앞 평형 표시를 찾아볼 거리 */
    private const val AREA_LOOKBACK = 20

    /** 금액 하나의 문맥 판정 */
    fun priceRole(text: String, span: NaverBlogParser.PriceSpan): PriceRole {
        val beforeFrom = maxOf(0, span.start - BEFORE_CHARS)
        var before = text.substring(beforeFrom, span.start)
        val cut = before.indexOfLast { it in CONTEXT_BREAKS }
        if (cut >= 0) before = before.substring(cut + 1)
        // 바로 앞에 다른 금액이 있으면 그 금액의 낱말은 이 금액의 것이 아니다 ("급매 9억 … 3억 이야기")
        PRICE_TOKEN.findAll(before).lastOrNull()?.let { before = before.substring(it.range.last + 1) }
        var after = text.substring(span.end, minOf(text.length, span.end + AFTER_CHARS))
        PRICE_TOKEN.find(after)?.let { after = after.substring(0, it.range.first) }

        val nonAsking = nearestNonAsking(before, after)
        val asking = nearestAsking(before, after)
        return when {
            asking == Int.MAX_VALUE && nonAsking == Int.MAX_VALUE -> PriceRole.NEUTRAL
            nonAsking == Int.MAX_VALUE -> PriceRole.ASKING
            asking == Int.MAX_VALUE -> PriceRole.NON_ASKING
            // 같은 거리면 매매가 아닌 쪽으로 본다(오탐을 줄이는 쪽)
            nonAsking <= asking -> PriceRole.NON_ASKING
            else -> PriceRole.ASKING
        }
    }

    /** 금액 앞뒤에서 가장 가까운 '매매가 아님' 낱말까지의 거리 (없으면 Int.MAX_VALUE) */
    private fun nearestNonAsking(before: String, after: String): Int {
        var best = Int.MAX_VALUE
        for (word in NON_ASKING_WORDS) {
            val at = before.lastIndexOf(word)
            if (at >= 0) {
                val gap = before.length - (at + word.length)
                // 낱말과 금액 사이에 다른 숫자가 있으면 그 낱말은 앞 금액의 것이다 (「대출 2억 끼고 10억」)
                if (before.substring(at + word.length).none { it.isDigit() }) best = minOf(best, gap)
            }
            val afterAt = after.indexOf(word)
            if (afterAt >= 0) best = minOf(best, afterAt)
        }
        return best
    }

    /** 금액 앞뒤에서 가장 가까운 매매 호가 낱말까지의 거리 (없으면 Int.MAX_VALUE) */
    private fun nearestAsking(before: String, after: String): Int {
        var best = Int.MAX_VALUE
        for (word in ASKING_WORDS) {
            val at = before.lastIndexOf(word)
            if (at >= 0) best = minOf(best, before.length - (at + word.length))
            val afterAt = after.indexOf(word)
            if (afterAt >= 0) best = minOf(best, afterAt)
        }
        return best
    }

    // ── ②+③ 묶은 판정 ───────────────────────────────────────────────

    /** 판정 결과 — 통과 여부, 작성 중개소(또는 플랫폼 표기), 근거(탈락 사유) */
    data class Verdict(
        val ok: Boolean,
        val agency: String = "",
        val reason: String = "",
        /** v1.13 — 중개소명이 없을 때 카드 출처줄에 쓸 표기 (`당근부동산`·`직거래`) */
        val platform: String = ""
    ) {
        companion object {
            fun pass(agency: String, platform: String = "") = Verdict(true, agency, "", platform)
            fun fail(reason: String) = Verdict(false, "", reason)
        }
    }

    /** 탈락 사유 문구 — 화면·테스트에서 같은 말을 쓴다 */
    object Reason {
        const val NOT_AGENCY = "중개소·직거래 단일 매물 글이 아님"
        const val HISTORY = "과거 실거래·시세 정리 글"
        const val MANY_COMPLEXES = "여러 단지가 함께 나온 목록 글"
        const val MANY_PRICES = "매매 호가가 2건 이상 나열됨"
        const val NO_COMPLEX = "아파트 이름이 글에 없음"
        const val NO_UNIT = "평형·층·동 표시가 없음"
        const val NO_ASKING = "매매 호가 문맥이 아님"
        const val NO_SALE_INTENT = "매매한다는 표시가 없음"
        const val STRICT_WORD = "시세·분석 낱말이 있음"
        const val URGENT_BAIT = "급매 홍보·모음 글"
        /** v1.14 — `6억대`·`6억 초중반`·`6~7억` 같은 대략적 가격대·범위 표현 */
        const val VAGUE_PRICE = "가격대·범위 표현(6억대·6억 초중반·6~7억 등)은 호가로 보지 않음"
    }

    /**
     * 글 하나가 **이 금액을 매매 호가로 적은 단일 매물 글**인지 판정한다.
     *
     * @param strict 10% 이상 급매 — 작성자 표식·단지명·평형/층/동·호가 문맥을 모두 요구한다.
     */
    fun verifyPrice(
        snippet: BlogSnippet,
        aptName: String,
        excluUseAr: Double,
        pyeong: Int,
        askingWon: Long,
        strict: Boolean
    ): Verdict {
        val source = sourceOf(snippet)
        val text = snippet.text
        if (text.isBlank()) return Verdict.fail(Reason.HISTORY)
        if (HISTORY_WORDS.any { text.contains(it, ignoreCase = it != "TOP") })
            return Verdict.fail(Reason.HISTORY)
        if (isUrgentBaitPost(text)) return Verdict.fail(Reason.URGENT_BAIT)
        val others = otherComplexNames(text, aptName)
        if (others.isNotEmpty()) return Verdict.fail(Reason.MANY_COMPLEXES)

        val spans = NaverBlogParser.priceSpans(text)
        if (listingPrices(text).size > 1) return Verdict.fail(Reason.MANY_PRICES)

        val span = spans.firstOrNull { it.priceWon == askingWon }
        if (span == null) {
            // v1.14 — `6억대`·`6억 초중반`·`6~7억` 같은 가격대·범위 표현은 단일 호가로 채택하지 않는다
            if (NaverBlogParser.vaguePriceSpans(text).any { it.priceWon == askingWon })
                return Verdict.fail(Reason.VAGUE_PRICE)
            return Verdict.fail(Reason.NO_ASKING)
        }
        val role = priceRole(text, span)
        if (role == PriceRole.NON_ASKING) return Verdict.fail(Reason.NO_ASKING)

        val agency = source.agency
        // 비중개소(당근부동산·직거래) 글은 할인율과 상관없이 단일 매매 글 정밀 검증을 받는다 (v1.13)
        val needsStrict = strict || source.kind != SellerKind.AGENCY
        if (!needsStrict) {
            // 1차 — 매매가 아닌 문맥만 아니면 통과
            return Verdict.pass(agency, source.platform)
        }

        // 2차 정밀 검증 (10% 이상 · 급매 키워드 · 비중개소 단일 매물)
        if (STRICT_WORDS.any { text.contains(it) }) return Verdict.fail(Reason.STRICT_WORD)
        if (aptName.isNotBlank() && !containsName(text, aptName))
            return Verdict.fail(Reason.NO_COMPLEX)
        if (!hasUnitSignal(text, excluUseAr, pyeong)) return Verdict.fail(Reason.NO_UNIT)
        if (!hasSaleIntent(text)) return Verdict.fail(Reason.NO_SALE_INTENT)
        if (role != PriceRole.ASKING) return Verdict.fail(Reason.NO_ASKING)
        return Verdict.pass(agency, source.platform)
    }

    // ── 잔심부 ────────────────────────────────────────────────────

    /** 해당 단지명이 글에 있는가 — 띄어쓰기 차이(`청라 자이` / `청라자이`)를 무시한다. */
    fun containsName(text: String, aptName: String): Boolean {
        val name = squeeze(aptName)
        if (name.isEmpty()) return false
        return squeeze(text).contains(name, ignoreCase = true)
    }

    /** 평형·면적·층·동 중 하나라도 글에 있는가 (v1.13 — 34A 같은 타입 표기도 포함) */
    fun hasUnitSignal(text: String, excluUseAr: Double, pyeong: Int): Boolean {
        if (NaverBlogParser.mentionsArea(text, excluUseAr, pyeong)) return true
        if (NaverBlogParser.hasAreaTypeNotation(text)) return true
        if (Regex("\\d{1,3}\\s*평").containsMatchIn(text)) return true
        if (Regex("\\d{2,3}(\\.\\d+)?\\s*(㎡|m2|제곱)").containsMatchIn(text)) return true
        if (Regex("\\d{1,3}\\s*층").containsMatchIn(text)) return true
        if (Regex("\\d{1,4}\\s*동").containsMatchIn(text)) return true
        return false
    }

    /** 매매한다는 표시 — `매매`·`급매`·`매도`·`호가`·`직거래`·`판매` (v1.13) */
    fun hasSaleIntent(text: String): Boolean =
        listOf("매매", "급매", "매도", "호가", "내놓", "직거래", "판매", "팝니다", "급처").any { text.contains(it) }

    /** 띄어쓰기만 없앤 비교용 문자열 — `·` 같은 구분자는 남겨 다른 단지를 가른다 */
    internal fun squeeze(text: String): String =
        text.replace(Regex("[\\s\\u00A0]+"), "").trim()

    /** 글 안의 구분자(·, |, _, /, -)를 공백으로 바꾼다 — 작성자 이름을 낱말로 나눠 보기 위해 */
    internal fun normalize(text: String): String =
        text.replace(Regex("[\\u00A0·•|_/\\\\\\-–—]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** 이름 문자열의 꼬리(마지막 한글·숫자 덩어리) — `인천 서해구 대박` → `대박` */
    private fun nameTail(text: String): String {
        val t = text.trim()
        if (t.isEmpty()) return ""
        var i = t.length
        while (i > 0) {
            val c = t[i - 1]
            if (c.isHangul() || c.isDigit() || (c in 'A'..'z')) i-- else break
        }
        return t.substring(i).trim()
    }

    private fun Char.isHangul(): Boolean = this in '가'..'힣'
}
