package com.balni.aptdeal.shared.model

/**
 * 국토교통부 아파트 매매 실거래가 API 가 요구하는 **법정동코드 5자리(LAWD_CD)**.
 * 코드는 행정안전부 「법정동코드」의 시군구 단위(앞 5자리)를 그대로 쓴다.
 * 부천시는 2024-01-01 일반구 폐지로 41190 한 코드를 쓴다.
 *
 * **2026-07-01 인천광역시 행정체제 개편** (2군 8구 → 2군 9구)
 *  · 중구(28110) + 동구(28140) → **제물포구(28125)**, 중구 섬 지역 → **영종구(28155)**
 *  · 서구(28260) → **서해구(28275)** + **검단구(28290)**
 * 국토교통부 실거래가 자료도 개편 코드로 다시 분류되어, 폐지된 코드(28110·28140·28260)로
 * 조회하면 `totalCount=0` 이 돌아온다. 그래서 카탈로그는 새 코드만 담고,
 * 예전에 저장된 선택값은 [RegionCatalog.aliasesOf] 로 새 코드에 이어 준다.
 */
enum class Sido(val label: String, val shortLabel: String) {
    SEOUL("서울특별시", "서울"),
    INCHEON("인천광역시", "인천"),
    GYEONGGI("경기도", "경기")
}

data class Region(
    val lawdCd: String,
    /** 화면에 보이는 이름 — 예: "강남구", "수원시 영통구", "서해구" */
    val name: String,
    val sido: Sido,
    /** 개편·통합 같은 참고 설명 (없으면 빈 문자열) */
    val note: String = ""
) {
    /** 예: "서울 강남구" */
    val fullName: String get() = "${sido.shortLabel} $name"

    /** 선택 목록에 보여 줄 이름 — 참고 설명이 있으면 괄호로 붙인다. 예: "인천 서해구 (옛 서구)" */
    val displayName: String get() = if (note.isBlank()) fullName else "$fullName ($note)"
}

object RegionCatalog {

    private val SEOUL: List<Region> = listOf(
        "11110" to "종로구",
        "11140" to "중구",
        "11170" to "용산구",
        "11200" to "성동구",
        "11215" to "광진구",
        "11230" to "동대문구",
        "11260" to "중랑구",
        "11290" to "성북구",
        "11305" to "강북구",
        "11320" to "도봉구",
        "11350" to "노원구",
        "11380" to "은평구",
        "11410" to "서대문구",
        "11440" to "마포구",
        "11470" to "양천구",
        "11500" to "강서구",
        "11530" to "구로구",
        "11545" to "금천구",
        "11560" to "영등포구",
        "11590" to "동작구",
        "11620" to "관악구",
        "11650" to "서초구",
        "11680" to "강남구",
        "11710" to "송파구",
        "11740" to "강동구"
    ).map { (code, name) -> Region(code, name, Sido.SEOUL) }

    /** 2026-07-01 개편 이후 인천 2군 9구 */
    private val INCHEON: List<Region> = listOf(
        Region("28125", "제물포구", Sido.INCHEON, "옛 중구 내륙+동구"),
        Region("28155", "영종구", Sido.INCHEON, "옛 중구 섬 지역"),
        Region("28177", "미추홀구", Sido.INCHEON),
        Region("28185", "연수구", Sido.INCHEON),
        Region("28200", "남동구", Sido.INCHEON),
        Region("28237", "부평구", Sido.INCHEON),
        Region("28245", "계양구", Sido.INCHEON),
        Region("28275", "서해구", Sido.INCHEON, "옛 서구 청라·검암·가정"),
        Region("28290", "검단구", Sido.INCHEON, "옛 서구 검단·마전·당하"),
        Region("28710", "강화군", Sido.INCHEON),
        Region("28720", "옹진군", Sido.INCHEON)
    )

