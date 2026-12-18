# Balni 부동산 급매 v1.17 (versionCode 18) — 릴리스 노트

> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**

VERSION_CODE=18
VERSION_NAME=1.17

## 왜 바꿨나
성실님 요청 — 「검색 조건도 설정 안으로」.
- v1.16 메인에는 아직 기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격을 고르는 **검색 조건 카드**가 있어 화면이 길었습니다.
- v1.17 은 검색 조건 카드를 **⚙ → 🔎 검색 조건** 화면으로 옮기고, 메인에는 **현재 조건 1줄 요약**만 남겼습니다. 메인은 ① 매물 찾기(+ 요약) ② 고급 검색 · 매물 직접 비교 ③ 급매 후보 세 카드뿐이라 스크롤이 훨씬 짧아졌습니다.

## 바뀐 것

### 1. `검색 조건` 을 ⚙ 설정 안으로 이동
`MainActivity.kt` · `activity_main.xml`
- 메인에서 **검색 조건 카드**(비교 기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)와 그 리스너·다이얼로그(`showRegionDialog` · `showManualIntervalDialog` 등)를 모두 뺐습니다.
- 대신 상단 상태 카드(① 매물 찾기) 맨 아래에 **현재 설정된 검색 조건 1줄 요약** `conditionSummary` 만 표시합니다 (`maxLines=1`, 회색 칩 배경 · `primary_dark` 글자).
  - 예: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`
  - 조각은 기간 · 시도/총 몇 곳 · 평형 · 급매 기준 % · 자동 스캔 간격 다섯 개로 고정. 시도는 서울 → 인천 → 경기 순, 지역이 없으면 `지역 없음`.
  - 문구는 공용 순수 함수 **`ConditionSummary.line(...)`** (`shared/.../ui/ConditionSummary.kt`)가 만듭니다.
- 메인 화면 구성: **① 매물 찾기 시작/종료 + 지금 한 번 스캔 + 마지막 스캔 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보**.
- 「매물 직접 비교」에서 지역이 비어 있으면 `⚙ → 🔎 검색 조건` 안내와 함께 검색 조건 화면을 엽니다.

### 2. ⚙ 드롭다운 팝업 4줄 (`popup_settings_menu.xml`)
- **🔎 검색 조건** (`menuConditions` → `PANEL_CONDITIONS`)
- **🔑 API 입력** (`PANEL_API`)
- **🔄 펌업 (업데이트)** (`PANEL_UPDATE`)
- **☕ 후원하기** (`PANEL_SUPPORT`)
- 둥근 흰색 `PopupWindow`(모서리 16dp, elevation 12dp), ⚙ 버튼 바로 아래에 뜨는 모양은 그대로이고 줄이 하나 늘었습니다.

### 3. 🔎 검색 조건 화면 — `SettingsActivity` `PANEL_CONDITIONS`
`activity_settings.xml` `panelConditions` · `SettingsActivity.kt`
- v1.16 메인의 검색 조건 카드를 그대로 옮겼습니다: **실거래가 비교 기간**(6개월/9개월/1년 · 기간 안내줄) · **지역**(서울/인천/경기 칩 + `구·시 자세히 선택` 다이얼로그 · 선택 요약) · **평형/면적**(전체/20평대/30평대/40평+) · **급매 기준 %**(3/5/7/10%) · **자동 스캔 간격**(하루/일주일/수동입력 1~365일/끄기 + 안내줄) + 25% 이상 낙폭 제외 안내.
- 화면 제목은 `🔎 검색 조건` (`title_conditions`). 뒤로가기 버튼으로 메인에 돌아옵니다.
- 네 패널(`panelConditions` · `panelApi` · `panelUpdate` · `panelSupport`) 중 드롭다운에서 고른 하나만 보입니다.

### 4. 뒤로가기로 돌아오면 즉시 반영 — `MainActivity.onResume`
- `loadSettings()` 로 조건 1줄 요약을 다시 그립니다.
- `Prefs.lastScheduledIntervalDays`(새 키 `last_scheduled_interval_days`)와 `prefs.intervalDays` 가 다르면(= 검색 조건 화면에서 자동 스캔 간격을 바꿨으면) **`DealMonitorService.rescheduleInterval(this)`** 로 다음 스캔 예약을 새 간격에 맞추고 반영값을 저장합니다.
  - 한 번만 재예약하도록 반영값을 저장하므로 메인을 드나들어도 불필요한 재예약·상태 문구 덮어쓰기가 없습니다.
  - 설정 화면에서 홈 키로 나갔다가 앱을 다시 열어도 이 차이를 보고 예약을 맞춥니다.

### 5. v1.15 / v1.16 안전장치 유지
- 폰 단독 앱(안경 연결·음성 없음), `WorkManager` 주기 스캔, `DataSync` 타입 하나, `onTimeout`, `ForegroundPolicy`, `CrashRecorder`, `START_NOT_STICKY`, 안경 관련 권한 없음 — 그대로입니다.

### 6. 버전
- 폰 앱 `versionCode 18 / versionName 1.17` (`com.balni.aptdeal.phone`, 기존 debug 서명 키 유지)
- 안경 앱 `glasses/build.gradle.kts` 도 `versionCode 18 / versionName 1.17` 로 맞춤 (이 릴리스 자산은 v1.16 과 같이 폰 APK 와 sha256.txt 두 개입니다)

## 검증
- 전체 테스트 **437개** 통과 (shared 267 · phone 151 · glasses 19), 실패 0
  - `V117SettingsConditionsUiTest` **21**: 메인 카드 3개뿐 ·검색 조건 입력칸 26개가 메인 레이아웃/`MainActivity` 에서 모두 빠짐 · `conditionSummary` 위치와 `maxLines=1` · `ConditionSummary.line(...)` 사용 · `onResume` 이 `loadSettings()` 뒤 `lastScheduledIntervalDays != intervalDays` 일 때만 `rescheduleInterval(this)` 후 반영값 저장 · `Prefs.lastScheduledIntervalDays` · ⚙ 팝업 4줄(순서·문구·`PopupMenuItem` 4개·둥근 흰색 16dp) · 4패널 기본 GONE 과 `PANEL_CONDITIONS` 전환 · `panelConditions` 안 다섯 조건 입력칸 전부 · `SettingsActivity` 저장 로직(기간/지역/평형/기준 %/간격 · 지역 선택 · 시도 토글 · 수동입력 다이얼로그) · API 입력·펌업·후원 패널 그대로 · v1.15/v1.16 안전장치 유지 · 버전 1.17/18(폰·안경)
  - `ConditionSummaryTest` **6**: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`, 시도 순서, 지역 없음, 평형·%·간격 조각, 항상 5조각
  - `V116ReleaseLiveTest` → `V117ReleaseLiveTest` (versionCode 18 · 1.17 · 폰 APK + sha256.txt, 안경 APK 없음)
