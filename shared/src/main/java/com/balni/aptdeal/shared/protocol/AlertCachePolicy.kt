package com.balni.aptdeal.shared.protocol

import com.balni.aptdeal.shared.calc.DealAnalyzer
import com.balni.aptdeal.shared.calc.DealMode
import com.balni.aptdeal.shared.parse.AgencyListingFilter

/**
 * 폰에 저장해 두는 **급매 후보 캐시**(`last_alerts`) 정리 규칙. (v1.6 → v1.9)
 *
 * 왜 필요한가 — v1.5 폰 앱 스크린샷에서 카드 맨 위 `인천 서해구 청라동` 배지가 보이지 않았다.
 * 원인은 v1.4 이하에서 저장된 캐시에 `"loc"` 키가 없어 디코드할 때 `location` 이 빈 문자열이 된 것이었다.
 * 게다가 그 캐시에는 직거래·공유지분 거래로 만들어진 91%·87.6% 짜리 가짜 급락 카드도 그대로 남아 있었다.
 *
 * 그래서 v1.6 은
 *  · 캐시 형식 번호를 저장해 두고, 위치가 들어간 형식보다 낮으면 **캐시를 통째로 비운다**(새로 스캔 유도)
 *  · 읽을 때 위치가 빈 알림은 화면에 내보내지 않는다(배지 없는 카드가 남지 않게)
 *
 * v1.7 — 같은 이름 다른 동네 단지가 섞여 만들어진 "3억대 급매" 카드와, 알림 id 에 위치가 빠져 있던
 * v1.6 캐시를 그대로 두면 새 스캔 결과와 다른 id 로 나란히 남는다. 그래서 형식을 한 단계 더 올려
 * v1.6 이하 캐시는 한 번 비운다.
 *
 * v1.8 — 낙폭 상한을 40% → 25% 로 내리면서, v1.7 이하 캐시에는 25~39% 짜리 이상치 카드
 * ("10억 → 6억")가 남아 있다. 형식을 4 로 올려 첫 실행 때 통째로 비우고, 읽을 때도
 * 25% 이상 낙폭 알림은 화면으로 내보내지 않는다.
 *
 * v1.9 — **급매물은 블로그·웹 게시글의 호가로만 찾는다.** 검색 키 없이 만들어진 `실거래 급락` 카드는
 * 이제 기본으로 만들지 않으므로, v1.8 이하 캐시에 남아 있는 급락 카드·잘못된 기준가 카드를
 * 형식 **5** 로 올려 한 번에 비운다. 읽을 때도 [DealMode.TRADE_DROP] 알림은 옵션을 켠 경우에만 내보낸다.
 *
 * v1.10 — 카드마다 **출처 글 링크·작성일**을 남긴다. v1.9 이하 캐시에는 출처가 없어
 * "이 매물 어디서 찾았어?"에 답할 수 없으므로 형식 **6** 으로 올려 한 번 비운다.
 *
 * v1.12 — **공인중개사가 쓴 단일 매매 글만** 호가로 인정한다. v1.11 이하 캐시에는 중개소 표식이 없는
 * 카드(과거 실거래가·개인 블로거·여러 단지 모음 글에서 만든 호가)가 남아 있고, 10% 이상인데 정밀 검증을
 * 거치지 않은 카드도 있다. 형식 **7** 로 올려 첫 실행에 통째로 비우고, 읽을 때도
 * **10% 이상인데 작성 중개소가 없는 호가 카드**는 화면으로 내보내지 않는다.
 *
 * v1.14 — **시장 동향·시황 브리핑 글과 `6억대`·`6억 초중반`·`6~7억` 같은 가격대·범위 표현**을 차단한다.
 * v1.13 이하 캐시에는 공인중개사가 쓴 시장 동향 글(`삼송동부동산, 2026년 12월 … 시장 동향`)이나
 * `6억대` 같은 두리뭉실한 가격대를 호가로 읽어 만든 오탐 카드가 남아 있을 수 있어 형식 **8** 로 올려
 * 첫 실행 때 통째로 비운다.
 */
