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
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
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
import com.balni.aptdeal.shared.model.AreaCalc
import com.balni.aptdeal.shared.model.RegionCatalog
import com.balni.aptdeal.shared.model.Sido
import com.balni.aptdeal.shared.protocol.AlertCachePolicy
import com.balni.aptdeal.shared.protocol.DealAlert
import com.balni.aptdeal.shared.protocol.DealCodec
import com.balni.aptdeal.shared.ui.DealCardTexts
import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.UpdatePolicy
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        private const val RC_MIC = 101
    }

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
    private lateinit var intervalHint: TextView
    private lateinit var inputDataKey: EditText
    private lateinit var inputNaverId: EditText
    private lateinit var inputNaverSecret: EditText
    private lateinit var inputKakaoKey: EditText
    private lateinit var keyStatus: TextView
    private lateinit var quoteKeyHint: TextView
    private lateinit var switchTradeDrops: Switch
    private lateinit var inputComplex: EditText
    private lateinit var inputArea: EditText
    private lateinit var inputAsking: EditText
    private lateinit var candidateContainer: LinearLayout
    private lateinit var emptyResult: TextView
    private lateinit var btnTestAlert: Button
    private lateinit var btnScanNow: Button

    // v1.2 — 업데이트·음성
    private lateinit var updateBanner: TextView
    private lateinit var updateStatusText: TextView
    private lateinit var switchAutoPush: CheckBox
    private lateinit var switchVoice: Switch
    private lateinit var voiceHint: TextView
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
        requestRuntimePermissions()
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
        checkForUpdate(showDialog = false)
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
        intervalHint = findViewById(R.id.intervalHint)
        inputDataKey = findViewById(R.id.inputDataKey)
        inputNaverId = findViewById(R.id.inputNaverId)
        inputNaverSecret = findViewById(R.id.inputNaverSecret)
        inputKakaoKey = findViewById(R.id.inputKakaoKey)
        keyStatus = findViewById(R.id.keyStatus)
        quoteKeyHint = findViewById(R.id.quoteKeyHint)
        switchTradeDrops = findViewById(R.id.switchTradeDrops)
        inputComplex = findViewById(R.id.inputComplex)
        inputArea = findViewById(R.id.inputArea)
        inputAsking = findViewById(R.id.inputAsking)
        candidateContainer = findViewById(R.id.candidateContainer)
        emptyResult = findViewById(R.id.emptyResult)
        btnTestAlert = findViewById(R.id.btnTestAlert)
        btnScanNow = findViewById(R.id.btnScanNow)
        updateBanner = findViewById(R.id.updateBanner)
        updateStatusText = findViewById(R.id.updateStatusText)
        switchAutoPush = findViewById(R.id.switchAutoPush)
        switchVoice = findViewById(R.id.switchVoice)
        voiceHint = findViewById(R.id.voiceHint)

        areaGroup.check(R.id.areaAll)
        thresholdGroup.check(R.id.thr5)
        periodGroup.check(R.id.period6)
        syncIntervalChips()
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
        when (prefs.intervalDays) {
            0 -> intervalGroup.check(R.id.intOff)
            1 -> intervalGroup.check(R.id.int1d)
            7 -> intervalGroup.check(R.id.int7d)
            else -> intervalGroup.check(R.id.intManual)
        }
        updateIntervalHint()
        inputDataKey.setText(prefs.dataKey)
        inputNaverId.setText(prefs.naverId)
        inputNaverSecret.setText(prefs.naverSecret)
        inputKakaoKey.setText(prefs.kakaoKey)
        switchTradeDrops.isChecked = prefs.includeTradeDrops
        switchVoice.isChecked = prefs.voiceControlEnabled
        switchAutoPush.isChecked = prefs.autoPushGlasses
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
        findViewById<Button>(R.id.btnSaveKeys).setOnClickListener { saveKeys() }
        // v1.9 — 실거래 급락 카드는 기본으로 숨긴다. 켜면 저장된 급락 카드도 다시 보인다
        switchTradeDrops.setOnCheckedChangeListener { _, checked ->
            prefs.includeTradeDrops = checked
            updateKeyStatus()
            renderAlerts(prefs.lastAlerts)
        }
        findViewById<Button>(R.id.btnCompare).setOnClickListener { runManualCompare() }
        findViewById<Button>(R.id.btnSupport).setOnClickListener {
            openUrl(prefs.supportUrl)
        }

        wireGlassesToggle()
        wireToggle()
        wireUpdateControls()
        wireVoiceControls()
        btnTestAlert.setOnClickListener {
            DealMonitorService.sendTestAlert(this)
            Toast.makeText(this, "가상 급매 알림을 안경으로 보냅니다", Toast.LENGTH_SHORT).show()
        }
        btnScanNow.setOnClickListener {
            // v1.13 — 「지금 한 번 스캔」을 누를 때 입력칸의 키를 먼저 조용히 저장한다
            //   (「키 저장」을 따로 누르지 않아도 방금 넣은 키로 스캔한다)
            saveKeys(showToast = false)
            if (prefs.dataKey.isBlank()) {
                Toast.makeText(this, "먼저 data.go.kr 서비스키를 입력하세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (warnIfNoQuoteKey()) return@setOnClickListener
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
                // v1.13 — 매물 찾기 시작 시 입력칸의 키를 먼저 조용히 저장한다
                saveKeys(showToast = false)
                if (prefs.dataKey.isBlank()) {
                    Toast.makeText(this@MainActivity, "공식 API 키를 먼저 저장하세요 (data.go.kr)", Toast.LENGTH_LONG).show()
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
    }

    // ── v1.2: 업데이트 · 안경 펌업 · 음성 ────────────────────────────

    private fun wireUpdateControls() {
        btnCheckUpdateListener()
        updateBanner.setOnClickListener { checkForUpdate(showDialog = true) }
        findViewById<Button>(R.id.btnPushGlasses).setOnClickListener {
            if (!DealMonitorService.isGlassesLinkOn()) {
                Toast.makeText(this, "먼저 `안경 연결`을 켜세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            DealMonitorService.updateGlasses(this)
            Toast.makeText(this, "안경 앱을 보냅니다 — 진행률은 상태줄에 표시됩니다", Toast.LENGTH_LONG).show()
        }
        switchAutoPush.setOnCheckedChangeListener { _, checked ->
            prefs.autoPushGlasses = checked
        }
    }

    private fun btnCheckUpdateListener() {
        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener { checkForUpdate(showDialog = true) }
    }

    private fun wireVoiceControls() {
        switchVoice.setOnCheckedChangeListener { _, checked ->
            prefs.voiceControlEnabled = checked
            DealMonitorService.syncSettings(this)
            Toast.makeText(
                this,
                if (checked) "안경 음성 제어 켬 — 안경 한 번 탭 = 음성 명령" else "안경 음성 제어 끔 — 한 번 탭 = 다음 알림",
                Toast.LENGTH_SHORT
            ).show()
        }
        findViewById<Button>(R.id.btnVoiceCommand).setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), RC_MIC)
                Toast.makeText(this, "마이크 권한을 허용한 뒤 다시 눌러 주세요", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            DealMonitorService.startVoice(this)
            Toast.makeText(this, "말씀하세요 — 다음 · 상세 · 요약 · 스캔 · 종료 · 업데이트", Toast.LENGTH_LONG).show()
        }
    }

    /** 최신 릴리스 확인 — 앱을 열 때 조용히, 버튼을 누르면 결과 창까지 */
    private fun checkForUpdate(showDialog: Boolean) {
        updateStatusText.text = "업데이트 확인 중…"
        updater.checkAsync(force = true) { result ->
            if (isFinishing || isDestroyed) return@checkAsync
            val remote = result.remote
            updateStatusText.text = UpdatePolicy.phoneStatusText(
                BuildConfig.VERSION_CODE,
                BuildConfig.VERSION_NAME,
                remote
            )
            val banner = UpdatePolicy.bannerText(BuildConfig.VERSION_CODE, remote)
            updateBanner.text = banner
            updateBanner.visibility = if (banner.isBlank()) View.GONE else View.VISIBLE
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
        val glassesBehind = prefs.glassesVersionCode < remote.versionCode
        val builder = StringBuilder()
        builder.append("현재 폰 v").append(BuildConfig.VERSION_NAME)
            .append(" (versionCode ").append(BuildConfig.VERSION_CODE).append(")\n")
        builder.append("릴리스 ").append(remote.displayVersion())
            .append(" (versionCode ").append(remote.versionCode).append(")\n")
        builder.append(UpdatePolicy.glassesVersionText(prefs.glassesVersionCode, prefs.glassesVersionName))
        if (glassesBehind) builder.append(" → 새 안경 앱 있음")
        builder.append("\n\n")
        builder.append(if (phoneNewer) "새 폰 앱이 있습니다 — '폰 업데이트'를 누르면 내려받아 설치합니다." else "폰 앱은 최신입니다.")
        remote.phoneApk?.let { builder.append("\n폰 APK ").append(mbText(it.size)) }
        remote.glassesApk?.let { builder.append(" · 안경 APK ").append(mbText(it.size)) }
        remote.publishedAt.take(10).takeIf { it.isNotBlank() }?.let { builder.append("\n게시 ").append(it) }

        AlertDialog.Builder(this)
            .setTitle("업데이트 확인")
            .setMessage(builder.toString())
            .setPositiveButton(if (phoneNewer) "폰 업데이트" else "폰 최신") { _, _ ->
                if (phoneNewer) runPhoneUpdate()
            }
            .setNeutralButton("안경 펌업") { _, _ ->
                if (!DealMonitorService.isGlassesLinkOn()) {
                    Toast.makeText(this, "먼저 `안경 연결`을 켜세요", Toast.LENGTH_SHORT).show()
                } else {
                    DealMonitorService.updateGlasses(this)
                }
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

    // ── API 키 ─────────────────────────────────────────────────────────

    /**
     * @param showToast false 면 안내 없이 저장만 한다 — 「지금 한 번 스캔」·「매물 찾기 시작」 직전 자동 저장 (v1.13)
     */
    private fun saveKeys(showToast: Boolean = true) {
        prefs.dataKey = inputDataKey.text.toString()
        prefs.naverId = inputNaverId.text.toString()
        prefs.naverSecret = inputNaverSecret.text.toString()
        prefs.kakaoKey = inputKakaoKey.text.toString()
        updateKeyStatus()
        if (showToast) Toast.makeText(this, "키를 이 휴대폰에 저장했습니다", Toast.LENGTH_SHORT).show()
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

    /**
     * v1.9 — 검색 키가 없으면 스캔을 돌려도 급매물이 나오지 않는다.
     * 안내 창을 띄우고 true 를 돌려준다(스캔은 시작하지 않는다). 실거래 급락 옵션을 켠 경우에는 그대로 진행한다.
     */
    private fun warnIfNoQuoteKey(): Boolean {
        if (prefs.hasQuoteKey || prefs.includeTradeDrops) return false
        AlertDialog.Builder(this)
            .setTitle("급매물 검색 키가 필요합니다")
            .setMessage(
                "${DealScanner.QUOTE_KEY_GUIDE}\n\n" +
                    "카카오 REST API 키는 developers.kakao.com 에서 무료로 발급받아 아래 「API 키」 칸에 넣으면 됩니다.\n" +
                    "낮은 실거래가(이미 팔린 거래)는 급매물로 보여 주지 않습니다."
            )
            .setPositiveButton("확인", null)
            .show()
        return true
    }

    /** 저장된 키로 검색 소스를 고른다 — 네이버 → 카카오 → (없으면) 실거래 급락 모드 */
    private fun buildBlogSource(): BlogSource = ScanSources.blog(prefs)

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
            blogs = buildBlogSource()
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
        statusText.text = st.statusLine(prefs.intervalDays)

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

        // v1.2 — 음성 상태·펌업 진행률을 음성 안내줄에 그대로 보여 준다
        voiceHint.text = when {
            DealMonitorService.lastMessage.startsWith("음성") -> DealMonitorService.lastMessage
            DealMonitorService.lastMessage.startsWith("안경 전송 중") -> DealMonitorService.lastMessage
            else -> getString(R.string.hint_voice)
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