- 폰 APK `aapt2 dump badging` → `versionCode='18' versionName='1.17'`, debug 인증서 `SHA-256 e1044484…8462` (v1.16 과 같은 키)
- 폰 APK 매니페스트 권한: INTERNET · ACCESS_NETWORK_STATE · FOREGROUND_SERVICE · FOREGROUND_SERVICE_DATA_SYNC · POST_NOTIFICATIONS · WAKE_LOCK · REQUEST_INSTALL_PACKAGES · RECEIVE_BOOT_COMPLETED (BLUETOOTH/RECORD_AUDIO 없음), `DealMonitorService foregroundServiceType=dataSync`
- 폰 APK 크기 7,527,952B · SHA-256 `a7ee36b75ebfff15f170aaf1d02740d880c342e98aacd007ae8e7ff518ea0213`
- 원격 재다운로드 `sha256sum -c sha256.txt` → OK

## 미리보기
- `screenshots/preview_phone_v1_17_main.png` — 새 메인 화면(① 매물 찾기 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보)
- `screenshots/preview_phone_v1_17_settings.png` — 왼쪽 ⚙ 드롭다운 4줄(🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기), 오른쪽 🔎 검색 조건 화면
- `screenshots/preview_phone_v1.png` — 새 메인(`preview_phone_v1_17_main.png`) 사본
