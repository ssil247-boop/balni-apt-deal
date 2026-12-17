package com.balni.aptdeal.shared.model

/**
 * 매물 위치 표시 문자열 — **시·도 + 시·구 + 법정동**.
 *
 * 실거래가 응답에는 법정동(`umdNm`, 예: `청라동`)만 있고 시·구는 요청에 쓴 법정동코드(선택 지역 [Region])에만 있다.
 * 그래서 스캐너가 거래 1건마다 그 지역 이름(`Region.fullName`, 예: `인천 서해구`)을 붙여 두고,
 * 화면·HUD·음성 안내에는 이 헬퍼가 둘을 겹치지 않게 합친 한 줄(`인천 서해구 청라동`)을 쓴다.
 *
 * 겹침 제거 규칙
 *  · 법정동에 이미 있는 시·구 토큰은 지역 이름에서 한 번만 남긴다 — `인천 서해구` + `서해구 청라동` → `인천 서해구 청라동`
 *  · 같은 토큰이 두 번 나오면 한 번만 남긴다
 *  · 시·도 전체 이름은 짧은 이름으로 바꾼다 — `인천광역시 서해구` → `인천 서해구`
 *  · 동이 비면 시·구만, 지역이 비면 동만, 둘 다 비면 빈 문자열
 */
object DealLocation {

    /** `인천광역시` → `인천`, `서울특별시` → `서울`, `경기도` → `경기` */
    private val SIDO_SHORT: Map<String, String> = Sido.entries.associate { it.label to it.shortLabel }

    private val SIDO_SUFFIXES = listOf("특별자치시", "특별자치도", "특별시", "광역시", "도")

    /** 예: format("인천 서해구", "청라동") == "인천 서해구 청라동" */
    fun format(regionName: String?, umdNm: String?): String {
        val region = tokens(regionName).map { shortenSido(it) }
        val dong = tokens(umdNm).filter { token -> region.none { same(it, token) } }
        val out = ArrayList<String>()
        for (token in region + dong) {
            if (out.none { same(it, token) }) out.add(token)
        }
        return out.joinToString(" ")
    }

    /** 선택 지역 + 법정동 — 스캐너·카드·HUD 가 함께 쓰는 입구 */
    fun of(region: Region?, umdNm: String?): String = format(region?.fullName.orEmpty(), umdNm)

    /** 화면에 위치를 보여 줄 수 있는가 (빈 문자열이면 숨긴다) */
    fun isShown(location: String?): Boolean = !location.isNullOrBlank()

    private fun tokens(raw: String?): List<String> =
        raw.orEmpty()
            .replace(",", " ")
            .split(' ', '\t', '\n', '\u00A0')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun shortenSido(token: String): String =
        SIDO_SHORT[token] ?: SIDO_SHORT[core(token)] ?: token

    /** 시·도 접미사를 뗀 알맹이 — `인천광역시` 와 `인천` 을 같은 곳으로 본다 */
    private fun core(token: String): String {
        var t = token
        for (suffix in SIDO_SUFFIXES) {
            if (t.endsWith(suffix) && t.length - suffix.length >= 2) {
                t = t.removeSuffix(suffix)
                break
            }
        }
        return t
    }

    private fun same(a: String, b: String): Boolean = a == b || core(a) == core(b)
}
