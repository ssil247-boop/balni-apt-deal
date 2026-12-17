package com.balni.aptdeal.shared.ui

import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.protocol.DealAlert

/**
 * 폰의 급매 후보 카드(`item_deal_card.xml`)가 보여 주는 글 — **v1.5 부터 맨 윗줄에 시·구·동**.
 *
 * 카드 문구를 안드로이드 밖으로 꺼내 둔 이유는 화면 없이도 검증하기 위해서다.
 * 일반 급매·실거래 급락·직접 비교·테스트 가상 알림이 모두 같은 함수를 지나므로,
 * 위치가 빠지는 후보 종류가 생기면 단위 테스트에서 바로 잡힌다.
 */
object DealCardTexts {

    /** 맨 윗줄 위치 배지 — `인천 서해구 청라동` (모르면 빈 문자열 → 카드에서 숨김) */
    fun location(alert: DealAlert): String = alert.locationLine()

    /** 단지명 옆 배지 — `5.6% 낮음` / `실거래 급락 5.1%` */
    fun badge(alert: DealAlert): String = alert.badgeText()

    /** `35평형 · 84.97㎡ · 35평형(30평대)` */
    fun area(alert: DealAlert): String = alert.areaLine() + " · " + alert.typeLabel

    /** `매물 8억 5,000만원` / `최근 3개월 최저 실거래 6억원` */
    fun price(alert: DealAlert): String = "${alert.priceLabel()} ${WonFormat.format(alert.askingWon)}"

    /** `2026.11.18 실거래 9억원 대비 5,000만원(5.6%) 낮음` */
    fun compare(alert: DealAlert): String = alert.comparisonLine()

    /**
     * 출처 줄 — `출처 글 2026.12.10 작성`. 원문 주소가 없으면 빈 문자열(줄을 숨긴다). (v1.10)
     */
    fun source(alert: DealAlert): String = alert.sourceLine()

    /**
     * 실거주 후기 — 없으면 왜 없는지 알려 준다.
     * v1.13 — 검색 키가 있어도 실거래 급락 카드는 후기가 없어 `호가·후기 키가 없어…` 문구가 잘못 뜨던 문제를 고쳤다.
     *         키가 있을 때는 `실거래 급락(참고용 · 과거 거래 기준)`으로만 표시하고,
     *         키가 정말 없을 때만 키 안내 문구를 쓴다.
     */
    fun review(alert: DealAlert, hasQuoteKeys: Boolean = true): String = alert.review.ifBlank {
        when {
            alert.isDrop && hasQuoteKeys -> "실거래 급락(참고용 · 과거 거래 기준) — 호가·후기는 급매 카드에서 확인"
            alert.isDrop -> "호가·후기 키가 없어 실거래만으로 판정했습니다 (네이버·카카오 키를 넣으면 후기도 붙습니다)"
            hasQuoteKeys -> "실거주 후기 없음"
            else -> "실거주 후기 없음 (네이버·카카오 키를 넣으면 자동 요약)"
        }
    }

    /** `최근 실거래: 2026.11.18 8억 5,000만원 · 2026.10.02 8억 4,200만원` */
    fun trades(alert: DealAlert): String {
        val text = alert.recentTrades.take(3).joinToString(" · ") { "${it.first} ${WonFormat.format(it.second)}" }
        return if (text.isBlank()) "최근 실거래 없음" else "최근 실거래: $text"
    }

    /** 카드에 실제로 그리는 줄 — 위치가 맨 앞이다 (v1.5), 출처줄은 호가 글 링크가 있을 때만 (v1.10) */
    fun lines(alert: DealAlert, hasQuoteKeys: Boolean = true): List<String> = listOf(
        location(alert),
        "${alert.aptName} ${badge(alert)}",
        area(alert),
        price(alert),
        compare(alert),
        source(alert),
        review(alert, hasQuoteKeys),
        trades(alert)
    ).filter { it.isNotBlank() }
}
