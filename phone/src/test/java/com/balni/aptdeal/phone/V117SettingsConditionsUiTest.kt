package com.balni.aptdeal.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v1.17 — 「검색 조건도 ⚙ 설정 안으로」 UI 정적 검증.
 *
 *  · 메인 화면에서 검색 조건 카드(기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)를 빼고
 *    상단 상태 카드 아래에 **현재 조건 1줄 요약**(conditionSummary)만 남겼는지
 *  · 메인 화면은 ① 매물 찾기(+지금 한 번 스캔) + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보만
 *  · ⚙ 드롭다운 팝업이 4줄(🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)인지
 *  · 🔎 검색 조건(SettingsActivity PANEL_CONDITIONS)에 다섯 가지 조건 입력칸이 모두 들어갔는지
 *  · 메인 onResume 이 조건 1줄 요약과 스캔 주기 재동기화(rescheduleInterval)를 반영하는지
 *  · v1.15/v1.16 안전장치(폰 단독 · WorkManager · onTimeout · ForegroundPolicy · CrashRecorder) 유지
 *  · versionCode 18 / versionName 1.17 (폰·안경)
 */
class V117SettingsConditionsUiTest {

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

    /** 주석을 뺀 코드만 본다 — 삭제·이동 안내 주석의 낱말을 오탐하지 않게 */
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
    private val prefsKt: String get() = codeOf(read("src/main/java/com/balni/aptdeal/phone/Prefs.kt"))
    private val stringsXml: String get() = xmlOf(read("src/main/res/values/strings.xml"))

    /** MainActivity 의 onResume 본문만 잘라 온다 */
    private val mainOnResume: String
        get() {
            val start = mainKt.indexOf("override fun onResume()")
            assertTrue("MainActivity 에 onResume 이 없다", start >= 0)
            val next = mainKt.indexOf("private fun bindViews", start)
            return mainKt.substring(start, if (next > start) next else mainKt.length)
        }

    // ── 1. v1.16 폰 단독 앱 · v1.15 안전장치 유지 ─────────────────────