object AlertCachePolicy {

    /** 형식 번호를 저장하기 전(≤v1.5) 캐시로 본다 */
    const val FORMAT_LEGACY = 1

    /** 위치(`loc`)가 들어간 캐시 형식 — v1.6 */
    const val FORMAT_WITH_LOCATION = 2

    /** 동명이인 단지까지 분리한 캐시 형식 — 알림 id 에 위치 포함. v1.7 */
    const val FORMAT_SPLIT_BY_DONG = 3

    /** 낙폭 상한 25% 반영 — 25~39% 이상치 카드 정리. v1.8 */
    const val FORMAT_DROP_CAP_25 = 4

    /** 급매물=호가 전용 — 검색 키 없이 만든 실거래 급락 카드 정리. v1.9 */
    const val FORMAT_QUOTE_ONLY = 5

    /** 출처 글 링크(`src`)·작성일(`srcDate`)이 들어간 형식 — v1.10 */
    const val FORMAT_SOURCE_LINK = 6

    /** 작성 중개소(`agency`)가 들어가고, 10% 이상은 정밀 검증을 거친 형식 — v1.12 */
    const val FORMAT_AGENCY_VERIFIED = 7

    /** 시장 동향·시황 브리핑 글 · 가격대·범위(`6억대`·`6~7억`) 호가 차단 — v1.14 */
    const val FORMAT_TREND_AND_PRICE_BAND = 8

    /** 지금 앱이 쓰는 형식 */
    const val FORMAT_CURRENT = FORMAT_TREND_AND_PRICE_BAND

    /** 예전 캐시를 지웠을 때 사용자에게 보여 주는 안내 */
    const val PURGE_NOTICE =
        "예전 버전에서 찾은 후보(시장 동향·가격대(6억대·6~7억) 글·중개소 확인 전·과거 실거래가·출처 없는 카드)는 지웠습니다 — 「지금 한 번 스캔」으로 공인중개사·직거래 단일 매매 글만 다시 찾아 주세요"

    /** 저장된 형식이 낮고 남은 알림이 있으면 통째로 비운다. */
    fun shouldPurge(storedFormat: Int, alertCount: Int): Boolean =
        alertCount > 0 && storedFormat < FORMAT_CURRENT

    /**
     * 화면에 내보내도 되는 알림.
     *  · 위치가 비면 카드 맨 윗줄이 사라진다
     *  · 25% 이상 낙폭(이상치)은 다시 확인해도 나오면 안 된다
     *  · 실거래 급락 카드는 옵션을 켠 경우에만 보여 준다 (기본 꺼짐·v1.9)
     *  · 10% 이상 급매인데 작성 중개소도 없고 당근·직거래 검증 표기(`platform`)도 없는 호가 카드는
     *    오탐 가능성이 커서 내보내지 않는다 (v1.12 → v1.13: 직거래·당근 단일 매물은 `platform` 으로 통과)
     */
    fun keeps(alert: DealAlert, allowTradeDrops: Boolean = false): Boolean {
        if (alert.locationLine().isBlank()) return false
        if (alert.diffPct >= DealAnalyzer.MAX_ABNORMAL_DROP_PCT) return false
        if (alert.mode == DealMode.TRADE_DROP && !allowTradeDrops) return false
        if (alert.mode == DealMode.QUOTE &&
            alert.diffPct >= AgencyListingFilter.STRICT_DISCOUNT_PCT &&
            alert.agency.isBlank() && alert.platform.isBlank()
        ) return false
        return true
    }

    /** 위치가 빈 알림·25% 이상 이상치·꺼진 급락 카드를 걸러 낸 목록 */
    fun sanitize(alerts: List<DealAlert>, allowTradeDrops: Boolean = false): List<DealAlert> =
        alerts.filter { keeps(it, allowTradeDrops) }

    /** 읽은 알림 중 버린 건수 — 저장값을 다시 쓸지 판단한다 */
    fun droppedCount(alerts: List<DealAlert>, allowTradeDrops: Boolean = false): Int =
        alerts.count { !keeps(it, allowTradeDrops) }
}
