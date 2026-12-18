package com.balni.aptdeal.phone

import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.protocol.DealAlert

/**
 * v1.15 — 한 번의 매물 스캔(실행 + 결과 저장)을 서비스와 WorkManager 작업이 함께 쓰도록 뺀 것.
 *
 * 예전에는 `DealMonitorService` 의 15초 티커가 포그라운드 서비스를 계속 붙잡은 채 스캔했다.
 * 이제 스캔은 [DealScanWorker](WorkManager) 가 하고, 「지금 한 번 스캔」·음성 명령만
 * 서비스가 [run] 을 부른다. 두 경로가 같은 규칙(검증·저장·중복 알림 방지)을 쓰게 한다.
 */
object ScanRunner {

    const val MSG_NO_DATA_KEY = "data.go.kr 서비스키를 먼저 입력하세요"
    const val MSG_NO_REGION = "지역을 하나 이상 선택하세요"

    /** 스캔 결과 — 화면·안경에 보여 줄 문구와 이번에 새로 알릴 매물 */
    data class Outcome(
        val ok: Boolean,
        val message: String,
        val filterNote: String,
        val alerts: List<DealAlert>,
        val fresh: List<DealAlert>,
        val apiCalls: Int
    )

    /** 스캔 전 설정 확인 — 문제가 있으면 안내 문구, 없으면 null */
    fun validate(prefs: Prefs): String? {
        if (prefs.dataKey.isBlank()) return MSG_NO_DATA_KEY
        if (RegionCatalog.resolve(prefs.regionCodes).isEmpty()) return MSG_NO_REGION
        return null
    }

    /** 진행 문구 — `스캔 중… 3개 지역` / `지금 한 번 스캔 중… 3개 지역` */
    fun progressMessage(regionsCount: Int, oneShot: Boolean): String =
        if (oneShot) "지금 한 번 스캔 중… ${regionsCount}개 지역" else "스캔 중… ${regionsCount}개 지역"

    /**
     * 실제 스캔을 돌리고 결과를 [Prefs] 에 저장한다.
     * 예외는 밖으로 던지지 않고 `스캔 오류: …` 결과로 돌려준다.
     */
    fun run(prefs: Prefs): Outcome {
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        return try {
            val tradeSource = ScanSources.trades(prefs)
            val scanner = DealScanner(
                tradeSource,
                ScanSources.blog(prefs),
                includeTradeDrops = prefs.includeTradeDrops
            )
            val result = scanner.scan(
                regions = regions,
                periodMonths = prefs.periodMonths,
                band = prefs.areaBand,
                thresholdPct = prefs.thresholdPct
            )
            // 상세 자료 0건·fallback 같은 안내는 결과 문장 뒤에 붙인다 (화면 상태줄·안경 상단)
            val note = tradeSource.lastNote?.takeIf { it.isNotBlank() }
            val message = if (note != null) "${result.message} · $note" else result.message
            // v1.6 → v1.8 — 직거래·25% 이상 이상치로 빼낸 건수는 폰 결과줄에만 알려 준다(안경 상태줄은 간결하게)
            prefs.lastFilterNote = result.filterNote
            // 이미 알림을 보낸 매물은 다시 보내지 않는다(폰 카드에는 남는다)
            val fresh = if (result.ok) result.alerts.filter { !prefs.wasAlerted(it.id) } else emptyList()
            if (result.ok) {
                prefs.lastScanAt = System.currentTimeMillis()
                prefs.lastAlerts = mergeAlerts(prefs.lastAlerts, result.alerts)
                prefs.markAlerted(fresh.map { it.id })
            }
            prefs.lastStatus = message
            Outcome(
                ok = result.ok,
                message = message,
                filterNote = result.filterNote,
                alerts = result.alerts,
                fresh = fresh,
                apiCalls = result.apiCalls
            )
        } catch (e: Exception) {
            val message = "스캔 오류: ${e.message}"
            prefs.lastFilterNote = ""
            prefs.lastStatus = message
            Outcome(false, message, "", emptyList(), emptyList(), 0)
        }
    }

    /** 최근 20건만 최신순으로 합친다 */
    fun mergeAlerts(old: List<DealAlert>, new: List<DealAlert>): List<DealAlert> {
        val map = LinkedHashMap<String, DealAlert>()
        old.forEach { map[it.id] = it }
        new.forEach { map[it.id] = it }
        return map.values.sortedByDescending { it.timeMs }.take(20)
    }
}