    @Test
    fun `매니페스트에서 블루투스·마이크·connectedDevice 권한을 삭제한 상태 그대로다`() {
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
    fun `GlassesLink 와 VoiceController 파일은 없고 v1_15 onTimeout 안전장치는 그대로다`() {
        val dir = phoneFile("src/main/java/com/balni/aptdeal/phone")
        assertFalse(File(dir, "GlassesLink.kt").exists())
        assertFalse(File(dir, "VoiceController.kt").exists())
        assertFalse("DealMonitorService 가 GlassesLink 를 참조한다", serviceKt.contains("GlassesLink"))
        assertFalse("DealMonitorService 가 VoiceController 를 참조한다", serviceKt.contains("VoiceController"))
        assertFalse("DealMonitorService 에 음성 명령 처리가 남아 있다", serviceKt.contains("VoiceCommand"))
        assertTrue(serviceKt.contains("override fun onTimeout(startId: Int, fgsType: Int)"))
        assertTrue(serviceKt.contains("override fun onTimeout(startId: Int)"))
        assertTrue(serviceKt.contains("ForegroundPolicy.onSystemTimeout"))
        assertTrue(serviceKt.contains("ScanScheduler.rescheduleAfterTimeout"))
        assertTrue(serviceKt.contains("START_NOT_STICKY"))
        assertTrue(serviceKt.contains("fun rescheduleInterval(context: Context)"))
        val worker = read("src/main/java/com/balni/aptdeal/phone/DealScanWorker.kt")
        assertFalse("스캔 작업이 안경으로 결과를 보낸다", worker.contains("deliverAlertsFromWorker"))
        assertTrue(worker.contains("ScanRunner.run"))
        assertTrue(File(phoneFile("src/main/java"), "com/balni/aptdeal/phone/CrashRecorder.kt").exists())
    }

    @Test
    fun `레이아웃과 문자열에 안경 연결·음성·안경 펌업이 없다`() {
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
    }

    // ── 2. v1.17 메인 화면 — 검색 조건 카드가 빠지고 1줄 요약만 ────────

    @Test
    fun `메인 화면은 상태 카드 아래 조건 1줄 요약을 가진다`() {
        assertTrue(mainXml.contains("android:id=\"@+id/conditionSummary\""))
        // ① 매물 찾기 카드
        assertTrue(mainXml.contains("android:id=\"@+id/btnToggleScan\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnScanNow\""))
        assertTrue(mainXml.contains("android:id=\"@+id/statusDot\""))
        assertTrue(mainXml.contains("android:id=\"@+id/statusText\""))
        assertTrue(mainXml.contains("android:id=\"@+id/lastScanText\""))
        // ② 고급 검색 · 매물 직접 비교
        assertTrue(mainXml.contains("@string/section_advanced"))
        assertTrue(mainXml.contains("android:id=\"@+id/switchTradeDrops\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputComplex\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputArea\""))
        assertTrue(mainXml.contains("android:id=\"@+id/inputAsking\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnCompare\""))
        assertTrue(mainXml.contains("android:id=\"@+id/btnTestAlert\""))
        // ③ 결과값
        assertTrue(mainXml.contains("android:id=\"@+id/candidateContainer\""))
        assertTrue(mainXml.contains("android:id=\"@+id/emptyResult\""))
        // 헤더 ⚙
        assertTrue(mainXml.contains("android:id=\"@+id/btnSettings\""))
        assertTrue(mainXml.contains("android:src=\"@drawable/ic_settings\""))
        // conditionSummary 는 lastScanText 다음, 고급 검색 카드보다 위에 있다 (상단 상태 카드 안)
        val lastScanAt = mainXml.indexOf("@+id/lastScanText")
        val summaryAt = mainXml.indexOf("@+id/conditionSummary")
        val advancedAt = mainXml.indexOf("@string/section_advanced")
        assertTrue("conditionSummary 가 lastScanText 아래에 있다", summaryAt > lastScanAt)
        assertTrue("conditionSummary 가 고급 검색 카드보다 위(상단 상태 카드)에 있다", summaryAt < advancedAt)
        // 1줄 요약은 android:singleLine / maxLines 로 한 줄
        val summaryBlock = mainXml.substring(summaryAt, mainXml.indexOf("/>", summaryAt) + 2)
        assertTrue("요약 줄은 한 줄(maxLines=1)", summaryBlock.contains("android:maxLines=\"1\""))
    }

    @Test
    fun `메인 화면에서 검색 조건 입력칸 다섯 가지가 모두 빠졌다`() {
        val moved = listOf(
            "periodGroup", "period6", "period9", "period12", "periodHint",
            "sidoSeoul", "sidoIncheon", "sidoGyeonggi", "regionSummary", "btnPickRegions",
            "areaGroup", "areaAll", "area20", "area30", "area40",
            "thresholdGroup", "thr3", "thr5", "thr7", "thr10",
            "intervalGroup", "int1d", "int7d", "intManual", "intOff", "intervalHint"
        )
        for (id in moved) {
            assertFalse("activity_main.xml 에 $id 가 남아 있다", mainXml.contains("@+id/$id"))
            assertFalse("MainActivity 가 $id 를 다룬다", mainKt.contains("R.id.$id"))
        }
        // 조건 카드 제목·안내 문구도 메인에는 없다
        assertFalse(mainXml.contains("@string/section_condition"))
        assertFalse(mainXml.contains("@string/label_period"))
        assertFalse(mainXml.contains("@string/label_region"))
        assertFalse(mainXml.contains("@string/label_area"))
        assertFalse(mainXml.contains("@string/label_threshold"))
        assertFalse(mainXml.contains("@string/label_interval"))
        assertFalse(mainXml.contains("@string/hint_drop_cap"))
        // 조건 값을 직접 쓰는 코드가 MainActivity 에 남아 있지 않다
        assertFalse("MainActivity 가 기간을 저장한다", mainKt.contains("prefs.periodMonths ="))
        assertFalse("MainActivity 가 평형을 저장한다", mainKt.contains("prefs.areaBand ="))
        assertFalse("MainActivity 가 기준 %를 저장한다", mainKt.contains("prefs.thresholdPct ="))
        assertFalse("MainActivity 가 스캔 간격을 저장한다", mainKt.contains("prefs.intervalDays ="))
        assertFalse("MainActivity 가 지역 선택 창을 띄운다", mainKt.contains("showRegionDialog"))
        assertFalse("MainActivity 가 간격 직접 입력 창을 띄운다", mainKt.contains("showManualIntervalDialog"))
        assertFalse("MainActivity 가 시도 체크를 다룬다", mainKt.contains("sidoSeoul"))
    }

    @Test
    fun `메인 화면은 세 카드(매물 찾기+요약 · 고급 검색 · 급매 후보)만 남았다`() {
        // 메인 카드 = 루트 LinearLayout 바로 아래 LinearLayout(배경 bg_card) 개수
        val cards = Regex("""android:layout_marginTop="12dp"\s+android:background="@drawable/bg_card"""")
            .findAll(mainXml).count()
        assertEquals("메인 카드는 3개(매물 찾기 · 고급 검색 · 급매 후보)", 3, cards)
        // 결과 빈 상태 안내도 새 흐름에 맞다
        assertTrue(mainXml.contains("@string/section_result"))
    }

    @Test
    fun `메인 Activity 는 ConditionSummary 한 줄로 요약을 그린다`() {
        assertTrue(mainKt.contains("import com.balni.aptdeal.shared.ui.ConditionSummary"))
        assertTrue(mainKt.contains("conditionSummary = findViewById(R.id.conditionSummary)"))
        assertTrue(mainKt.contains("ConditionSummary.line("))
        assertTrue(mainKt.contains("conditionSummary.text = ConditionSummary.line("))
        assertTrue(mainKt.contains("period = prefs.period"))
        assertTrue(mainKt.contains("regions = RegionCatalog.resolve(prefs.regionCodes)"))
        assertTrue(mainKt.contains("band = prefs.areaBand"))
        assertTrue(mainKt.contains("thresholdPct = prefs.thresholdPct"))
        assertTrue(mainKt.contains("intervalDays = prefs.intervalDays"))
        // loadSettings() 가 요약을 다시 그린다
        val loadStart = mainKt.indexOf("private fun loadSettings()")
        val loadBlock = mainKt.substring(loadStart, loadStart + 400)
        assertTrue(loadBlock.contains("updateConditionSummary()"))
    }

    @Test
    fun `메인 onResume 은 요약을 다시 그리고 간격이 바뀌면 rescheduleInterval 로 재동기화한다`() {
        val resume = mainOnResume
        assertTrue("onResume 이 loadSettings() 를 부른다", resume.contains("loadSettings()"))
        assertTrue("onResume 이 rescheduleInterval(this) 를 부른다", resume.contains("DealMonitorService.rescheduleInterval(this)"))
        assertTrue(
            "간격이 마지막 예약 반영값과 다를 때만 재예약한다",
            resume.contains("prefs.lastScheduledIntervalDays != prefs.intervalDays")
        )
        assertTrue("재예약 뒤 반영값을 저장한다", resume.contains("prefs.lastScheduledIntervalDays = prefs.intervalDays"))
        // 순서: 요약 다시 그리기(loadSettings) → 간격 확인 → 결과/상태 갱신
        val loadAt = resume.indexOf("loadSettings()")
        val reschedAt = resume.indexOf("DealMonitorService.rescheduleInterval(this)")
        assertTrue("loadSettings 다음에 재동기화 확인", reschedAt > loadAt)
        // Prefs 에 마지막 반영 간격이 저장된다
        assertTrue(prefsKt.contains("var lastScheduledIntervalDays: Int"))
        assertTrue(prefsKt.contains("KEY_LAST_SCHEDULED_INTERVAL"))
    }

    @Test
    fun `직접 비교에서 지역이 없으면 검색 조건 화면을 연다`() {
        assertTrue(mainKt.contains("⚙ → 🔎 검색 조건"))
        assertTrue(mainKt.contains("openSettingsPanel(SettingsActivity.PANEL_CONDITIONS)"))
    }

    // ── 3. ⚙ 드롭다운 팝업 4줄 ──────────────────────────────────────

    @Test
    fun `⚙ 버튼을 누르면 둥근 흰색 드롭다운 팝업 4줄이 뜬다`() {
        val popupLayout = read("src/main/res/layout/popup_settings_menu.xml")
        assertTrue(popupLayout.contains("android:id=\"@+id/menuConditions\""))
        assertTrue(popupLayout.contains("android:id=\"@+id/menuApi\""))
        assertTrue(popupLayout.contains("android:id=\"@+id/menuUpdate\""))
        assertTrue(popupLayout.contains("android:id=\"@+id/menuSupport\""))
        assertTrue(popupLayout.contains("@string/menu_conditions"))
        assertTrue(popupLayout.contains("@string/menu_api"))
        assertTrue(popupLayout.contains("@string/menu_update"))
        assertTrue(popupLayout.contains("@string/menu_support"))
        assertEquals("팝업 메뉴는 딱 4줄", 4, Regex("style=\"@style/PopupMenuItem\"").findAll(popupLayout).count())
        // 순서: 🔎 검색 조건 → 🔑 API 입력 → 🔄 펌업 → ☕ 후원하기
        val order = listOf("@+id/menuConditions", "@+id/menuApi", "@+id/menuUpdate", "@+id/menuSupport")
            .map { popupLayout.indexOf(it) }
        assertEquals(order.sorted(), order)
        // 둥근 흰색 배경 (모서리 16dp)
        val bg = read("src/main/res/drawable/bg_popup_menu.xml")
        assertTrue(bg.contains("android:radius=\"16dp\""))
        assertTrue(bg.contains("@color/surface"))
        assertTrue(popupLayout.contains("@drawable/bg_popup_menu"))
        // MainActivity 가 ⚙ 바로 아래에 PopupWindow 로 띄운다
        assertTrue(mainKt.contains("PopupWindow("))
        assertTrue(mainKt.contains("R.layout.popup_settings_menu"))
        assertTrue(mainKt.contains("showAsDropDown(btnSettings"))
        assertTrue(mainKt.contains("R.id.menuConditions"))
        assertTrue(mainKt.contains("R.id.menuApi"))
        assertTrue(mainKt.contains("R.id.menuUpdate"))
        assertTrue(mainKt.contains("R.id.menuSupport"))
        // 4줄 문구
        assertTrue(stringsXml.contains("<string name=\"menu_conditions\">🔎 검색 조건</string>"))
        assertTrue(stringsXml.contains("<string name=\"menu_api\">🔑 API 입력</string>"))
        assertTrue(stringsXml.contains("<string name=\"menu_update\">🔄 펌업 (업데이트)</string>"))
        assertTrue(stringsXml.contains("<string name=\"menu_support\">☕ 후원하기</string>"))
        assertTrue(stringsXml.contains("<string name=\"title_conditions\">🔎 검색 조건</string>"))
    }

    @Test
    fun `검색 조건 메뉴가 PANEL_CONDITIONS 로 SettingsActivity 를 연다`() {
        assertTrue(mainKt.contains("SettingsActivity.PANEL_CONDITIONS"))
        assertTrue(mainKt.contains("SettingsActivity.PANEL_API"))
        assertTrue(mainKt.contains("SettingsActivity.PANEL_UPDATE"))
        assertTrue(mainKt.contains("SettingsActivity.PANEL_SUPPORT"))
        assertTrue(settingsKt.contains("const val EXTRA_PANEL"))
        assertTrue(settingsKt.contains("const val PANEL_CONDITIONS = \"conditions\""))
        assertTrue(settingsKt.contains("const val PANEL_API"))
        assertTrue(settingsKt.contains("const val PANEL_UPDATE"))
        assertTrue(settingsKt.contains("const val PANEL_SUPPORT"))
        assertTrue(settingsKt.contains("getStringExtra(EXTRA_PANEL)"))
        assertTrue(settingsKt.contains("PANEL_CONDITIONS -> R.string.title_conditions"))
        // 네 패널 모두 기본 GONE — 한 번에 하나만 보인다
        for (id in listOf("panelConditions", "panelApi", "panelUpdate", "panelSupport")) {
            assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
            val block = Regex("""<LinearLayout[^>]*android:id="@\+id/$id"[\s\S]*?>""").find(settingsXml)?.value
                ?: error("$id 선언을 찾지 못했다")
            assertTrue("$id 가 기본으로 보인다", block.contains("android:visibility=\"gone\""))
        }
        assertTrue(settingsKt.contains("panelConditions.visibility"))
        assertTrue(settingsKt.contains("panelApi.visibility"))
        assertTrue(settingsKt.contains("panelUpdate.visibility"))
        assertTrue(settingsKt.contains("panelSupport.visibility"))
        assertTrue(settingsKt.contains("R.string.title_api"))
        assertTrue(settingsKt.contains("R.string.title_update"))
        assertTrue(settingsKt.contains("R.string.title_support"))
    }

    // ── 4. 🔎 검색 조건 패널 — 메인에서 옮겨 온 다섯 가지 ──────────────

    @Test
    fun `검색 조건 패널에 기간 지역 평형 기준 퍼센트 자동 간격 입력칸이 모두 있다`() {
        val expected = listOf(
            "periodGroup", "period6", "period9", "period12", "periodHint",
            "sidoSeoul", "sidoIncheon", "sidoGyeonggi", "regionSummary", "btnPickRegions",
            "areaGroup", "areaAll", "area20", "area30", "area40",
            "thresholdGroup", "thr3", "thr5", "thr7", "thr10",
            "intervalGroup", "int1d", "int7d", "intManual", "intOff", "intervalHint"
        )
        for (id in expected) {
            assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
        }
        // panelConditions 블록 안에 다 들어 있다
        val start = settingsXml.indexOf("@+id/panelConditions")
        val panel = settingsXml.substring(start, settingsXml.indexOf("@+id/panelApi"))
        for (id in expected) assertTrue("panelConditions 안에 $id 가 없다", panel.contains("@+id/$id"))
        // 문자열 라벨
        assertTrue(panel.contains("@string/section_condition"))
        assertTrue(panel.contains("@string/label_period"))
        assertTrue(panel.contains("@string/label_region"))
        assertTrue(panel.contains("@string/label_area"))
        assertTrue(panel.contains("@string/label_threshold"))
        assertTrue(panel.contains("@string/label_interval"))
    }

    @Test
    fun `SettingsActivity 가 다섯 조건을 읽고 저장한다`() {
        // 불러오기
        assertTrue(settingsKt.contains("private fun loadConditions()"))
        assertTrue(settingsKt.contains("when (prefs.periodMonths)"))
        assertTrue(settingsKt.contains("when (prefs.areaBand)"))
        assertTrue(settingsKt.contains("when (prefs.thresholdPct.toInt())"))
        assertTrue(settingsKt.contains("when (prefs.intervalDays)"))
        assertTrue(settingsKt.contains("syncSidoChecks()"))
        assertTrue(settingsKt.contains("updatePeriodHint()"))
        assertTrue(settingsKt.contains("updateRegionSummary()"))
        // 저장
        assertTrue(settingsKt.contains("prefs.periodMonths = when (id)"))
        assertTrue(settingsKt.contains("prefs.areaBand = when (id)"))
        assertTrue(settingsKt.contains("prefs.thresholdPct = when (id)"))
        assertTrue(settingsKt.contains("prefs.intervalDays = value"))
        assertTrue(settingsKt.contains("prefs.regionCodes = RegionCatalog.resolve(current).map { it.lawdCd }"))
        // 지역 선택 · 시도 토글 · 구·시 자세히 · 수동입력 다이얼로그
        assertTrue(settingsKt.contains("private fun showRegionDialog()"))
        assertTrue(settingsKt.contains("private fun onSidoToggled("))
        assertTrue(settingsKt.contains("private fun showManualIntervalDialog()"))
        assertTrue(settingsKt.contains("R.id.btnPickRegions"))
        assertTrue(settingsKt.contains("R.id.intManual"))
        assertTrue(settingsKt.contains("ScanInterval.parseDays"))
        assertTrue(settingsKt.contains("TradeWindow.of(LocalDate.now(), prefs.period)"))
        // 패널을 열 때 조건을 다시 읽는다
        assertTrue(settingsKt.contains("if (which == PANEL_CONDITIONS) loadConditions()"))
        // 폰 단독 앱: 안경 관련은 없다
        assertFalse(settingsKt.contains("updateGlasses"))
        assertFalse(settingsKt.contains("R.id.voiceHint"))
    }

    // ── 5. 다른 설정 패널 (v1.16 그대로) ──────────────────────────────

    @Test
    fun `API 입력 화면에는 공식 API 키 네 개와 저장·상태만 있다`() {
        val expected = listOf(
            "inputDataKey", "inputNaverId", "inputNaverSecret", "inputKakaoKey",
            "btnSaveKeys", "keyStatus", "quoteKeyHint"
        )
        for (id in expected) assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
        assertTrue(settingsKt.contains("saveKeys("))
        assertTrue(settingsKt.contains("prefs.kakaoKey = inputKakaoKey.text.toString()"))
        assertFalse("설정 창에 직접 비교 입력칸이 남아 있다", settingsXml.contains("@+id/inputComplex"))
        assertFalse("설정 창에 급락 스위치가 남아 있다", settingsXml.contains("@+id/switchTradeDrops"))
        assertFalse("SettingsActivity 가 직접 비교를 다룬다", settingsKt.contains("runManualCompare"))
    }

    @Test
    fun `펌업 화면에는 현재 버전과 최신 버전 확인·앱 펌업·sha256 안내가 있다`() {
        val expected = listOf("updateStatusText", "btnCheckUpdate", "versionText")
        for (id in expected) assertTrue("activity_settings.xml 에 $id 가 없다", settingsXml.contains("@+id/$id"))
        assertTrue(settingsXml.contains("sha256.txt"))
        assertTrue(settingsKt.contains("checkForUpdate(showDialog = true)"))
        assertTrue(settingsKt.contains("BuildConfig.VERSION_NAME") && settingsKt.contains("BuildConfig.VERSION_CODE"))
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
        assertTrue(stringsXml.contains("<string name=\"btn_check_update\">최신 버전 확인 · 앱 펌업</string>"))
        assertTrue(stringsXml.contains("<string name=\"label_version\">v1.17 (versionCode 18)</string>") ||
            stringsXml.contains("<string name=\"label_version\">v1.17 (versionCode 18) · 개인 개발·테스트용 빌드</string>"))
        assertTrue(settingsKt.contains("updater.downloadAsync(ReleaseInfo.PHONE_ASSET"))
        assertFalse("안경 APK 자산을 내려받는다", settingsKt.contains("GLASSES_ASSET"))
        assertFalse("업데이트 창에 안경 펌업 버튼이 남아 있다", settingsKt.contains("안경 펌업"))
        assertFalse("업데이트 창이 안경 버전을 표시한다", settingsKt.contains("glassesVersion"))
    }

    // ── 6. 버전 · 상태 문구 ────────────────────────────────────────────

    @Test
    fun `버전은 1_17 versionCode 18 이다 - 폰과 안경`() {
        val gradle = read("build.gradle.kts")
        assertTrue(gradle.contains("versionCode = 18"))
        assertTrue(gradle.contains("versionName = \"1.17\""))
        val repoRoot = phoneFile("src/main/AndroidManifest.xml").absoluteFile.parentFile!!.parentFile!!.parentFile!!.parentFile!!
        val glasses = File(repoRoot, "glasses/build.gradle.kts").readText()
        assertTrue(glasses.contains("versionCode = 18"))
        assertTrue(glasses.contains("versionName = \"1.17\""))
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
    fun `테스트 알림은 폰 결과 목록에 가상 급매 카드를 넣는다 - 안경 전송 없음`() {
        assertTrue(serviceKt.contains("fun showTestAlert(context: Context)"))
        assertTrue(serviceKt.contains("DealAlert.sample()"))
        assertTrue(serviceKt.contains("ScanRunner.mergeAlerts"))
        assertFalse(serviceKt.contains("broadcastAlert("))
        assertFalse(serviceKt.contains("ACTION_PUSH_ALERT"))
        assertFalse(serviceKt.contains("encodeDeal("))
    }
}
