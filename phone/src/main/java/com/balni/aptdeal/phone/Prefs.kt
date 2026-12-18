package com.balni.aptdeal.phone

import android.content.Context
import android.content.SharedPreferences
import com.balni.aptdeal.shared.calc.DealCandidate
import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.calc.TradePeriod
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.parse.MiniJson
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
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

    /**
     * v1.4 — 자동 스캔 간격(일). 0 이면 자동 스캔 안 함(수동).
     *
     * v1.3 이하에서는 분 단위(`interval_minutes` = 15·30·60·0)로 저장했다.
     * 새 키가 없고 옛 키만 있으면 [ScanInterval.migrateFromMinutes] 로 옮긴다
     * (분 단위 값은 모두 하루로, 옛 「수동」(0)은 그대로 끄기). 옮긴 뒤에는
     * 옛 키를 지워 두 번 변환되지 않게 한다.
     */
    var intervalDays: Int
        get() {
            val stored = sp.getInt(KEY_INTERVAL_DAYS, NO_INTERVAL)
            val legacyPresent = sp.contains(KEY_INTERVAL_MINUTES)
            if (stored != NO_INTERVAL) return ScanInterval.coerce(stored)
            val legacyMinutes = sp.getInt(KEY_INTERVAL_MINUTES, ScanInterval.OFF)
            val days = ScanInterval.resolveStoredDays(null, legacyMinutes, legacyPresent)
            sp.edit().putInt(KEY_INTERVAL_DAYS, days).remove(KEY_INTERVAL_MINUTES).apply()
            lastIntervalMigration = if (legacyPresent) legacyMinutes else null
            return days
        }
        set(value) = sp.edit().putInt(KEY_INTERVAL_DAYS, ScanInterval.coerce(value)).apply()

    /**
     * 마이그레이션 직후 화면에 안내하기 위한 값 — 옛 분 단위 값(없으면 null).
     * 앱을 새로 설치했거나 이미 일 단위면 null.
     */
    @Volatile
    var lastIntervalMigration: Int? = null
        private set

    /**
     * v1.17 — 마지막으로 스캔 예약(WorkManager)에 반영한 자동 스캔 간격(일).
     *
     * 검색 조건 화면(SettingsActivity)에서 간격을 바꾸면 이 값과 [intervalDays] 가 달라진다.
     * 메인 화면 onResume 에서 차이를 보고 한 번만 [DealMonitorService.rescheduleInterval] 를 부른다
     * (설정 화면에서 홈 키로 나갔다가 앱을 다시 열어도 예약이 새 간격으로 맞는다).
     */
    var lastScheduledIntervalDays: Int
        get() = sp.getInt(KEY_LAST_SCHEDULED_INTERVAL, -1)
        set(value) = sp.edit().putInt(KEY_LAST_SCHEDULED_INTERVAL, value).apply()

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

    /** 호가 검색 키가 하나라도 있는가 (없으면 급매물을 찾지 않고 키 입력 안내만 한다 — v1.9) */
    val hasQuoteKey: Boolean
        get() = (naverId.isNotBlank() && naverSecret.isNotBlank()) || kakaoKey.isNotBlank()

    /**
     * v1.9 — 실거래 급락 카드도 급매물에 함께 보여 줄지. **기본 꺼짐**.
     *
     * "최근 3개월 최저 실거래가"는 매물이 아니라 이미 팔린 거래라서 급매물로 소개하면 안 된다.
     * 그래도 원하는 사람만 켤 수 있게 옵션으로 둔다(켜야만 급락 카드가 목록에 섞인다).
     */
    var includeTradeDrops: Boolean
        get() = sp.getBoolean(KEY_INCLUDE_DROPS, false)
        set(value) = sp.edit().putBoolean(KEY_INCLUDE_DROPS, value).apply()

    var lastScanAt: Long
        get() = sp.getLong(KEY_LAST_SCAN, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_SCAN, value).apply()

    var lastStatus: String
        get() = sp.getString(KEY_LAST_STATUS, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_STATUS, value).apply()

    /** v1.6 — 마지막 스캔에서 직거래·이상치로 빼낸 건수 안내 (폰 결과줄에만 표시) */
    var lastFilterNote: String
        get() = sp.getString(KEY_LAST_FILTER_NOTE, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_FILTER_NOTE, value).apply()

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

    /** 마지막 스캔 결과(안경이 꺼져 있어도 폰이 기억) — 위치가 빈 알림은 내보내지 않는다 (v1.6) */
    var lastAlerts: List<DealAlert>
        get() {
            val raw = sp.getString(KEY_LAST_ALERTS, "") ?: ""
            if (raw.isBlank()) return emptyList()
            val arr = MiniJson.parseArray(raw) ?: return emptyList()
            val decoded = arr.mapNotNull { node ->
                val line = node as? String ?: return@mapNotNull null
                DealCodec.decodeDeal(line)
            }
            return AlertCachePolicy.sanitize(decoded, allowTradeDrops = includeTradeDrops)
        }
        set(value) = sp.edit()
            .putString(KEY_LAST_ALERTS, value.joinToString(",", "[", "]") { MiniJson.quote(DealCodec.encodeDeal(it)) })
            .putInt(KEY_CACHE_FORMAT, AlertCachePolicy.FORMAT_CURRENT)
            .apply()

    /**
     * v1.6 — 앱을 열 때 한 번, 예전 버전에서 저장한 캐시를 정리한다.
     *
     * v1.4 이하 캐시에는 위치(`loc`)가 없고, 직거래·이상치로 만들어진 가짜 급락 카드도 들어 있다.
     * v1.7 — v1.6 캐시도 알림 id 에 위치가 없고 동명이인 단지가 섞여 만들어졌으므로 함께 비운다.
     * v1.8 — v1.7 이하 캐시에 남은 25~39% 이상치 카드도 형식 4 로 올려 함께 비운다.
     * v1.9 — 검색 키 없이 만든 "실거래 급락" 카드·잘못된 기준가 카드를 형식 5 로 올려 비운다.
     * 정리했으면 true — 화면에서 [AlertCachePolicy.PURGE_NOTICE] 를 보여 준다.
     */
    fun migrateAlertCache(): Boolean {
        val raw = sp.getString(KEY_LAST_ALERTS, "") ?: ""
        val stored = if (raw.isBlank()) emptyList() else (MiniJson.parseArray(raw) ?: emptyList<Any?>())
        val purged = AlertCachePolicy.shouldPurge(cacheFormat, stored.size)
        if (purged) {
            sp.edit().remove(KEY_LAST_ALERTS).remove(KEY_ALERTED).apply()
            cacheFormat = AlertCachePolicy.FORMAT_CURRENT
            return true
        }
        // 위치가 빈 알림이 섞여 있으면 그것만 지운다 (배지 없는 카드가 남지 않게)
        val decoded = lastAlerts
        if (decoded.size != stored.size) lastAlerts = decoded
        cacheFormat = AlertCachePolicy.FORMAT_CURRENT
        return false
    }

    /** 저장된 캐시 형식 — 없으면 v1.5 이하(FORMAT_LEGACY) */
    var cacheFormat: Int
        get() = sp.getInt(KEY_CACHE_FORMAT, AlertCachePolicy.FORMAT_LEGACY)
        private set(value) = sp.edit().putInt(KEY_CACHE_FORMAT, value).apply()

    var scanStatus: ScanStatus
        get() = ScanStatus(
            scanLabel = ScanInterval.label(intervalDays),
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

    // ── v1.15: 주기 스캔 지속 상태 · 진단 ──────────────────────────

    /**
     * v1.15 — 「매물 찾기」가 켜져 있는가.
     *
     * 주기 스캔을 WorkManager 가 맡으면서 서비스가 항상 살아 있지 않게 되어,
     * 프로세스가 죽거나 재부팅해도 이 값으로 켜짐 상태를 기억한다.
     */
    var scanActive: Boolean
        get() = sp.getBoolean(KEY_SCAN_ACTIVE, false)
        set(value) = sp.edit().putBoolean(KEY_SCAN_ACTIVE, value).apply()

    /** v1.15 — 마지막 치명 예외 요약 (진단용). 다음 실행 때 화면에 보여 준다 */
    var lastCrashSummary: String
        get() = sp.getString(KEY_LAST_CRASH_SUMMARY, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_CRASH_SUMMARY, value).apply()

    var lastCrashAt: Long
        get() = sp.getLong(KEY_LAST_CRASH_AT, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_CRASH_AT, value).apply()

    /** 이미 사용자에게 보여 준 예외인가 */
    var lastCrashNotified: Boolean
        get() = sp.getBoolean(KEY_LAST_CRASH_NOTIFIED, false)
        set(value) = sp.edit().putBoolean(KEY_LAST_CRASH_NOTIFIED, value).apply()

    /** v1.15 — 포그라운드 시작 실패·타임아웃 같은 서비스 진단 기록 (마지막 한 줄) */
    var lastServiceNote: String
        get() = sp.getString(KEY_LAST_SERVICE_NOTE, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_SERVICE_NOTE, value).apply()

    /**
     * v1.15 — 크래시 직전에 부르므로 apply 가 아니라 **commit** 으로 바로 기록한다.
     * 프로세스가 곧 죽어도 SharedPreferences 파일에 남게 하려는 것.
     */
    fun recordCrash(summary: String, atMs: Long) {
        sp.edit()
            .putString(KEY_LAST_CRASH_SUMMARY, summary.take(800))
            .putLong(KEY_LAST_CRASH_AT, atMs)
            .putBoolean(KEY_LAST_CRASH_NOTIFIED, false)
            .commit()
    }

    /** 아직 보여 주지 않은 크래시 요약을 꺼내 간다 — 없으면 null */
    fun takeCrashNotice(): String? {
        val summary = lastCrashSummary
        if (summary.isBlank() || lastCrashNotified) return null
        lastCrashNotified = true
        return summary
    }

    companion object {
        private const val NAME = "balni_apt_deal_prefs"
        private const val KEY_PERIOD = "period_months"
        private const val KEY_REGIONS = "region_codes"
        private const val KEY_BAND = "area_band"
        private const val KEY_THRESHOLD = "threshold_pct"
        private const val KEY_INTERVAL_MINUTES = "interval_minutes"   // v1.3 이하 (분)
        private const val KEY_INTERVAL_DAYS = "interval_days"          // v1.4 (일)
        private const val KEY_LAST_SCHEDULED_INTERVAL = "last_scheduled_interval_days"   // v1.17
        private const val NO_INTERVAL = Int.MIN_VALUE
        private const val KEY_DATA_KEY = "data_go_kr_service_key"
        private const val KEY_NAVER_ID = "naver_client_id"
        private const val KEY_NAVER_SECRET = "naver_client_secret"
        private const val KEY_KAKAO_KEY = "kakao_rest_api_key"
        private const val KEY_INCLUDE_DROPS = "include_trade_drops"   // v1.9 (기본 false)
        private const val KEY_LAST_SCAN = "last_scan_at"
        private const val KEY_LAST_STATUS = "last_status"
        private const val KEY_LAST_FILTER_NOTE = "last_filter_note"   // v1.6
        private const val KEY_ALERTED = "alerted_ids"
        private const val KEY_LAST_ALERTS = "last_alerts"
        private const val KEY_CACHE_FORMAT = "alert_cache_format"   // v1.6
        private const val KEY_AUTO_PUSH = "auto_push_glasses"
        private const val KEY_VOICE = "voice_control_enabled"
        private const val KEY_PUSHED_GLASSES_VER = "pushed_glasses_version"
        private const val KEY_GLASSES_VER = "glasses_version_code"
        private const val KEY_GLASSES_VER_NAME = "glasses_version_name"
        private const val KEY_UPDATE_CHECKED_AT = "update_checked_at"
        private const val KEY_SCAN_ACTIVE = "scan_active"                    // v1.15
        private const val KEY_LAST_CRASH_SUMMARY = "last_crash_summary"      // v1.15
        private const val KEY_LAST_CRASH_AT = "last_crash_at"                // v1.15
        private const val KEY_LAST_CRASH_NOTIFIED = "last_crash_notified"    // v1.15
        private const val KEY_LAST_SERVICE_NOTE = "last_service_note"        // v1.15

        /** Balni 내비와 같은 카카오페이 송금 QR */
        const val SUPPORT_URL = "https://qr.kakaopay.com/281006011000037244641399"
    }
}

/** 후보 → 저장용 알림 */
fun DealCandidate.toAlert(): DealAlert = DealAlert.fromCandidate(this)
