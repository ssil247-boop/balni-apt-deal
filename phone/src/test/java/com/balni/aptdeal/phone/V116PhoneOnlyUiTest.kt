package com.balni.aptdeal.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.16 — UI 개편(폰 단독 앱 · 심플 메인 · ⚙ 설정 화면) 정적 검증.
 *
 *  · 안경 연결/음성 검색을 폰 앱에서 삭제: 매니페스트 권한 · 레이아웃 · 소스 호출이 모두 빠졌는지
 *  · 메인 화면에는 ① 검색 시작/종료(+지금 한 번 스캔) ② 검색 조건 ③ 결과값 + 우측 상단 ⚙ 아이콘만
 *  · API 키 · 고급/직접 비교 · 테스트 알림 · 업데이트(펌업) · 후원은 설정 화면(activity_settings.xml)으로 이동
 *  · versionCode 17 / versionName 1.16
 */
class V116PhoneOnlyUiTest {

    private fun phoneFile(rel: String): File {
        val candidates = listOf(
            File(rel),
            File("phone/$rel"),
            File("work/balni-apt-deal/phone/$rel"),
            File("/workspace/work/balni-apt-deal/phone/$rel")
        )
        return candidates.firstOrNull { it.exists() } ?: error("파일을 찾지 못했습니다: $rel")
    }

    private fun read(rel: String): String = phoneFile(rel).readText()

    /** 주석을 뺀 코드만 본다 — 삭제 안내 주석의 낱말을 오탐하지 않게 */
    private fun codeOf(text: String): String = text.lines()
        .filterNot { val t = it.trimStart(); t.startsWith("*") || t.startsWith("//") || t.startsWith("/*") }
        .joinToString("\n")

    /** XML 주석을 뺀 본문 */
    private fun xmlOf(text: String): String = text.replace(Regex("<!--[\\s\\S]*?-->"), "")

    private val manifest: String get() = xmlOf(read("src/main/AndroidManifest.xml"))
    private val mainXml: String get() = xmlOf(read("src/main/res/layout/activity_main.xml"))
    private val settingsXml: String get() = xmlOf(read("src/main/res/layout/activity_settings.xml"))
    private val popupXml: String get() = xmlOf(read("src/main/res/layout/popup_settings_menu.xml"))
    private val cardXml: String get() = xmlOf(read("src/main/res/layout/item_deal_card.xml"))
    private val mainKt: String get() = codeOf(read("src/main/java/com/balni/aptdeal/phone/MainActivity.kt"))
    private val settingsKt: String get() = codeOf(read("src/main/java/com/balni/aptdeal/phone/SettingsActivity.kt"))
    private val serviceKt: String get() = codeOf(read("src/main/java/com/balni/aptdeal/phone/DealMonitorService.kt"))
    private val stringsXml: String get() = xmlOf(read("src/main/res/values/strings.xml"))

    // ── 1. 안경 연결·음성 검색 삭제 (폰 단독 앱) ───────────────────────

