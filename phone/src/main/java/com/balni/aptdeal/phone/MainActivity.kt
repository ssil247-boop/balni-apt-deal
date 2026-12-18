package com.balni.aptdeal.phone

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.balni.aptdeal.shared.calc.ScanInterval
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.ui.DealCardTexts
import com.balni.aptdeal.shared.update.UpdatePolicy
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * v1.16 — 심플해진 메인 화면.
 *
 *   ① 매물 찾기 시작/종료 (+ 지금 한 번 스캔)
 *   ② 검색 조건 (기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격 — 콤팩트)
 *   ③ 고급 검색 · 매물 직접 비교 (실거래 급락도 함께 보기 스위치 · 단지명/면적/호가 비교 · 테스트 알림)
 *   ④ 결과값 (급매 후보 카드 목록 + 빈 상태 안내)
 *
 * 우측 상단 ⚙ 버튼을 누르면 그 아래에 둥근 흰색 드롭다운 팝업([popup_settings_menu.xml])이 뜨고
 *   · 🔑 API 입력        → [SettingsActivity] PANEL_API
 *   · 🔄 펌업 (업데이트) → [SettingsActivity] PANEL_UPDATE
 *   · ☕ 후원하기        → [SettingsActivity] PANEL_SUPPORT
 * 한 화면이 바로 열린다.
 * 안경 연결·음성 검색 기능은 v1.16 에서 삭제했다 (폰 단독 앱).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private var suppressWrites = false

    private lateinit var btnSettings: ImageButton
    private lateinit var btnToggle: Button
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var lastScanText: TextView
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
    private lateinit var candidateContainer: LinearLayout
    private lateinit var emptyResult: TextView
    private lateinit var btnScanNow: Button
    private lateinit var updateBanner: TextView
    private lateinit var switchTradeDrops: Switch
    private lateinit var inputComplex: EditText
    private lateinit var inputArea: EditText
    private lateinit var inputAsking: EditText
    private var settingsPopup: PopupWindow? = null
    private val updater by lazy { UpdateManager(this, prefs) }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshRunningState()
            renderAlerts(prefs.lastAlerts)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        bindViews()
        // v1.15 — WorkManager 예약 기반 「매물 찾기」 켜짐 상태를 프로세스 메모리에 반영
        DealMonitorService.syncScanState(this)
        // v1.6 → v1.8 — 예전 캐시(위치 없음·직거래 이상치·25~39% 이상치 카드)를 먼저 정리한다
        val purged = prefs.migrateAlertCache()
        loadSettings()
        wireListeners()
        requestNotificationPermission()
        refreshRunningState()
        renderAlerts(prefs.lastAlerts)
        if (purged) {
            Toast.makeText(this, AlertCachePolicy.PURGE_NOTICE, Toast.LENGTH_LONG).show()
        }
        // v1.15 — 지난 실행에서 예상치 못한 크래시가 있었다면 원인 요약을 한 번 보여 준다
        prefs.takeCrashNotice()?.let { summary ->
            AlertDialog.Builder(this)
                .setTitle("지난 실행에서 앱이 비정상 종료되었습니다")
                .setMessage(summary)
                .setPositiveButton("확인", null)
                .show()
        }
        checkUpdateBanner()
    }

    override fun onResume() {
        super.onResume()
        // 설정 화면(⚙)에서 API 키·급락 옵션·조건을 바꾸고 돌아오면 다시 읽는다
        loadSettings()
        renderAlerts(prefs.lastAlerts)
        refreshRunningState()
    }

    private fun bindViews() {
        btnSettings = findViewById(R.id.btnSettings)
        btnToggle = findViewById(R.id.btnToggleScan)
        statusDot = findViewById(R.id.statusDot)
        statusText = findViewById(R.id.statusText)
        lastScanText = findViewById(R.id.lastScanText)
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
        candidateContainer = findViewById(R.id.candidateContainer)
        emptyResult = findViewById(R.id.emptyResult)
        btnScanNow = findViewById(R.id.btnScanNow)
        updateBanner = findViewById(R.id.updateBanner)
        switchTradeDrops = findViewById(R.id.switchTradeDrops)
        inputComplex = findViewById(R.id.inputComplex)
        inputArea = findViewById(R.id.inputArea)
        inputAsking = findViewById(R.id.inputAsking)

        areaGroup.check(R.id.areaAll)
        thresholdGroup.check(R.id.thr5)
        periodGroup.check(R.id.period6)
        syncIntervalChips()
    }

    // ── 검색 조건 불러오기 ─────────────────────────────────────────────

    private fun loadSettings() {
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
        switchTradeDrops.isChecked = prefs.includeTradeDrops
        suppressWrites = false
    }

    private fun wireListeners() {
        btnSettings.setOnClickListener { showSettingsPopup() }
        updateBanner.setOnClickListener { openSettingsPanel(SettingsActivity.PANEL_UPDATE) }

        // ③ 고급 검색 · 매물 직접 비교 — v1.16 에서 메인으로 다시 나온 항목들
        switchTradeDrops.setOnCheckedChangeListener { _, checked ->
            if (suppressWrites) return@setOnCheckedChangeListener
            prefs.includeTradeDrops = checked
        }
        findViewById<Button>(R.id.btnCompare).setOnClickListener { runManualCompare() }
        findViewById<Button>(R.id.btnTestAlert).setOnClickListener {
            DealMonitorService.showTestAlert(this)
            Toast.makeText(this, "가상 급매 카드를 결과 목록에 넣었습니다", Toast.LENGTH_SHORT).show()
            renderAlerts(prefs.lastAlerts)
        }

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

        btnToggle.setOnClickListener {
            if (DealMonitorService.isScanRunning()) {
                DealMonitorService.stopScan(this@MainActivity)
                Toast.makeText(this@MainActivity, "매물 찾기를 종료합니다", Toast.LENGTH_SHORT).show()
            } else {
                if (prefs.dataKey.isBlank()) {
                    Toast.makeText(this@MainActivity, "⚙ → 🔑 API 입력에서 공식 API 키(data.go.kr)를 먼저 저장하세요", Toast.LENGTH_LONG).show()
                    openSettingsPanel(SettingsActivity.PANEL_API)
                    return@setOnClickListener
                }
                if (warnIfNoQuoteKey()) {
                    btnToggle.postDelayed({ refreshRunningState() }, 400)
                    return@setOnClickListener
                }
                DealMonitorService.startScan(this@MainActivity)
                Toast.makeText(this@MainActivity, "매물 찾기를 시작합니다", Toast.LENGTH_SHORT).show()
            }
            btnToggle.postDelayed({ refreshRunningState() }, 400)
        }
        btnScanNow.setOnClickListener {
            if (prefs.dataKey.isBlank()) {
                Toast.makeText(this, "⚙ → 🔑 API 입력에서 data.go.kr 서비스키를 먼저 입력하세요", Toast.LENGTH_SHORT).show()
                openSettingsPanel(SettingsActivity.PANEL_API)
                return@setOnClickListener
            }
            if (warnIfNoQuoteKey()) return@setOnClickListener
            DealMonitorService.scanNow(this)
            Toast.makeText(this, "지금 한 번 스캔합니다", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * v1.16 — ⚙ 버튼을 누르면 별도 화면이 아니라 그 버튼 바로 아래에
     * 둥근 흰색 드롭다운 팝업(3줄: 🔑 API 입력 · 🔄 펌업 · ☕ 후원하기)을 띄운다.
     */
    private fun showSettingsPopup() {
        settingsPopup?.dismiss()
        val content = LayoutInflater.from(this).inflate(R.layout.popup_settings_menu, null)
        val density = resources.displayMetrics.density
        val popupWidth = (220 * density).toInt()
        val popup = PopupWindow(
            content,
            popupWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        )
        popup.isOutsideTouchable = true
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        popup.elevation = 12f * density
        content.findViewById<View>(R.id.menuApi).setOnClickListener {
            popup.dismiss()
            openSettingsPanel(SettingsActivity.PANEL_API)
        }
        content.findViewById<View>(R.id.menuUpdate).setOnClickListener {
            popup.dismiss()
            openSettingsPanel(SettingsActivity.PANEL_UPDATE)
        }
        content.findViewById<View>(R.id.menuSupport).setOnClickListener {
            popup.dismiss()
            openSettingsPanel(SettingsActivity.PANEL_SUPPORT)
        }
        popup.setOnDismissListener { settingsPopup = null }
        settingsPopup = popup
        // ⚙ 버튼 오른쪽 끝에 맞춰 그 바로 아래(6dp)에 띄운다
        val xOffset = btnSettings.width - popupWidth
        popup.showAsDropDown(btnSettings, xOffset, (6 * density).toInt())
    }

    /** ⚙ 드롭다운에서 고른 설정 화면(API 입력 · 펌업 · 후원하기)을 바로 연다 */
    private fun openSettingsPanel(panel: String) {
        startActivity(SettingsActivity.intent(this, panel))
    }

    /** 최신 릴리스 확인 — 새 버전이 있으면 메인 상단에 배너만 띄운다 (버튼은 ⚙ 설정 안에) */
    private fun checkUpdateBanner() {
        updater.checkAsync(force = false) { result ->
            if (isFinishing || isDestroyed) return@checkAsync
            val banner = UpdatePolicy.bannerText(BuildConfig.VERSION_CODE, result.remote)
            updateBanner.text = banner
            updateBanner.visibility = if (banner.isBlank()) View.GONE else View.VISIBLE
        }
    }

    // ── 지역 선택 ──────────────────────────────────────────────────────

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

    // ── v1.4: 자동 스캔 간격 (일 단위) ───────────────────────────────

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

    /** 간격 저장 → 칩·안내줄 갱신 → 돌고 있는 스캔의 다음 시각을 새 간격으로 */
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
        DealMonitorService.rescheduleInterval(this)
        refreshRunningState()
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

    private fun updatePeriodHint() {
        val window = TradeWindow.of(LocalDate.now(), prefs.period)
        periodHint.text = "${window.label()} 실거래가와 비교"
    }

    /**
     * v1.9 — 검색 키가 없으면 스캔을 돌려도 급매물이 나오지 않는다.
     * 안내 창을 띄우고 true 를 돌려준다(스캔은 시작하지 않는다). 실거래 급락 옵션을 켠 경우에는 그대로 진행한다.
     * v1.16 — 키 입력칸이 ⚙ 설정 안으로 옮겨져 안내 창에서 바로 설정을 열 수 있다.
     */
    private fun warnIfNoQuoteKey(): Boolean {
        if (prefs.hasQuoteKey || prefs.includeTradeDrops) return false
        AlertDialog.Builder(this)
            .setTitle("급매물 검색 키가 필요합니다")
            .setMessage(
                "${DealScanner.QUOTE_KEY_GUIDE}\n\n" +
                    "카카오 REST API 키는 developers.kakao.com 에서 무료로 발급받아 우측 상단 ⚙ → 🔑 API 입력 화면에서 넣으면 됩니다.\n" +
                    "낮은 실거래가(이미 팔린 거래)는 급매물로 보여 주지 않습니다."
            )
            .setPositiveButton("🔑 API 입력 열기") { _, _ -> openSettingsPanel(SettingsActivity.PANEL_API) }
            .setNegativeButton("닫기", null)
            .show()
        return true
    }

    // ── 매물 직접 비교 (v1.16: 메인 화면에서 바로) ────────────────────

    private fun runManualCompare() {
        val name = inputComplex.text.toString().trim()
        val area = inputArea.text.toString().trim().toDoubleOrNull()
        val askingManWon = inputAsking.text.toString().trim().replace(",", "").toLongOrNull()
        if (name.isEmpty()) {
            Toast.makeText(this, "단지명을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.dataKey.isBlank()) {
            Toast.makeText(this, "data.go.kr 서비스키를 먼저 저장하세요 (⚙ → 🔑 API 입력)", Toast.LENGTH_SHORT).show()
            openSettingsPanel(SettingsActivity.PANEL_API)
            return
        }
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        if (regions.isEmpty()) {
            Toast.makeText(this, "지역을 먼저 선택하세요 (검색 조건)", Toast.LENGTH_SHORT).show()
            return
        }
        val askingWon = (askingManWon ?: 0L) * 10_000L
        if (askingWon <= 0L) {
            Toast.makeText(this, "매물 호가를 만원 단위로 입력하세요 (예: 85000)", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "실거래가를 조회합니다…", Toast.LENGTH_SHORT).show()
        val scanner = DealScanner(
            trades = ApiTradeSource(prefs.dataKey),
            blogs = ScanSources.blog(prefs)
        )
        Thread {
            val result = scanner.compareManual(
                regions = regions,
                periodMonths = prefs.periodMonths,
                complexName = name,
                excluUseAr = area ?: 0.0,
                askingWon = askingWon,
                thresholdPct = prefs.thresholdPct
            )
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val candidate = result.candidate
                if (candidate == null) {
                    Toast.makeText(this, result.error ?: "비교하지 못했습니다", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val alert = DealAlert.fromCandidate(candidate)
                val merged = listOf(alert) + prefs.lastAlerts.filter { it.id != alert.id }
                prefs.lastAlerts = merged
                // 메인 화면 결과 목록 갱신
                sendBroadcast(Intent(DealMonitorService.ACTION_STATE).setPackage(packageName))
                Toast.makeText(
                    this,
                    if (alert.isLower) "${alert.pctText()}% 낮습니다 — 결과 목록에 추가했습니다" else "기준가보다 낮지 않습니다",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    // ── 상태·결과 ─────────────────────────────────────────────────────

    private fun refreshRunningState() {
        val st = DealMonitorService.state
        val scanning = st.scanActive

        btnToggle.text = if (scanning) getString(R.string.btn_stop) else getString(R.string.btn_start)
        btnToggle.setBackgroundResource(if (scanning) R.drawable.bg_button_stop else R.drawable.bg_button_primary)

        statusDot.setBackgroundResource(if (st.serviceNeeded) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off)
        statusText.text = st.scanStatusLine(prefs.intervalDays)

        val last = prefs.lastScanAt
        val message = DealMonitorService.lastMessage.ifBlank { prefs.lastStatus }
        val filterNote = prefs.lastFilterNote
        lastScanText.text = if (last > 0L) {
            val time = SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(last))
            "마지막 스캔: $time" +
                (if (message.isNotBlank()) " · $message" else "") +
                (if (filterNote.isNotBlank()) " · $filterNote" else "")
        } else if (message.isNotBlank()) {
            message
        } else {
            "마지막 스캔: 없음"
        }
    }

    private fun renderAlerts(alerts: List<DealAlert>) {
        candidateContainer.removeAllViews()
        emptyResult.visibility = if (alerts.isEmpty()) View.VISIBLE else View.GONE
        for (alert in alerts.take(10)) {
            val card = LayoutInflater.from(this).inflate(R.layout.item_deal_card, candidateContainer, false)
            // v1.5 — 찾은 매물이 어느 시·구·동인지 카드 맨 위에 보여 준다
            val locationView = card.findViewById<TextView>(R.id.cardLocation)
            val locationText = DealCardTexts.location(alert)
            locationView.text = locationText
            locationView.visibility = if (locationText.isBlank()) View.GONE else View.VISIBLE
            card.findViewById<TextView>(R.id.cardAptName).text = alert.aptName
            card.findViewById<TextView>(R.id.cardBadge).text = DealCardTexts.badge(alert)
            card.findViewById<TextView>(R.id.cardArea).text = DealCardTexts.area(alert)
            card.findViewById<TextView>(R.id.cardPrice).text = DealCardTexts.price(alert)
            card.findViewById<TextView>(R.id.cardCompare).text = DealCardTexts.compare(alert)
            card.findViewById<TextView>(R.id.cardReview).text = DealCardTexts.review(alert, prefs.hasQuoteKey)
            card.findViewById<TextView>(R.id.cardTrades).text = DealCardTexts.trades(alert)
            // v1.10 — 이 호가를 적은 원문 글: 작성일 줄 + [출처 글] 버튼 (없으면 줄 숨김)
            val sourceText = DealCardTexts.source(alert)
            val sourceRow = card.findViewById<View>(R.id.cardSourceRow)
            val sourceButton = card.findViewById<Button>(R.id.btnSource)
            card.findViewById<TextView>(R.id.cardSource).text = sourceText
            val hasSource = alert.sourceUrl.isNotBlank()
            sourceRow.visibility = if (sourceText.isBlank() && !hasSource) View.GONE else View.VISIBLE
            sourceButton.visibility = if (hasSource) View.VISIBLE else View.GONE
            sourceButton.setOnClickListener { openUrl(alert.sourceUrl) }
            card.findViewById<Button>(R.id.btnNaverLand).setOnClickListener {
                openUrl(DealLinks.naverLand(alert.aptName, alert.locationLine()))
            }
            card.findViewById<Button>(R.id.btnHogangnono).setOnClickListener {
                openUrl(DealLinks.hogangnono(alert.aptName, alert.locationLine()))
            }
            card.findViewById<Button>(R.id.btnBlog).setOnClickListener {
                openUrl(
                    alert.blogLink.ifBlank {
                        DealLinks.naverBlog(alert.aptName, "평면도", alert.locationLine())
                    }
                )
            }
            candidateContainer.addView(card)
        }
        refreshRunningState()
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(this, "링크를 열 수 없습니다: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // ── 권한·생명주기 ──────────────────────────────────────────────────

    /**
     * v1.16 — 폰 단독 앱: 블루투스(BLUETOOTH_*)·마이크(RECORD_AUDIO) 런타임 권한 요청을 삭제했다.
     * 남은 것은 알림 권한(POST_NOTIFICATIONS, Android 13+) 하나뿐이다.
     */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(DealMonitorService.ACTION_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        refreshRunningState()
    }

    override fun onStop() {
        try { unregisterReceiver(stateReceiver) } catch (_: Exception) {}
        super.onStop()
    }
}
