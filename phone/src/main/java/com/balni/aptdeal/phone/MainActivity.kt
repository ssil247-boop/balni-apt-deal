package com.balni.aptdeal.phone

import android.Manifest
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.balni.aptdeal.shared.calc.TradeWindow
import com.balni.aptdeal.shared.calc.WonFormat
import com.balni.aptdeal.shared.link.DealLinks
import com.balni.aptdeal.shared.model.AreaBand
import com.balni.aptdeal.shared.model.AreaCalc
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private var suppressWrites = false

    private lateinit var btnGlassesToggle: Button
    private lateinit var btnToggle: Button
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var lastScanText: TextView
    private lateinit var periodGroup: android.widget.RadioGroup
    private lateinit var periodHint: TextView
    private lateinit var sidoSeoul: CheckBox
    private lateinit var sidoIncheon: CheckBox
    private lateinit var sidoGyeonggi: CheckBox
    private lateinit var regionSummary: TextView
    private lateinit var areaGroup: android.widget.RadioGroup
    private lateinit var thresholdGroup: android.widget.RadioGroup
    private lateinit var intervalGroup: android.widget.RadioGroup
    private lateinit var inputDataKey: EditText
    private lateinit var inputNaverId: EditText
    private lateinit var inputNaverSecret: EditText
    private lateinit var keyStatus: TextView
    private lateinit var inputComplex: EditText
    private lateinit var inputArea: EditText
    private lateinit var inputAsking: EditText
    private lateinit var candidateContainer: LinearLayout
    private lateinit var emptyResult: TextView
    private lateinit var btnTestAlert: Button
    private lateinit var btnScanNow: Button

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
        loadSettings()
        wireListeners()
        requestRuntimePermissions()
        refreshRunningState()
        renderAlerts(prefs.lastAlerts)
    }

    private fun bindViews() {
        btnGlassesToggle = findViewById(R.id.btnGlassesToggle)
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
        inputDataKey = findViewById(R.id.inputDataKey)
        inputNaverId = findViewById(R.id.inputNaverId)
        inputNaverSecret = findViewById(R.id.inputNaverSecret)
        keyStatus = findViewById(R.id.keyStatus)
        inputComplex = findViewById(R.id.inputComplex)
        inputArea = findViewById(R.id.inputArea)
        inputAsking = findViewById(R.id.inputAsking)
        candidateContainer = findViewById(R.id.candidateContainer)
        emptyResult = findViewById(R.id.emptyResult)
        btnTestAlert = findViewById(R.id.btnTestAlert)
        btnScanNow = findViewById(R.id.btnScanNow)

        areaGroup.check(R.id.areaAll)
        thresholdGroup.check(R.id.thr5)
        intervalGroup.check(R.id.int15)
        periodGroup.check(R.id.period6)
    }

    // ── 설정 불러오기 ───────────────────────────────────────────────────

    private fun loadSettings() {
        suppressWrites = true
        when (prefs.periodMonths) {
            9 -> periodGroup.check(R.id.period9)
            12 -> periodGroup.check(R.id.period12)
            else -> periodGroup.check(R.id.period6)
        }
        when (prefs.areaBand) {
            AreaBand.UNDER_20 -> areaGroup.check(R.id.area20)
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
        when (prefs.intervalMinutes) {
            0 -> intervalGroup.check(R.id.intManual)
            30 -> intervalGroup.check(R.id.int30)
            60 -> intervalGroup.check(R.id.int60)
            else -> intervalGroup.check(R.id.int15)
        }
        inputDataKey.setText(prefs.dataKey)
        inputNaverId.setText(prefs.naverId)
        inputNaverSecret.setText(prefs.naverSecret)
        syncSidoChecks()
        updatePeriodHint()
        updateRegionSummary()
        updateKeyStatus()
        suppressWrites = false
    }

    private fun wireListeners() {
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
            prefs.intervalMinutes = when (id) {
                R.id.intManual -> 0
                R.id.int30 -> 30
                R.id.int60 -> 60
                else -> 15
            }
        }

        sidoSeoul.setOnClickListener { onSidoToggled(Sido.SEOUL, sidoSeoul.isChecked) }
        sidoIncheon.setOnClickListener { onSidoToggled(Sido.INCHEON, sidoIncheon.isChecked) }
        sidoGyeonggi.setOnClickListener { onSidoToggled(Sido.GYEONGGI, sidoGyeonggi.isChecked) }

        findViewById<Button>(R.id.btnPickRegions).setOnClickListener { showRegionDialog() }
        findViewById<Button>(R.id.btnSaveKeys).setOnClickListener { saveKeys() }
        findViewById<Button>(R.id.btnCompare).setOnClickListener { runManualCompare() }
        findViewById<Button>(R.id.btnSupport).setOnClickListener {
            openUrl(prefs.supportUrl)
        }

        wireGlassesToggle()
        wireToggle()
        btnTestAlert.setOnClickListener {
            DealMonitorService.sendTestAlert(this)
            Toast.makeText(this, "가상 급매 알림을 안경으로 보냅니다", Toast.LENGTH_SHORT).show()
        }
        btnScanNow.setOnClickListener {
            if (prefs.dataKey.isBlank()) {
                Toast.makeText(this, "먼저 data.go.kr 서비스키를 입력하세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            DealMonitorService.scanNow(this)
            Toast.makeText(this, "지금 한 번 스캔합니다", Toast.LENGTH_SHORT).show()
        }
    }

    /** 안경 연결 / 연결 중지 — 매물 찾기와 독립 */
    private fun wireGlassesToggle() {
        btnGlassesToggle.setOnClickListener {
            if (DealMonitorService.isGlassesLinkOn()) {
                DealMonitorService.stopGlasses(this@MainActivity)
                Toast.makeText(this@MainActivity, "안경 연결을 중지합니다", Toast.LENGTH_SHORT).show()
            } else {
                DealMonitorService.connectGlasses(this@MainActivity)
                Toast.makeText(this@MainActivity, "안경 연결을 시작합니다 — 안경 앱을 켜세요", Toast.LENGTH_SHORT).show()
            }
            btnGlassesToggle.postDelayed({ refreshRunningState() }, 400)
        }
    }

    /** 매물 찾기 시작/종료 — 안경 연결과 독립 */
    private fun wireToggle() {
        btnToggle.setOnClickListener {
            if (DealMonitorService.isScanRunning()) {
                DealMonitorService.stopScan(this@MainActivity)
                Toast.makeText(this@MainActivity, "매물 찾기를 종료합니다", Toast.LENGTH_SHORT).show()
            } else {
                if (prefs.dataKey.isBlank()) {
                    Toast.makeText(this@MainActivity, "공식 API 키를 먼저 저장하세요 (data.go.kr)", Toast.LENGTH_LONG).show()
                }
                DealMonitorService.startScan(this@MainActivity)
                Toast.makeText(this@MainActivity, "매물 찾기를 시작합니다", Toast.LENGTH_SHORT).show()
            }
            btnToggle.postDelayed({ refreshRunningState() }, 400)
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
        val labels = all.map { it.fullName }.toTypedArray()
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

    private fun updatePeriodHint() {
        val window = TradeWindow.of(LocalDate.now(), prefs.period)
        periodHint.text = "${window.label()} 실거래가와 비교"
    }

    // ── API 키 ─────────────────────────────────────────────────────────

    private fun saveKeys() {
        prefs.dataKey = inputDataKey.text.toString()
        prefs.naverId = inputNaverId.text.toString()
        prefs.naverSecret = inputNaverSecret.text.toString()
        updateKeyStatus()
        Toast.makeText(this, "키를 이 휴대폰에 저장했습니다", Toast.LENGTH_SHORT).show()
    }

    private fun updateKeyStatus() {
        val data = if (prefs.dataKey.isBlank()) "data.go.kr 키 없음" else "data.go.kr 키 저장됨"
        val naver = if (prefs.naverId.isBlank() || prefs.naverSecret.isBlank()) "네이버 키 없음(후기·호가 분석 제한)"
        else "네이버 키 저장됨"
        keyStatus.text = "$data · $naver"
    }

    // ── 매물 직접 비교 ─────────────────────────────────────────────────

    private fun runManualCompare() {
        val name = inputComplex.text.toString().trim()
        val area = inputArea.text.toString().trim().toDoubleOrNull()
        val askingManWon = inputAsking.text.toString().trim().replace(",", "").toLongOrNull()
        if (name.isEmpty()) {
            Toast.makeText(this, "단지명을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }
        if (prefs.dataKey.isBlank()) {
            Toast.makeText(this, "data.go.kr 서비스키를 먼저 저장하세요", Toast.LENGTH_SHORT).show()
            return
        }
        val regions = RegionCatalog.resolve(prefs.regionCodes)
        if (regions.isEmpty()) {
            Toast.makeText(this, "지역을 먼저 선택하세요", Toast.LENGTH_SHORT).show()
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
            blogs = if (prefs.naverId.isNotBlank() && prefs.naverSecret.isNotBlank())
                ApiBlogSource(prefs.naverId, prefs.naverSecret)
            else object : BlogSource {
                override fun blog(query: String, display: Int) = emptyList<com.balni.aptdeal.shared.parse.BlogSnippet>()
                override fun image(query: String) = ""
            }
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
                val candidate = result.candidate
                if (candidate == null) {
                    Toast.makeText(this, result.error ?: "비교하지 못했습니다", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val alert = DealAlert.fromCandidate(candidate)
                val merged = listOf(alert) + prefs.lastAlerts.filter { it.id != alert.id }
                prefs.lastAlerts = merged
                renderAlerts(prefs.lastAlerts)
                DealMonitorService.pushAlert(this, DealCodec.encodeDeal(alert))
                Toast.makeText(
                    this,
                    if (alert.isLower) "${alert.pctText()}% 낮습니다 — 안경으로도 보냈습니다" else "기준가보다 낮지 않습니다",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    // ── 상태·결과 ─────────────────────────────────────────────────────

    private fun refreshRunningState() {
        val st = DealMonitorService.state
        val scanning = st.scanActive
        val glassesOn = st.glassesLinkOn

        btnToggle.text = if (scanning) getString(R.string.btn_stop) else getString(R.string.btn_start)
        btnToggle.setBackgroundResource(if (scanning) R.drawable.bg_button_stop else R.drawable.bg_button_primary)

        btnGlassesToggle.text = if (glassesOn) getString(R.string.btn_glasses_stop) else getString(R.string.btn_glasses_connect)
        btnGlassesToggle.setBackgroundResource(if (glassesOn) R.drawable.bg_button_stop else R.drawable.bg_button_primary)

        statusDot.setBackgroundResource(if (st.serviceNeeded) R.drawable.bg_status_dot_on else R.drawable.bg_status_dot_off)
        statusText.text = st.statusLine(prefs.intervalMinutes)

        val last = prefs.lastScanAt
        val message = DealMonitorService.lastMessage.ifBlank { prefs.lastStatus }
        lastScanText.text = if (last > 0L) {
            val time = SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(last))
            "마지막 스캔: $time" + if (message.isNotBlank()) " · $message" else ""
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
            card.findViewById<TextView>(R.id.cardAptName).text = alert.aptName
            card.findViewById<TextView>(R.id.cardBadge).text =
                if (alert.isLower) "${alert.pctText()}% 낮음" else "${alert.pctText()}% 높음"
            card.findViewById<TextView>(R.id.cardArea).text = alert.areaLine() + " · " + alert.typeLabel
            card.findViewById<TextView>(R.id.cardPrice).text = "매물 ${WonFormat.format(alert.askingWon)}"
            card.findViewById<TextView>(R.id.cardCompare).text = alert.comparisonLine()
            val review = alert.review.ifBlank { "실거주 후기 없음 (네이버 키를 넣으면 자동 요약)" }
            card.findViewById<TextView>(R.id.cardReview).text = review
            val trades = alert.recentTrades.take(3).joinToString(" · ") { "${it.first} ${WonFormat.format(it.second)}" }
            card.findViewById<TextView>(R.id.cardTrades).text =
                if (trades.isBlank()) "최근 실거래 없음" else "최근 실거래: $trades"
            card.findViewById<Button>(R.id.btnNaverLand).setOnClickListener { openUrl(DealLinks.naverLand(alert.aptName)) }
            card.findViewById<Button>(R.id.btnHogangnono).setOnClickListener { openUrl(DealLinks.hogangnono(alert.aptName)) }
            card.findViewById<Button>(R.id.btnBlog).setOnClickListener {
                openUrl(alert.blogLink.ifBlank { DealLinks.naverBlog(alert.aptName, "평면도") })
            }
            card.findViewById<Button>(R.id.btnSendToGlasses).setOnClickListener {
                DealMonitorService.pushAlert(this, DealCodec.encodeDeal(alert))
                Toast.makeText(this, "안경으로 보냈습니다", Toast.LENGTH_SHORT).show()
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

    private fun requestRuntimePermissions() {
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 100)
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
