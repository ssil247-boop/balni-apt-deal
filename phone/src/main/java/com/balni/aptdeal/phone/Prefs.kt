package com.balni.aptdeal.phone

import android.content.Context
import android.content.SharedPreferences
import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.TradePeriod
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.MiniJson
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.protocol.ScanStatus

/**
 * 이 휴대폰에만 저장하는 설정·키 보관소.
 * API 키는 앱 코드나 저장소에 넣지 않고 여기(SharedPreferences)에만 둔다.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var periodMonths: Int
        get() = sp.getInt(KEY_PERIOD, 6)
        set(value) = sp.edit().putInt(KEY_PERIOD, value).apply()

    val period: TradePeriod get() = TradePeriod.fromMonths(periodMonths)

    /** 선택한 법정동코드 목록 (비어 있으면 미선택) */
    var regionCodes: List<String>
        get() = RegionCatalog.parseCodes(sp.getString(KEY_REGIONS, ""))
        set(value) = sp.edit().putString(KEY_REGIONS, value.joinToString(",")).apply()

    var areaBand: AreaBand
        get() = runCatching { AreaBand.valueOf(sp.getString(KEY_BAND, AreaBand.ALL.name)!!) }
            .getOrDefault(AreaBand.ALL)
        set(value) = sp.edit().putString(KEY_BAND, value.name).apply()

    var thresholdPct: Double
        get() = sp.getFloat(KEY_THRESHOLD, 5f).toDouble()
        set(value) = sp.edit().putFloat(KEY_THRESHOLD, value.toFloat()).apply()

    /** 자동 스캔 간격(분) — 0 이면 수동 */
    var intervalMinutes: Int
        get() = sp.getInt(KEY_INTERVAL, 15)
        set(value) = sp.edit().putInt(KEY_INTERVAL, value).apply()

    var dataKey: String
        get() = sp.getString(KEY_DATA_KEY, "") ?: ""
        set(value) = sp.edit().putString(KEY_DATA_KEY, value.trim()).apply()

    var naverId: String
        get() = sp.getString(KEY_NAVER_ID, "") ?: ""
        set(value) = sp.edit().putString(KEY_NAVER_ID, value.trim()).apply()

    var naverSecret: String
        get() = sp.getString(KEY_NAVER_SECRET, "") ?: ""
        set(value) = sp.edit().putString(KEY_NAVER_SECRET, value.trim()).apply()

    /** v1.3 — 카카오 REST API 키 (선택). 네이버 키가 없어도 호가 글을 읽는다. */
    var kakaoKey: String
        get() = sp.getString(KEY_KAKAO_KEY, "") ?: ""
        set(value) = sp.edit().putString(KEY_KAKAO_KEY, value.trim()).apply()

    /** 호가 검색 키가 하나라도 있는가 (없으면 실거래 급락 모드로 동작) */
    val hasQuoteKey: Boolean
        get() = (naverId.isNotBlank() && naverSecret.isNotBlank()) || kakaoKey.isNotBlank()

    var lastScanAt: Long
        get() = sp.getLong(KEY_LAST_SCAN, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_SCAN, value).apply()

    var lastStatus: String
        get() = sp.getString(KEY_LAST_STATUS, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_STATUS, value).apply()

    /** 이미 알림을 보낸 후보 id — 같은 매물을 두 번 알리지 않는다 */
    private var alertedIds: MutableSet<String>
        get() = (sp.getStringSet(KEY_ALERTED, emptySet()) ?: emptySet()).toMutableSet()
        set(value) = sp.edit().putStringSet(KEY_ALERTED, value).apply()

    fun wasAlerted(id: String): Boolean = alertedIds.contains(id)

    fun markAlerted(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val set = alertedIds
        set.addAll(ids)
        // 너무 커지지 않게 최근 500개만 유지
        val trimmed = if (set.size > 500) set.toList().takeLast(500).toSet() else set
        alertedIds = trimmed.toMutableSet()
    }

    /** 마지막 스캔 결과(안경이 꺼져 있어도 폰이 기억) */
    var lastAlerts: List<DealAlert>
        get() {
            val raw = sp.getString(KEY_LAST_ALERTS, "") ?: ""
            if (raw.isBlank()) return emptyList()
            val arr = MiniJson.parseArray(raw) ?: return emptyList()
            return arr.mapNotNull { node ->
                val line = node as? String ?: return@mapNotNull null
                DealCodec.decodeDeal(line)
            }
        }
        set(value) = sp.edit()
            .putString(KEY_LAST_ALERTS, value.joinToString(",", "[", "]") { MiniJson.quote(DealCodec.encodeDeal(it)) })
            .apply()

    var scanStatus: ScanStatus
        get() = ScanStatus(
            scanLabel = if (intervalMinutes <= 0) "수동" else "${intervalMinutes}분",
            count = lastAlerts.size,
            message = lastStatus
        )
        set(value) {
            lastStatus = value.message
        }

    /** 앱 정보 화면·후원 링크 */
    val supportUrl: String get() = SUPPORT_URL

    // ── v1.2: 업데이트·펌업·음성 제어 ─────────────────────────────────

    /** 연결 시 안경 자동 펌업 (기본 켜짐) */
    var autoPushGlasses: Boolean
        get() = sp.getBoolean(KEY_AUTO_PUSH, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_PUSH, value).apply()

    /** 안경 음성 제어 (기본 꺼짐 — 켜면 안경 한 번 탭이 음성 명령이 된다) */
    var voiceControlEnabled: Boolean
        get() = sp.getBoolean(KEY_VOICE, false)
        set(value) = sp.edit().putBoolean(KEY_VOICE, value).apply()

    /** 같은 안경 버전을 두 번 밀지 않기 위해 기억하는 마지막 성공 versionCode */
    var lastPushedGlassesVersionCode: Int
        get() = sp.getInt(KEY_PUSHED_GLASSES_VER, 0)
        set(value) = sp.edit().putInt(KEY_PUSHED_GLASSES_VER, value).apply()

    /** 안경이 마지막으로 알려 준 안경 앱 버전 (모르면 -1) */
    var glassesVersionCode: Int
        get() = sp.getInt(KEY_GLASSES_VER, -1)
        set(value) = sp.edit().putInt(KEY_GLASSES_VER, value).apply()

    var glassesVersionName: String
        get() = sp.getString(KEY_GLASSES_VER_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_GLASSES_VER_NAME, value).apply()

    var lastUpdateCheckAt: Long
        get() = sp.getLong(KEY_UPDATE_CHECKED_AT, 0L)
        set(value) = sp.edit().putLong(KEY_UPDATE_CHECKED_AT, value).apply()

    companion object {
        private const val NAME = "balni_apt_deal_prefs"
        private const val KEY_PERIOD = "period_months"
        private const val KEY_REGIONS = "region_codes"
        private const val KEY_BAND = "area_band"
        private const val KEY_THRESHOLD = "threshold_pct"
        private const val KEY_INTERVAL = "interval_minutes"
        private const val KEY_DATA_KEY = "data_go_kr_service_key"
        private const val KEY_NAVER_ID = "naver_client_id"
        private const val KEY_NAVER_SECRET = "naver_client_secret"
        private const val KEY_KAKAO_KEY = "kakao_rest_api_key"
        private const val KEY_LAST_SCAN = "last_scan_at"
        private const val KEY_LAST_STATUS = "last_status"
        private const val KEY_ALERTED = "alerted_ids"
        private const val KEY_LAST_ALERTS = "last_alerts"
        private const val KEY_AUTO_PUSH = "auto_push_glasses"
        private const val KEY_VOICE = "voice_control_enabled"
        private const val KEY_PUSHED_GLASSES_VER = "pushed_glasses_version"
        private const val KEY_GLASSES_VER = "glasses_version_code"
        private const val KEY_GLASSES_VER_NAME = "glasses_version_name"
        private const val KEY_UPDATE_CHECKED_AT = "update_checked_at"

        /** Balni 내비와 같은 카카오페이 송금 QR */
        const val SUPPORT_URL = "https://qr.kakaopay.com/281006011000037244641399"
    }
}

/** 후보 → 저장용 알림 */
fun DealCandidate.toAlert(): DealAlert = DealAlert.fromCandidate(this)