    @Test
    fun `매니페스트에서 블루투스·마이크·connectedDevice 권한을 삭제했다`() {
        val perms = Regex("""uses-permission[^>]*android:name="([^"]+)"""").findAll(manifest)
            .map { it.groupValues[1] }.toList()
        assertFalse("BLUETOOTH 권한이 남아 있다", perms.any { it.contains("BLUETOOTH") })
        assertFalse("RECORD_AUDIO 권한이 남아 있다", perms.contains("android.permission.RECORD_AUDIO"))
        assertFalse("MODIFY_AUDIO_SETTINGS 권한이 남아 있다", perms.contains("android.permission.MODIFY_AUDIO_SETTINGS"))
        assertFalse("FOREGROUND_SERVICE_CONNECTED_DEVICE 권한이 남아 있다", perms.contains("android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"))
        // v1.15 의 WorkManager 주기 스캔 + dataSync 전경 구조는 유지
        assertTrue(perms.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(perms.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(perms.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(perms.contains("android.permission.INTERNET"))
    }

    @Test
    fun `DealMonitorService 는 dataSync 타입만 쓰고 WorkManager 승격 서비스도 유지한다`() {
        assertTrue(manifest.contains("android:name=\".DealMonitorService\""))
        assertFalse("connectedDevice 타입이 남아 있다", manifest.contains("connectedDevice"))
        val serviceDecl = Regex("""<service[^>]*DealMonitorService[^>]*>""", RegexOption.DOT_MATCHES_ALL)
            .find(manifest)?.value ?: error("DealMonitorService 선언이 없다")
        assertTrue(serviceDecl.contains("""android:foregroundServiceType="dataSync""""))
        assertTrue(manifest.contains("androidx.work.impl.foreground.SystemForegroundService"))
        assertTrue(manifest.contains("android:name=\".SettingsActivity\""))
        assertTrue(manifest.contains("android:name=\".MainActivity\""))
    }

    @Test
    fun `GlassesLink 와 VoiceController 파일과 호출을 삭제했다`() {
        val dir = phoneFile("src/main/java/com/balni/aptdeal/phone")
        assertFalse(File(dir, "GlassesLink.kt").exists())
        assertFalse(File(dir, "VoiceController.kt").exists())
        assertFalse("DealMonitorService 가 GlassesLink 를 참조한다", serviceKt.contains("GlassesLink"))
        assertFalse("DealMonitorService 가 VoiceController 를 참조한다", serviceKt.contains("VoiceController"))
        assertFalse("DealMonitorService 에 음성 명령 처리가 남아 있다", serviceKt.contains("VoiceCommand"))
        assertFalse("DealMonitorService 에 안경 펌업 전송이 남아 있다", serviceKt.contains("streamApkToGlasses"))
        assertFalse("MainActivity 가 블루투스 권한을 요청한다", mainKt.contains("BLUETOOTH"))
        assertFalse("MainActivity 가 마이크 권한을 요청한다", mainKt.contains("RECORD_AUDIO"))
        // v1.15 안전장치는 그대로
        assertTrue(serviceKt.contains("override fun onTimeout(startId: Int, fgsType: Int)"))
        assertTrue(serviceKt.contains("override fun onTimeout(startId: Int)"))
        assertTrue(serviceKt.contains("ForegroundPolicy.onSystemTimeout"))
        assertTrue(serviceKt.contains("ScanScheduler.rescheduleAfterTimeout"))
        assertTrue(serviceKt.contains("START_NOT_STICKY"))
        val worker = read("src/main/java/com/balni/aptdeal/phone/DealScanWorker.kt")
        assertFalse("스캔 작업이 안경으로 결과를 보낸다", worker.contains("deliverAlertsFromWorker"))
        assertTrue(worker.contains("ScanRunner.run"))
        assertTrue(File(phoneFile("src/main/java"), "com/balni/aptdeal/phone/CrashRecorder.kt").exists())
    }

    @Test
    fun `레이아웃에서 안경 연결·음성·안경 펌업 항목이 모두 빠졌다`() {
        val removed = listOf(
            "btnGlassesToggle", "switchVoice", "btnVoiceCommand", "voiceHint",
            "switchAutoPush", "btnPushGlasses", "btnSendToGlasses"
        )
        for (id in removed) {
            assertFalse("activity_main.xml 에 $id 가 남아 있다", mainXml.contains("@+id/$id"))
            assertFalse("activity_settings.xml 에 $id 가 남아 있다", settingsXml.contains("@+id/$id"))
            assertFalse("item_deal_card.xml 에 $id 가 남아 있다", cardXml.contains("@+id/$id"))
        }
        for (s in listOf("안경 연결", "연결 중지", "안경 음성 제어", "음성 명령", "안경 자동 펌업", "안경으로 보내기")) {
            assertFalse("문자열 리소스에 '$s' 가 남아 있다", stringsXml.contains(s))
            assertFalse("메인 레이아웃에 '$s' 가 남아 있다", mainXml.contains(s))
            assertFalse("카드 레이아웃에 '$s' 가 남아 있다", cardXml.contains(s))
        }
        assertFalse("MainActivity 가 안경 버튼을 다룬다", mainKt.contains("btnGlassesToggle"))
        assertFalse("MainActivity 가 안경으로 보내기를 다룬다", mainKt.contains("btnSendToGlasses"))
        assertFalse("SettingsActivity 가 안경 펌업을 다룬다", settingsKt.contains("updateGlasses"))
    }

    // ── 2. 심플해진 메인 화면 ─────────────────────────────────────────

    @Test
    fun `메인 화면은 우측 상단 설정 아이콘과 검색·조건·고급·결과를 가진다`() {
        // 헤더: 앱 이름 + ⚙ 설정 아이콘 버튼
        assertTrue(mainXml.contains("android:id=\"@+id/btnSettings\""))
        assertTrue(mainXml.contains("android:src=\"@drawable/ic_settings\""))
        assertTrue(File(phoneFile("src/main/res/drawable"), "ic_settings.xml").exists())
        assertTrue(mainKt.contains("R.id.btnSettings"))
        assertTrue(mainKt.contains("SettingsActivity"))

        // ① 검색 시작/종료 + 지금 한 번 스캔
        assertTrue(mainXml.contains("android:id=\"@+id/btnToggleScan\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnScanNow\""))
        assertTrue(mainXml.contains("android:id=\"@+id/statusDot\""))
        assertTrue(mainXml.contains("android:id=\"@+id/statusText\""))
        assertTrue(mainXml.contains("android:id=\"@+id/lastScanText\""))
        // ② 검색 조건 5가지
        assertTrue(mainXml.contains("android:id=\"@+id/periodGroup\""))
        assertTrue(mainXml.contains("android:id=\"@+id/sidoSeoul\""))
        assertTrue(mainXml.contains("android:id=\"@+id/areaGroup\""))
        assertTrue(mainXml.contains("android:id=\"@+id/thresholdGroup\""))
        assertTrue(mainXml.contains("android:id=\"@+id/intervalGroup\""))
        // ③ 고급 검색 · 매물 직접 비교 — v1.16 메인으로 복귀
        assertTrue(mainXml.contains("@string/section_advanced"))
        assertTrue(mainXml.contains("android:id=\"@+id/switchTradeDrops\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputComplex\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputArea\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputAsking\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnCompare\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnTestAlert\""))
        // ④ 결과값
        assertTrue(mainXml.contains("android:id=\"@+id/candidateContainer\""))
        assertTrue(mainXml.contains("android:id=\"@+id/emptyResult\""))
    }

    @Test
    fun `메인 화면에는 API 키·업데이트·후원 입력칸이 없다 - ⚙ 드롭다운의 세 창으로 이동`() {
        val moved = listOf(
            "inputDataKey", "inputNaverId", "inputNaverSecret", "inputKakaoKey", "btnSaveKeys", "keyStatus",
            "btnCheckUpdate", "updateStatusText", "btnSupport", "versionText"
        )
        for (id in moved) {
            assertFalse("메인 화면에 $id 가 남아 있다", mainXml.contains("@+id/$id"))
            assertFalse("MainActivity 가 $id 를 다룬다", mainKt.contains("R.id.$id"))
        }
        // 고급 검색 · 직접 비교는 MainActivity 가 직접 다룬다
        assertTrue(mainKt.contains("R.id.switchTradeDrops"))
        assertTrue(mainKt.contains("prefs.includeTradeDrops = checked"))
        assertTrue(mainKt.contains("R.id.btnCompare"))
        assertTrue(mainKt.contains("runManualCompare()"))
        assertTrue(mainKt.contains("R.id.btnTestAlert"))
        assertTrue(mainKt.contains("DealMonitorService.showTestAlert(this)"))
    }

    @Test
    fun `메인 화면은 예전보다 세로로 훨씬 짧다 - 조건 칩 높이와 여백을 줄였다`() {
        val oldChipHeight = 36
        val newChipHeight = Regex("""<style name="Chip">[\s\S]*?android:layout_height">(\d+)dp""")
            .find(read("src/main/res/values/themes.xml"))?.groupValues?.get(1)?.toInt() ?: error("Chip 스타일이 없다")
        assertTrue("칩 높이를 $oldChipHeight → $newChipHeight 로 줄였다", newChipHeight < oldChipHeight)
        // 예전 메인에 있던 긴 안내줄·키 입력·업데이트·후원 카드는 메인에서 뺐다
        assertFalse(mainXml.contains("@string/hint_drop_cap"))
        assertFalse(mainXml.contains("@string/notice_legal"))
        assertFalse(mainXml.contains("@string/section_api"))
        assertFalse(mainXml.contains("@string/section_update"))
        assertFalse(mainXml.contains("@string/section_support"))
    }

    // ── 3. ⚙ 드롭다운 팝업 메뉴 (3줄) ────────────────────────────────

    @Test
    fun `⚙ 버튼을 누르면 둥근 흰색 드롭다운 팝업 3줄이 뜬다`() {
        val popupLayout = read("src/main/res/layout/popup_settings_menu.xml")
        assertTrue(popupLayout.contains("android:id=\"@+id/menuApi\""))
        assertTrue(popupLayout.contains("android:id=\"@+id/menuUpdate\""))
        assertTrue(popupLayout.contains("android:id=\"@+id/menuSupport\""))
        assertTrue(popupLayout.contains("@string/menu_api"))
        assertTrue(popupLayout.contains("@string/menu_update"))
        assertTrue(popupLayout.contains("@string/menu_support"))
        assertEquals("팝업 메뉴는 딱 3줄", 3, Regex("style=\"@style/PopupMenuItem\"").findAll(popupLayout).count())
        // 둥근 흰색 배경 (모서리 16dp)
        val bg = read("src/main/res/drawable/bg_popup_menu.xml")
        assertTrue(bg.contains("android:radius=\"16dp\""))
        assertTrue(bg.contains("@color/surface"))
        assertTrue(popupLayout.contains("@drawable/bg_popup_menu"))
        // MainActivity 가 ⚙ 바로 아래에 PopupWindow 로 띄운다
        assertTrue(mainKt.contains("PopupWindow("))
        assertTrue(mainKt.contains("R.layout.popup_settings_menu"))
        assertTrue(mainKt.contains("showAsDropDown(btnSettings"))
        assertTrue(mainKt.contains("R.id.menuApi"))
        assertTrue(mainKt.contains("R.id.menuUpdate"))
        assertTrue(mainKt.contains("R.id.menuSupport"))
        // 3줄 문구
        assertTrue(stringsXml.contains("""<string name="menu_api">🔑 API 입력</string>"""))
        assertTrue(stringsXml.contains("""<string name="menu_update">🔄 펌업 (업데이트)</string>"""))
        assertTrue(stringsXml.contains("""<string name="menu_support">☕ 후원하기</string>"""))
    }

    // ── 4. 각 메뉴가 여는 설정 창 ────────────────────────────────────

    @Test
    fun `⚙ 드롭다운의 세 항목이 각각 API 입력·펌업·후원하기 화면을 연다`() {
        // 메인 → SettingsActivity 로 패널 이름을 넘긴다
        assertTrue(mainKt.contains("SettingsActivity.PANEL_API"))
        assertTrue(mainKt.contains("SettingsActivity.PANEL_UPDATE"))
        assertTrue(mainKt.contains("SettingsActivity.PANEL_SUPPORT"))
        assertTrue(settingsKt.contains("const val EXTRA_PANEL"))
        assertTrue(settingsKt.contains("const val PANEL_API"))
        assertTrue(settingsKt.contains("const val PANEL_UPDATE"))
        assertTrue(settingsKt.contains("const val PANEL_SUPPORT"))
        assertTrue(settingsKt.contains("getStringExtra(EXTRA_PANEL)"))
        // 한 번에 한 패널만 보인다 (세 패널 모두 기본 GONE)
        for (id in listOf("panelApi", "panelUpdate", "panelSupport")) {
            assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
            val block = Regex("""<LinearLayout[^>]*android:id="@\+id/$id"[\s\S]*?>""").find(settingsXml)?.value
                ?: error("$id 선언을 찾지 못했다")
            assertTrue("$id 가 기본으로 보인다", block.contains("android:visibility=\"gone\""))
        }
        assertTrue(settingsKt.contains("panelApi.visibility"))
        assertTrue(settingsKt.contains("panelUpdate.visibility"))
        assertTrue(settingsKt.contains("panelSupport.visibility"))
        assertTrue(settingsKt.contains("R.string.title_api"))
        assertTrue(settingsKt.contains("R.string.title_update"))
        assertTrue(settingsKt.contains("R.string.title_support"))
    }

    @Test
    fun `API 입력 화면에는 공식 API 키 네 개와 저장·상태만 있다`() {
        val expected = listOf(
            "inputDataKey", "inputNaverId", "inputNaverSecret", "inputKakaoKey",
            "btnSaveKeys", "keyStatus", "quoteKeyHint"
        )
        for (id in expected) {
            assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
        }
        assertTrue(settingsKt.contains("saveKeys("))
        assertTrue(settingsKt.contains("prefs.kakaoKey = inputKakaoKey.text.toString()"))
        // 매물 직접 비교 · 실거래 급락 스위치는 메인으로 나갔으므로 설정 창에는 없다
        assertFalse("설정 창에 직접 비교 입력칸이 남아 있다", settingsXml.contains("@+id/inputComplex"))
        assertFalse("설정 창에 급락 스위치가 남아 있다", settingsXml.contains("@+id/switchTradeDrops"))
        assertFalse("SettingsActivity 가 직접 비교를 다룬다", settingsKt.contains("runManualCompare"))
    }

    @Test
    fun `펌업 화면에는 현재 버전과 최신 버전 확인·앱 펌업·sha256 안내가 있다`() {
        val expected = listOf("updateStatusText", "btnCheckUpdate", "versionText")
        for (id in expected) {
            assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
        }
        assertTrue(settingsXml.contains("sha256.txt"))
        assertTrue(settingsKt.contains("checkForUpdate(showDialog = true)"))
        assertTrue("현재 버전 v1.16 표시", settingsKt.contains("BuildConfig.VERSION_NAME") && settingsKt.contains("BuildConfig.VERSION_CODE"))
    }

    @Test
    fun `후원하기 화면에는 카카오페이 후원 버튼과 법적 고지·출처 안내가 있다`() {
        assertTrue(settingsXml.contains("@+id/btnSupport"))
        assertTrue(settingsXml.contains("@string/notice_legal"))
        assertTrue(settingsXml.contains("@string/notice_sources"))
        assertTrue(settingsKt.contains("prefs.supportUrl"))
    }

    @Test
    fun `업데이트 버튼은 앱 펌업 - 폰 앱 자체 업데이트만 남는다`() {
        assertTrue(stringsXml.contains("""<string name="btn_check_update">최신 버전 확인 · 앱 펌업</string>"""))
        assertTrue(stringsXml.contains("""<string name="label_version">v1.16 (versionCode 17)"""))
        assertTrue(settingsKt.contains("updater.downloadAsync(ReleaseInfo.PHONE_ASSET"))
        assertFalse("안경 APK 자산을 내려받는다", settingsKt.contains("GLASSES_ASSET"))
        assertFalse("업데이트 창에 안경 펌업 버튼이 남아 있다", settingsKt.contains("안경 펌업"))
        assertFalse("업데이트 창이 안경 버전을 표시한다", settingsKt.contains("glassesVersion"))
    }

    // ── 4. 버전 · 상태 문구 ────────────────────────────────────────────

    @Test
    fun `버전은 1_16 versionCode 17 이다`() {
        val gradle = read("build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 17"))
        assertTrue(gradle.contains("""versionName = "1.16""""))
    }

    @Test
    fun `메인 상태줄은 안경 상태 없이 매물 찾기만 보여 준다`() {
        val off = MonitorState().scanStatusLine(1)
        assertEquals("매물 찾기 꺼짐", off)
        assertFalse(off.contains("안경"))
        val on = MonitorState().startScan().scanStatusLine(1)
        assertEquals("매물 찾는 중 · 1일 간격", on)
        assertFalse(on.contains("안경"))
        assertEquals("매물 찾는 중 · 수동 스캔", MonitorState().startScan().scanStatusLine(0))
        // v1.15 까지의 serviceNeeded · foregroundNeeded 규칙은 그대로
        assertTrue(MonitorState().startScan().serviceNeeded)
        assertFalse(MonitorState().startScan().foregroundNeeded)
        assertTrue(MonitorState().beginOneShot().foregroundNeeded)
    }

    @Test
    fun `테스트 알림은 이제 폰 결과 목록에 가상 급매 카드를 넣는다 - 안경 전송 없음`() {
        assertTrue(serviceKt.contains("fun showTestAlert(context: Context)"))
        assertTrue(serviceKt.contains("DealAlert.sample()"))
        assertTrue(serviceKt.contains("ScanRunner.mergeAlerts"))
        assertFalse(serviceKt.contains("broadcastAlert("))
        assertFalse(serviceKt.contains("ACTION_PUSH_ALERT"))
        assertFalse(serviceKt.contains("encodeDeal("))
    }
}
