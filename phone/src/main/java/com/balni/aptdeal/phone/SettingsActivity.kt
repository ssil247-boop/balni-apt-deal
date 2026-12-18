package com.balni.aptdeal.phone

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.UpdatePolicy
import java.time.LocalDate
import java.util.Locale

/**
 * v1.17 — 메인 우측 상단 ⚙ 버튼의 드롭다운 팝업(popup_settings_menu.xml)에서 고른
 * 설정 화면 하나만 여는 창.
 *
 *   · PANEL_CONDITIONS : 🔎 검색 조건 — 실거래가 비교 기간(6/9/12개월) · 지역(서울/인천/경기 + 구·시 자세히) ·
 *                        평형/면적 · 급매 기준 % · 자동 스캔 간격. v1.16 까지 메인 화면에 있던 검색 조건 카드를
 *                        v1.17 에서 이곳으로 옮겼다. 바꾸고 뒤로가기로 메인에 돌아오면 [MainActivity.onResume] 이
 *                        조건 1줄 요약을 다시 그리고, 스캔 간격이 바뀌었으면 [DealMonitorService.rescheduleInterval] 로
 *                        다음 스캔 예약을 새 간격에 맞춘다.
 *   · PANEL_API        : 🔑 API 입력 — data.go.kr · 네이버 Client ID/Secret · 카카오 REST API 키 + 저장 + 상태
 *   · PANEL_UPDATE     : 🔄 펌업 (앱 업데이트) — 현재 버전 v1.17 · 최신 버전 확인 · 앱 펌업 · sha256 안내
 *   · PANEL_SUPPORT    : ☕ 후원하기 — 카카오페이 후원 QR 열기 + 법적 고지·출처 안내
 *
 * 「고급 검색 · 매물 직접 비교」는 v1.16 메인 화면(activity_main.xml)으로 나왔다.
 * 폰 단독 앱: 안경 연결·안경 음성 제어·안경 자동 펌업 항목은 없다.
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PANEL = "panel"
        const val PANEL_CONDITIONS = "conditions"
        const val PANEL_API = "api"
        const val PANEL_UPDATE = "update"
        const val PANEL_SUPPORT = "support"

        fun intent(context: Context, panel: String): Intent =
            Intent(context, SettingsActivity::class.java).putExtra(EXTRA_PANEL, panel)
    }

    private lateinit var prefs: Prefs
    private val updater by lazy { UpdateManager(this, prefs) }
    private var panel: String = PANEL_API
    private var suppressWrites = false

    private lateinit var titleText: TextView
    private lateinit var panelConditions: View
    private lateinit var panelApi: View
    private lateinit var panelUpdate: View
    private lateinit var panelSupport: View

    // 🔎 검색 조건
    private lateinit var periodGroup: RadioGroup
    private lateinit var periodHint: TextView
    private lateinit var sidoSeoul: CheckBox
    private lateinit var sidoIncheon: CheckBox
    private lateinit var sidoGyeonggi: CheckBox
    private lateinit var regionSummary: TextView
    private lateinit var areaGroup: RadioGroup
    private lateinit var thresholdGroup: RadioGroup
    private lateinit var intervalGroup: RadioGroup
    private lateinit var intervalHint: TextView

    // 🔑 API 입력
    private lateinit var inputDataKey: EditText
    private lateinit var inputNaverId: EditText
    private lateinit var inputNaverSecret: EditText
    private lateinit var inputKakaoKey: EditText
    private lateinit var keyStatus: TextView
    private lateinit var quoteKeyHint: TextView

    // 🔄 펌업
    private lateinit var updateStatusText: TextView
    private lateinit var versionText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        prefs = Prefs(this)
        panel = intent.getStringExtra(EXTRA_PANEL) ?: PANEL_API
        bindViews()
        loadSettings()
        wireListeners()
        showPanel(panel)
        if (panel == PANEL_UPDATE) checkForUpdate(showDialog = false)
    }

    private fun bindViews() {
        titleText = findViewById(R.id.tvSettingsTitle)
        panelConditions = findViewById(R.id.panelConditions)
        panelApi = findViewById(R.id.panelApi)
        panelUpdate = findViewById(R.id.panelUpdate)
        panelSupport = findViewById(R.id.panelSupport)

        periodGroup = findViewById(R.id.periodGroup)
        periodHint = findViewById(R.id.periodHint)
        sidoSeoul = findViewById(R.id.sidoSeoul)
        sidoIncheon = findViewById(R.id.sidoIncheon)
        sidoGyeonggi = findViewById(R.id.sidoGyeonggi)
        regionSummary = findViewById(R.id.regionSummary)
        areaGroup = findViewById(R.id.areaGroup)
        thresholdGroup = findViewById(R.id.thresholdGroup)
        intervalGroup = findViewById(R.id.intervalGroup)
        intervalHint = findViewById(R.id.intervalHint)

        inputDataKey = findViewById(R.id.inputDataKey)
        inputNaverId = findViewById(R.id.inputNaverId)
        inputNaverSecret = findViewById(R.id.inputNaverSecret)
        inputKakaoKey = findViewById(R.id.inputKakaoKey)
        keyStatus = findViewById(R.id.keyStatus)
        quoteKeyHint = findViewById(R.id.quoteKeyHint)
        updateStatusText = findViewById(R.id.updateStatusText)
        versionText = findViewById(R.id.versionText)
        versionText.text = "v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) · 개인 개발·테스트용 빌드"
    }

    private fun loadSettings() {
        inputDataKey.setText(prefs.dataKey)
        inputNaverId.setText(prefs.naverId)
        inputNaverSecret.setText(prefs.naverSecret)
        inputKakaoKey.setText(prefs.kakaoKey)
        updateKeyStatus()
        loadConditions()
    }

    private fun wireListeners() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSaveKeys).setOnClickListener { saveKeys() }
        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener { checkForUpdate(showDialog = true) }
        findViewById<Button>(R.id.btnSupport).setOnClickListener { openUrl(prefs.supportUrl) }
        wireConditionListeners()
    }

    /** 드롭다운에서 고른 화면 하나만 보여 준다 (나머지 세 패널은 GONE) */
    private fun showPanel(which: String) {
        panel = which
        panelConditions.visibility = if (which == PANEL_CONDITIONS) View.VISIBLE else View.GONE
        panelApi.visibility = if (which == PANEL_API) View.VISIBLE else View.GONE
        panelUpdate.visibility = if (which == PANEL_UPDATE) View.VISIBLE else View.GONE
        panelSupport.visibility = if (which == PANEL_SUPPORT) View.VISIBLE else View.GONE
        titleText.setText(
            when (which) {
                PANEL_CONDITIONS -> R.string.title_conditions
                PANEL_UPDATE -> R.string.title_update
                PANEL_SUPPORT -> R.string.title_support
                else -> R.string.title_api
            }
        )
        if (which == PANEL_API) updateKeyStatus()
        if (which == PANEL_CONDITIONS) loadConditions()
    }

    // ── 🔎 검색 조건 (v1.17: 메인 화면에서 이곳으로 옮김) ────────────────

    private fun loadConditions() {
        suppressWrites = true
        when (prefs.periodMonths) {
            9 -> periodGroup.check(R.id.period9)
            12 -> periodGroup.check(R.id.period12)
            else -> periodGroup.check(R.id.period6)
        }
        when (prefs.areaBand) {
            AreaBand.BAND_20 -> areaGroup.check(R.id.area20)
            AreaBand.BAND_30 -> areaGroup.check(R.id.area30)
            AreaBand.OVER_40 -> areaGroup.check(R.id.area40)
            else -> areaGroup.check(R.id.areaAll)
        }
        when (prefs.thresholdPct.toInt()) {
            3 -> thresholdGroup.check(R.id.thr3)
            7 -> thresholdGroup.check(R.id.thr7)
            10 -> thresholdGroup.check(R.id.thr10)
            else -> thresholdGroup.check(R.id.thr5)
        }
        when (prefs.intervalDays) {
            0 -> intervalGroup.check(R.id.intOff)
            1 -> intervalGroup.check(R.id.int1d)
            7 -> intervalGroup.check(R.id.int7d)
            else -> intervalGroup.check(R.id.intManual)
        }
        updateIntervalHint()
        syncSidoChecks()
        updatePeriodHint()
        updateRegionSummary()
        suppressWrites = false
    }

    private fun wireConditionListeners() {
        periodGroup.setOnCheckedChangeListener { _, id ->
            if (suppressWrites) return@setOnCheckedChangeListener
            prefs.periodMonths = when (id) {
                R.id.period9 -> 9
                R.id.period12 -> 12
                else -> 6
            }
            updatePeriodHint()
        }

        areaGroup.setOnCheckedChangeListener { _, id ->
            if (suppressWrites) return@setOnCheckedChangeListener
            prefs.areaBand = when (id) {
                R.id.area20 -> AreaBand.BAND_20
                R.id.area30 -> AreaBand.BAND_30
                R.id.area40 -> AreaBand.OVER_40
                else -> AreaBand.ALL
            }
        }

        thresholdGroup.setOnCheckedChangeListener { _, id ->
            if (suppressWrites) return@setOnCheckedChangeListener
            prefs.thresholdPct = when (id) {
                R.id.thr3 -> 3.0
                R.id.thr7 -> 7.0
                R.id.thr10 -> 10.0
                else -> 5.0
            }
        }

        intervalGroup.setOnCheckedChangeListener { _, id ->
            if (suppressWrites) return@setOnCheckedChangeListener
            when (id) {
                R.id.int1d -> applyIntervalDays(ScanInterval.DEFAULT_DAYS)
                R.id.int7d -> applyIntervalDays(7)
                R.id.intOff -> applyIntervalDays(ScanInterval.OFF)
                // 「수동입력」은 아래 버튼 클릭 리스너가 다이얼로그를 연다
                // (이미 선택된 칩을 다시 눌러 값을 바꾸는 경우에도 열리도록)
            }
        }
        // 이미 「수동입력」이 선택된 상태에서 한 번 더 누르면 다이얼로그를 다시 연다
        findViewById<RadioButton>(R.id.intManual).setOnClickListener { showManualIntervalDialog() }

        sidoSeoul.setOnClickListener { onSidoToggled(Sido.SEOUL, sidoSeoul.isChecked) }
        sidoIncheon.setOnClickListener { onSidoToggled(Sido.INCHEON, sidoIncheon.isChecked) }
        sidoGyeonggi.setOnClickListener { onSidoToggled(Sido.GYEONGGI, sidoGyeonggi.isChecked) }

        findViewById<Button>(R.id.btnPickRegions).setOnClickListener { showRegionDialog() }
    }

    private fun updatePeriodHint() {
        val window = TradeWindow.of(LocalDate.now(), prefs.period)
        periodHint.text = "${window.label()} 실거래가와 비교"
    }

    private fun onSidoToggled(sido: Sido, checked: Boolean) {
        val current = prefs.regionCodes.toMutableSet()
        val codes = RegionCatalog.codesOf(sido)
        if (checked) current.addAll(codes) else current.removeAll(codes.toSet())
        prefs.regionCodes = RegionCatalog.resolve(current).map { it.lawdCd }
        updateRegionSummary()
    }

    private fun syncSidoChecks() {
        val codes = prefs.regionCodes.toSet()
        sidoSeoul.isChecked = codes.containsAll(RegionCatalog.codesOf(Sido.SEOUL)) && codes.isNotEmpty()
        sidoIncheon.isChecked = codes.containsAll(RegionCatalog.codesOf(Sido.INCHEON)) && codes.isNotEmpty()
        sidoGyeonggi.isChecked = codes.containsAll(RegionCatalog.codesOf(Sido.GYEONGGI)) && codes.isNotEmpty()
    }

    private fun updateRegionSummary() {
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        regionSummary.text = when {
            regions.isEmpty() -> "선택된 지역 없음 — 시/도를 누르거나 '구·시 자세히 선택'"
            regions.size <= 4 -> regions.joinToString(", ") { it.fullName }
            else -> {
                val head = regions.take(4).joinToString(", ") { it.fullName }
                "$head 외 ${regions.size - 4}곳 (총 ${regions.size}곳)"
            }
        }
        syncSidoChecks()
    }

    private fun showRegionDialog() {
        val all = RegionCatalog.all
        val labels = all.map { it.displayName }.toTypedArray()
        val checked = all.map { prefs.regionCodes.contains(it.lawdCd) }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("지역 선택 (중복 가능)")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("저장") { _, _ ->
                val picked = all.filterIndexed { index, _ -> checked[index] }.map { it.lawdCd }
                prefs.regionCodes = picked
                updateRegionSummary()
            }
            .setNeutralButton("전체 해제") { _, _ ->
                prefs.regionCodes = emptyList()
                updateRegionSummary()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun updateIntervalHint() {
        val days = prefs.intervalDays
        val base = ScanInterval.detailLabel(days)
        val migrated = prefs.lastIntervalMigration
        intervalHint.text = if (migrated != null && migrated > 0) {
            "$base · 이전 ${migrated}분 간격을 하루로 바꿨습니다"
        } else {
            base
        }
    }

    /**
     * 간격 저장 → 칩·안내줄 갱신.
     * v1.17 — 스캔 예약 재동기화([DealMonitorService.rescheduleInterval])는 메인 화면 onResume 이 한다:
     * [Prefs.lastScheduledIntervalDays] 와 [Prefs.intervalDays] 가 달라지면 메인이 돌아올 때 한 번 재예약한다.
     */
    private fun applyIntervalDays(days: Int) {
        val value = ScanInterval.coerce(days)
        prefs.intervalDays = value
        val previous = suppressWrites
        suppressWrites = true
        when (value) {
            0 -> intervalGroup.check(R.id.intOff)
            1 -> intervalGroup.check(R.id.int1d)
            7 -> intervalGroup.check(R.id.int7d)
            else -> intervalGroup.check(R.id.intManual)
        }
        suppressWrites = previous
        updateIntervalHint()
        Toast.makeText(this, ScanInterval.detailLabel(value), Toast.LENGTH_SHORT).show()
    }

    /** 「수동입력」 — 1~365일을 직접 입력받아 저장한다. 빈칸·0·음수·초과는 거부 */
    private fun showManualIntervalDialog() {
        val current = prefs.intervalDays
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "일 수 (1~365) — 예: 3"
            setText(if (current > 0) current.toString() else "")
            setSelectAllOnFocus(true)
            textSize = 18f
        }
        val density = resources.displayMetrics.density
        val container = android.widget.FrameLayout(this).apply {
            setPadding((24 * density).toInt(), (8 * density).toInt(), (24 * density).toInt(), 0)
            addView(
                input,
                android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("자동 스캔 간격 직접 입력")
            .setMessage("며칠마다 매물을 찾을지 1~365 사이로 입력하세요. (예: 3일, 14일, 30일)")
            .setView(container)
            .setPositiveButton("저장", null)
            .setNegativeButton("취소") { _, _ -> syncIntervalChips() }
            .create()
        dialog.setOnCancelListener { syncIntervalChips() }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val days = ScanInterval.parseDays(input.text.toString())
                if (days == null) {
                    input.error = "1~365 사이 숫자를 입력하세요"
                    Toast.makeText(this, "1~365 사이 숫자만 저장할 수 있습니다", Toast.LENGTH_SHORT).show()
                } else {
                    applyIntervalDays(days)
                    dialog.dismiss()
                }
            }
            input.requestFocus()
        }
        dialog.show()
    }

    /** 저장된 일 수에 맞춰 칩을 다시 고른다 (다이얼로그 취소·마이그레이션 후) */
    private fun syncIntervalChips() {
        val previous = suppressWrites
        suppressWrites = true
        when (prefs.intervalDays) {
            0 -> intervalGroup.check(R.id.intOff)
            1 -> intervalGroup.check(R.id.int1d)
            7 -> intervalGroup.check(R.id.int7d)
            else -> intervalGroup.check(R.id.intManual)
        }
        suppressWrites = previous
    }

    // ── 🔑 API 입력 ─────────────────────────────────────────────────────

    private fun saveKeys() {
        prefs.dataKey = inputDataKey.text.toString()
        prefs.naverId = inputNaverId.text.toString()
        prefs.naverSecret = inputNaverSecret.text.toString()
        prefs.kakaoKey = inputKakaoKey.text.toString()
        updateKeyStatus()
        Toast.makeText(this, "키를 이 휴대폰에 저장했습니다", Toast.LENGTH_SHORT).show()
    }

    private fun updateKeyStatus() {
        val data = if (prefs.dataKey.isBlank()) "실거래가 키 없음" else "실거래가 키 저장됨"
        val naver = if (prefs.naverId.isBlank() || prefs.naverSecret.isBlank()) "네이버 없음" else "네이버 저장됨"
        val kakao = if (prefs.kakaoKey.isBlank()) "카카오 없음" else "카카오 저장됨"
        // v1.9 — 급매물은 블로그·웹 게시글(호가)에서만 찾는다
        val mode = when {
            prefs.hasQuoteKey && prefs.includeTradeDrops -> "블로그·웹 급매물 + 실거래 급락(옵션 켬)"
            prefs.hasQuoteKey -> "블로그·웹 급매물만"
            else -> "급매물 검색 키 없음 — 카카오 REST API 키(무료) 필요"
        }
        keyStatus.text = "$data · $naver · $kakao → $mode"
        quoteKeyHint.visibility = if (prefs.hasQuoteKey) View.GONE else View.VISIBLE
    }

    // ── 🔄 펌업 (앱 업데이트) ──────────────────────────────────────────

    /** 최신 릴리스 확인 — 화면을 열 때 조용히, 버튼을 누르면 결과 창까지 */
    private fun checkForUpdate(showDialog: Boolean) {
        updateStatusText.text = "업데이트 확인 중…"
        updater.checkAsync(force = true) { result ->
            if (isFinishing || isDestroyed) return@checkAsync
            updateStatusText.text = UpdatePolicy.phoneStatusText(
                BuildConfig.VERSION_CODE,
                BuildConfig.VERSION_NAME,
                result.remote
            )
            if (showDialog) showUpdateDialog(result)
        }
    }

    private fun showUpdateDialog(result: UpdateManager.Check) {
        val remote = result.remote
        if (remote == null) {
            AlertDialog.Builder(this)
                .setTitle("업데이트 확인")
                .setMessage(result.message)
                .setPositiveButton("확인", null)
                .show()
            return
        }
        val phoneNewer = UpdatePolicy.isNewer(remote.versionCode, BuildConfig.VERSION_CODE)
        val builder = StringBuilder()
        builder.append("현재 폰 v").append(BuildConfig.VERSION_NAME)
            .append(" (versionCode ").append(BuildConfig.VERSION_CODE).append(")\n")
        builder.append("릴리스 ").append(remote.displayVersion())
            .append(" (versionCode ").append(remote.versionCode).append(")\n\n")
        builder.append(if (phoneNewer) "새 폰 앱이 있습니다 — '앱 펌업'을 누르면 내려받아 설치합니다." else "폰 앱은 최신입니다.")
        remote.phoneApk?.let { builder.append("\n폰 APK ").append(mbText(it.size)) }
        remote.publishedAt.take(10).takeIf { it.isNotBlank() }?.let { builder.append("\n게시 ").append(it) }

        AlertDialog.Builder(this)
            .setTitle("업데이트 확인")
            .setMessage(builder.toString())
            .setPositiveButton(if (phoneNewer) "앱 펌업" else "최신") { _, _ ->
                if (phoneNewer) runPhoneUpdate()
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun mbText(bytes: Long): String =
        if (bytes <= 0L) "" else String.format(Locale.KOREA, "%.1fMB", bytes / 1024.0 / 1024.0)

    /** 폰 앱 자체 업데이트 — 내려받아 SHA-256 확인 후 설치 화면을 연다 */
    private fun runPhoneUpdate() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("폰 앱 업데이트")
            .setMessage("새 버전 내려받는 중… 0%")
            .setCancelable(false)
            .setNegativeButton("취소", null)
            .create()
        dialog.show()
        updater.downloadAsync(ReleaseInfo.PHONE_ASSET, onProgress = { sent, total ->
            runOnUiThread { dialog.setMessage(UpdatePolicy.downloadProgressText(sent, total)) }
        }) { download ->
            dialog.dismiss()
            if (!download.ok || download.file == null) {
                Toast.makeText(this, download.message, Toast.LENGTH_LONG).show()
                return@downloadAsync
            }
            val error = updater.install(download.file)
            if (error == null) {
                Toast.makeText(this, "설치 화면에서 '설치'를 눌러 주세요", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                if (!updater.canInstallPackages()) updater.openInstallPermissionSettings()
            }
        }
    }

    // ── ☕ 후원하기 ──────────────────────────────────────────────────────

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "링크를 열 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
