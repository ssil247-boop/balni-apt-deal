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
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.ui.ConditionSummary
import com.balni.aptdeal.shared.ui.DealCardTexts
import com.balni.aptdeal.shared.update.UpdatePolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v1.17 — 검색 조건도 ⚙ 설정 안으로.
 *
 *   ① 매물 찾기 시작/종료 (+ 지금 한 번 스캔) + 현재 검색 조건 1줄 요약(`conditionSummary`)
 *   ② 고급 검색 · 매물 직접 비교 (실거래 급락도 함께 보기 스위치 · 단지명/면적/호가 비교 · 테스트 알림)
 *   ③ 결과값 (급매 후보 카드 목록 + 빈 상태 안내)
 *
 * 검색 조건 카드(기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)는 v1.16 까지 메인에 있었지만
 * v1.17 부터 ⚙ 드롭다운 팝업([popup_settings_menu.xml])의 **🔎 검색 조건** → [SettingsActivity] PANEL_CONDITIONS
 * 화면에 있다. 메인은 [ConditionSummary] 한 줄만 보여 주고, 검색 조건 화면에서 바꾸고 돌아오면
 * [onResume] 에서 요약을 다시 그리고 스캔 간격이 바뀌었으면 [DealMonitorService.rescheduleInterval] 로
 * 다음 스캔 예약을 새 간격에 맞춘다.
 *
 * 우측 상단 ⚙ 버튼을 누르면 그 아래에 둥근 흰색 드롭다운 팝업 4줄이 뜬다.
 *   · 🔎 검색 조건       → [SettingsActivity] PANEL_CONDITIONS
 *   · 🔑 API 입력        → [SettingsActivity] PANEL_API
 *   · 🔄 펌업 (업데이트) → [SettingsActivity] PANEL_UPDATE
 *   · ☕ 후원하기        → [SettingsActivity] PANEL_SUPPORT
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
    private lateinit var conditionSummary: TextView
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
        // v1.17 — ⚙ → 🔎 검색 조건(또는 다른 설정)에서 바꾸고 돌아오면 조건 1줄 요약을 다시 그린다
        loadSettings()
        // v1.17 — 자동 스캔 간격이 마지막 예약 반영값과 다르면(검색 조건 화면에서 바꿈) 다음 시각을 새 간격으로 다시 잡는다
        if (prefs.lastScheduledIntervalDays != prefs.intervalDays) {
            DealMonitorService.rescheduleInterval(this)
            prefs.lastScheduledIntervalDays = prefs.intervalDays
        }
        renderAlerts(prefs.lastAlerts)
        refreshRunningState()
    }

    private fun bindViews() {
        btnSettings = findViewById(R.id.btnSettings)
        btnToggle = findViewById(R.id.btnToggleScan)
        statusDot = findViewById(R.id.statusDot)
        statusText = findViewById(R.id.statusText)
        lastScanText = findViewById(R.id.lastScanText)
        conditionSummary = findViewById(R.id.conditionSummary)
        candidateContainer = findViewById(R.id.candidateContainer)
        emptyResult = findViewById(R.id.emptyResult)
        btnScanNow = findViewById(R.id.btnScanNow)
        updateBanner = findViewById(R.id.updateBanner)
        switchTradeDrops = findViewById(R.id.switchTradeDrops)
        inputComplex = findViewById(R.id.inputComplex)
        inputArea = findViewById(R.id.inputArea)
        inputAsking = findViewById(R.id.inputAsking)
    }

    // ── 검색 조건 1줄 요약 · 설정 불러오기 ──────────────────────────────

    /**
     * v1.17 — 메인은 검색 조건 입력칸(기간·지역·평형·%·간격)을 가지지 않는다.
     * 저장된 값을 다시 읽어 스위치와 1줄 요약만 갱신한다. 조건 변경은 ⚙ → 🔎 검색 조건에서.
     */
    private fun loadSettings() {
        suppressWrites = true
        switchTradeDrops.isChecked = prefs.includeTradeDrops
        updateConditionSummary()
        suppressWrites = false
    }

    /** v1.17 — 현재 설정된 검색 조건 1줄: `조건: 1년 · 인천/서울 25곳 · 30평대 · 5% · 1일 간격` */
    private fun updateConditionSummary() {
        conditionSummary.text = ConditionSummary.line(
            period = prefs.period,
            regions = RegionCatalog.resolve(prefs.regionCodes),
            band = prefs.areaBand,
            thresholdPct = prefs.thresholdPct,
            intervalDays = prefs.intervalDays
        )
    }

    private fun wireListeners() {
        btnSettings.setOnClickListener { showSettingsPopup() }
        updateBanner.setOnClickListener { openSettingsPanel(SettingsActivity.PANEL_UPDATE) }

        // ② 고급 검색 · 매물 직접 비교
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
     * v1.17 — ⚙ 버튼을 누르면 별도 화면이 아니라 그 버튼 바로 아래에 둥근 흰색 드롭다운 팝업을 띄운다.
     * 4줄: 🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기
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
        content.findViewById<View>(R.id.menuConditions).setOnClickListener {
            popup.dismiss()
            openSettingsPanel(SettingsActivity.PANEL_CONDITIONS)
        }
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

    /** ⚙ 드롭다운에서 고른 설정 화면(검색 조건 · API 입력 · 펌업 · 후원하기)을 바로 연다 */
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
            // v1.17 — 지역 선택이 ⚙ → 🔎 검색 조건 화면으로 옮겨졌다
            Toast.makeText(this, "지역이 없습니다 — ⚙ → 🔎 검색 조건에서 지역을 선택하세요", Toast.LENGTH_LONG).show()
            openSettingsPanel(SettingsActivity.PANEL_CONDITIONS)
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
