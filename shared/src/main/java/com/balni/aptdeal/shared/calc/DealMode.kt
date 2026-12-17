package com.balni.aptdeal.shared.calc

/**
 * 급매 후보를 어떻게 찾았는지.
 *
 *  · [QUOTE] — 매물 **호가**(블로그·검색 글의 급매 가격)를 실거래가와 비교해 찾았다.
 *      네이버/카카오 검색 키가 있어야 한다.
 *  · [TRADE_DROP] — 호가 없이 **실거래가만으로** 찾았다. 최근 3개월 실거래가 그 이전 기간
 *      평균보다 기준 비율 이상 떨어진 단지·평형. data.go.kr 실거래가 키 하나로 동작한다.
 *
 * 두 모드는 폰 카드 배지·안경 HUD 제목에서 문구만 달라진다.
 */
enum class DealMode(val code: String, val label: String, val shortLabel: String) {
    QUOTE("quote", "급매 호가", "급매"),
    TRADE_DROP("drop", "실거래 급락", "급락");

    companion object {
        fun fromCode(code: String): DealMode =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: QUOTE
    }
}