    private val GYEONGGI: List<Region> = listOf(
        "41111" to "수원시 장안구",
        "41113" to "수원시 권선구",
        "41115" to "수원시 팔달구",
        "41117" to "수원시 영통구",
        "41131" to "성남시 수정구",
        "41133" to "성남시 중원구",
        "41135" to "성남시 분당구",
        "41150" to "의정부시",
        "41171" to "안양시 만안구",
        "41173" to "안양시 동안구",
        "41190" to "부천시",
        "41210" to "광명시",
        "41220" to "평택시",
        "41250" to "동두천시",
        "41271" to "안산시 상록구",
        "41273" to "안산시 단원구",
        "41281" to "고양시 덕양구",
        "41285" to "고양시 일산동구",
        "41287" to "고양시 일산서구",
        "41290" to "과천시",
        "41310" to "구리시",
        "41360" to "남양주시",
        "41370" to "오산시",
        "41390" to "시흥시",
        "41410" to "군포시",
        "41430" to "의왕시",
        "41450" to "하남시",
        "41461" to "용인시 처인구",
        "41463" to "용인시 기흥구",
        "41465" to "용인시 수지구",
        "41480" to "파주시",
        "41500" to "이천시",
        "41550" to "안성시",
        "41570" to "김포시",
        "41590" to "화성시",
        "41610" to "광주시",
        "41630" to "양주시",
        "41650" to "포천시",
        "41670" to "여주시",
        "41800" to "연천군",
        "41820" to "가평군",
        "41830" to "양평군"
    ).map { (code, name) -> Region(code, name, Sido.GYEONGGI) }

    /**
     * 폐지된 코드 → 지금 조회해야 하는 새 코드.
     *  · 2026-07-01 인천 개편으로 없어진 코드만 담는다.
     *  · 이미 저장된 예전 선택값(prefs)이나 예전 문서의 코드를 그대로 써도 데이터가 나오게 한다.
     */
    private val LEGACY_ALIASES: Map<String, List<String>> = mapOf(
        "28110" to listOf("28125", "28155"),   // 옛 인천 중구 → 제물포구 + 영종구
        "28140" to listOf("28125"),            // 옛 인천 동구 → 제물포구
        "28260" to listOf("28275", "28290")    // 옛 인천 서구 → 서해구 + 검단구
    )

    /** 시도 순서(서울 → 인천 → 경기)대로 전체 지역 */
    val all: List<Region> = SEOUL + INCHEON + GYEONGGI

    val byCode: Map<String, Region> = all.associateBy { it.lawdCd }

    fun of(sido: Sido): List<Region> = when (sido) {
        Sido.SEOUL -> SEOUL
        Sido.INCHEON -> INCHEON
        Sido.GYEONGGI -> GYEONGGI
    }

    fun find(lawdCd: String): Region? = byCode[lawdCd.trim()]

    /** 폐지된 코드인가 (예: 옛 인천 서구 28260) */
    fun isLegacy(code: String): Boolean = LEGACY_ALIASES.containsKey(code.trim())

    /** 폐지된 코드에 대응하는 지금 코드 (없으면 빈 목록) */
    fun aliasesOf(code: String): List<String> = LEGACY_ALIASES[code.trim()] ?: emptyList()

    /** 폐지된 코드를 새 코드로 펼친다 — 새 코드는 그대로 둔다. */
    fun expandLegacy(codes: Collection<String>): List<String> =
        codes.flatMap { code -> listOf(code.trim()) + aliasesOf(code) }.distinct()

    /** 폐지된 코드로 조회했을 때 사용자에게 알려 줄 안내 (아니면 null) */
    fun legacyNotice(code: String): String? {
        val targets = aliasesOf(code)
        if (targets.isEmpty()) return null
        val names = targets.mapNotNull { find(it)?.name }.joinToString("·")
        return "옛 코드 ${code.trim()} 은 2026.7.1 개편으로 폐지되었습니다 — ${names}(으)로 조회합니다"
    }

    /**
     * 사용자가 고른 코드 목록을 **카탈로그 순서로** 정리한다.
     * - 중복 제거, 없는 코드·형식이 틀린 코드는 버린다.
     * - 폐지된 코드(옛 인천 중구·동구·서구)는 새 코드로 펼친다.
     * - 시도만 고른 경우 [codesOf] 로 그 시도의 전체 코드를 넣어 호출한다.
     */
    fun resolve(selectedCodes: Collection<String>): List<Region> {
        val wanted = expandLegacy(selectedCodes).toSet()
        return all.filter { it.lawdCd in wanted }
    }

    fun codesOf(sido: Sido): List<String> = of(sido).map { it.lawdCd }

    /** 저장용: "11110,28185,41135" */
    fun joinCodes(regions: Collection<Region>): String =
        regions.map { it.lawdCd }.distinct().joinToString(",")

    fun parseCodes(raw: String?): List<String> =
        raw.orEmpty().split(",", " ", ";").map { it.trim() }.filter { it.length == 5 && it.all { c -> c.isDigit() } }
}
