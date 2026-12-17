package com.balni.aptdeal.shared.protocol

/**
 * 폰에 저장해 두는 **급매 후보 캐시**(`last_alerts`) 정리 규칙. (v1.6)
 *
 * 왜 필요한가 — v1.5 폰 앱 스크린샷에서 카드 맨 위 `인천 서해구 청라동` 배지가 보이지 않았다.
 * 원인은 v1.4 이하에서 저장된 캐시에 `"loc"` 키가 없어 디코드할 때 `location` 이 빈 문자열이 된 것이었다.
 * 게다가 그 캐시에는 직거래·공유지분 거래로 만들어진 91%·87.6% 짜리 가짜 급락 카드도 그대로 남아 있었다.
 *
 * 그래서 v1.6 은
 *  · 캐시 형식 번호를 저장해 두고, 위치가 들어간 형식보다 낮으면 **캐시를 통째로 비운다**(새로 스캔 유도)
 *  · 읽을 때 위치가 빈 알림은 화면에 내보내지 않는다(배지 없는 카드가 남지 않게)
 */
object AlertCachePolicy {

    /** 위치(`loc`)가 들어간 캐시 형식 — v1.6 */
    const val FORMAT_WITH_LOCATION = 2

    /** 지금 앱이 쓰는 형식 */
    const val FORMAT_CURRENT = FORMAT_WITH_LOCATION

    /** 형식 번호를 저장하기 전(≤v1.5) 캐시로 본다 */
    const val FORMAT_LEGACY = 1

    /** 예전 캐시를 지웠을 때 사용자에게 보여 주는 안내 */
    const val PURGE_NOTICE =
        "예전 버전에서 찾은 후보는 위치 정보가 없어 지웠습니다 — 「지금 한 번 스캔」으로 다시 찾아 주세요"

    /** 저장된 형식이 낮고 남은 알림이 있으면 통째로 비운다. */
    fun shouldPurge(storedFormat: Int, alertCount: Int): Boolean =
        alertCount > 0 && storedFormat < FORMAT_CURRENT

    /** 화면에 내보내도 되는 알림 — 위치가 비면 카드 맨 윗줄이 사라지므로 버린다. */
    fun keeps(alert: DealAlert): Boolean = alert.locationLine().isNotBlank()

    /** 위치가 빈 알림을 걸러 낸 목록 */
    fun sanitize(alerts: List<DealAlert>): List<DealAlert> = alerts.filter { keeps(it) }

    /** 읽은 알림 중 버린 건수 — 저장값을 다시 쓸지 판단한다 */
    fun droppedCount(alerts: List<DealAlert>): Int = alerts.count { !keeps(it) }
}
