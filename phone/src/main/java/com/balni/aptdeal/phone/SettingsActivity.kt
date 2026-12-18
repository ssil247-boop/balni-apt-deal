package com.balni.aptdeal.phone

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.balni.aptdeal.shared.update.ReleaseInfo
import com.balni.aptdeal.shared.update.UpdatePolicy
import java.util.Locale

/**
 * v1.16 — 메인 우측 상단 ⚙ 버튼의 드롭다운 팝업(popup_settings_menu.xml)에서 고른
 * 설정 화면 하나만 여는 창.
 *
 *   · PANEL_API     : 🔑 API 입력 — data.go.kr · 네이버 Client ID/Secret · 카카오 REST API 키 + 저장 + 상태
 *   · PANEL_UPDATE  : 🔄 펌업 (앱 업데이트) — 현재 버전 v1.16 · 최신 버전 확인 · 앱 펌업 · sha256 안내
 *   · PANEL_SUPPORT : ☕ 후원하기 — 카카오페이 후원 QR 열기 + 법적 고지·출처 안내
 *
 * 「고급 검색 · 매물 직접 비교」는 v1.16 메인 화면(activity_main.xml)으로 나왔다.
 * 폰 단독 앱: 안경 연결·안경 음성 제어·안경 자동 펌업 항목은 없다.
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PANEL = "panel"
        const val PANEL_API = "api"
        const val PANEL_UPDATE = "update"
        const val PANEL_SUPPORT = "support"

        fun intent(context: Context, panel: String): Intent =
            Intent(context, SettingsActivity::class.java).putExtra(EXTRA_PANEL, panel)
    }

    private lateinit var prefs: Prefs
    private val updater by lazy { UpdateManager(this, prefs) }
    private var panel: String = PANEL_API

    private lateinit var titleText: TextView
    private lateinit var panelApi: View
    private lateinit var panelUpdate: View
    private lateinit var panelSupport: View
    private lateinit var inputDataKey: EditText
    private lateinit var inputNaverId: EditText
    private lateinit var inputNaverSecret: EditText
    private lateinit var inputKakaoKey: EditText
    private lateinit var keyStatus: TextView
    private lateinit var quoteKeyHint: TextView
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
        panelApi = findViewById(R.id.panelApi)
        panelUpdate = findViewById(R.id.panelUpdate)
        panelSupport = findViewById(R.id.panelSupport)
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
    }

    private fun wireListeners() {
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSaveKeys).setOnClickListener { saveKeys() }
        findViewById<Button>(R.id.btnCheckUpdate).setOnClickListener { checkForUpdate(showDialog = true) }
        findViewById<Button>(R.id.btnSupport).setOnClickListener { openUrl(prefs.supportUrl) }
    }

    /** 드롭다운에서 고른 화면 하나만 보여 준다 (나머지 두 패널은 GONE) */
    private fun showPanel(which: String) {
        panel = which
        panelApi.visibility = if (which == PANEL_API) View.VISIBLE else View.GONE
        panelUpdate.visibility = if (which == PANEL_UPDATE) View.VISIBLE else View.GONE
        panelSupport.visibility = if (which == PANEL_SUPPORT) View.VISIBLE else View.GONE
        titleText.setText(
            when (which) {
                PANEL_UPDATE -> R.string.title_update
                PANEL_SUPPORT -> R.string.title_support
                else -> R.string.title_api
            }
        )
        if (which == PANEL_API) updateKeyStatus()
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
