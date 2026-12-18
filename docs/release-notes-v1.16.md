# Balni 부동산 급매 v1.16 (versionCode 17) — 릴리스 노트

> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**

VERSION_CODE=17
VERSION_NAME=1.16

## 왜 바꿨나
성실님 피드백 — 「메인 화면이 복잡하다 · ⚙ 설정에 입력칸이 한꺼번에 길게 펼쳐져 있다 · 안경은 이제 안 쓴다」.
- v1.15 메인에는 안경 연결·음성 제어 카드와 API 키·직접 비교·업데이트·후원까지 모두 있어 세로로 길었습니다.
- v1.16 은 **폰 단독 앱**으로 정리하고, 메인은 ① 검색 ② 조건 ③ 고급 검색·매물 직접 비교 ④ 결과만 남겼습니다.
- ⚙ 를 누르면 별도 화면이 아니라 **메인 우측 상단 ⚙ 바로 아래에 둥근 흰색 드롭다운 팝업 3줄**(🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)이 뜨고, 고른 항목의 화면이 바로 열립니다. (카카오톡 설정 메뉴 사진과 같은 모양)

## 바뀐 것

### 1. 폰 단독 앱 — 안경 연결·음성 제어·안경 펌업 제거
- 삭제: `GlassesLink.kt`, `VoiceController.kt` (블루투스 SPP 서버·음성 인식·안경 APK 전송)
- `AndroidManifest.xml`: `BLUETOOTH*` · `RECORD_AUDIO` · `MODIFY_AUDIO_SETTINGS` · `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 삭제. 서비스는 `dataSync` 타입 하나만 남김(WorkManager 승격 서비스 `dataSync` 유지). 남은 권한: INTERNET · ACCESS_NETWORK_STATE · FOREGROUND_SERVICE · FOREGROUND_SERVICE_DATA_SYNC · POST_NOTIFICATIONS · WAKE_LOCK · REQUEST_INSTALL_PACKAGES · RECEIVE_BOOT_COMPLETED
- `DealMonitorService.kt`: 안경 연결·음성·안경 펌업 분기를 걷어내 642줄 감소. v1.15 의 `onTimeout` 안전 정리 · `START_NOT_STICKY` · FGS 시작 예외 방어 · 크래시 기록은 그대로 유지
- 알림 카드의 「이 후보를 안경으로 보내기」 버튼 삭제 (`item_deal_card.xml`)
- 상태줄: `매물 찾기 꺼짐` / `매물 찾는 중 · 1일 간격` (안경 상태 없음, `MonitorState.scanStatusLine`)
- 「테스트용 가상 급매 알림」은 안경 대신 **폰 결과 목록에 가상 급매 카드 1장**을 넣습니다

### 2. 심플해진 메인 화면 — 고급 검색 · 매물 직접 비교는 메인으로
`MainActivity.kt` · `activity_main.xml`
- ① **매물 찾기 시작/종료** · **지금 한 번 스캔** · 마지막 스캔 줄
- ② **검색 조건** — 실거래가 비교 기간(6/9/12개월) · 지역(서울/인천/경기 + 구·시 자세히) · 평형/면적 · 급매 기준 % · 자동 스캔 간격. 칩 높이 36dp → 32dp 로 콤팩트하게
- ③ **고급 검색 · 매물 직접 비교** (메인으로 복귀)
  - `실거래 급락도 함께 보기 (고급 · 기본 꺼짐)` 스위치 (`includeTradeDrops`)
  - `매물 직접 비교` — 단지명 · 전용면적(㎡) · 매물 호가(만원) → 「실거래가와 비교」 → 결과를 급매 후보 목록에 추가
  - 「테스트 알림」 버튼(가상 급매 카드 1장)
- ④ **급매 후보** 목록 + 빈 상태 안내
- 우측 상단 **⚙** 버튼은 그대로

### 3. ⚙ 드롭다운 팝업 메뉴 3줄 → 각 화면으로 바로
`MainActivity.showSettingsPopup()` · `popup_settings_menu.xml` · `bg_popup_menu.xml`
- ⚙ 버튼을 누르면 그 바로 아래에 **둥근 흰색 `PopupWindow`**(모서리 16dp, elevation 12dp, 바깥 터치·뒤로가기로 닫힘)가 뜹니다.
- 3줄만: **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**
- 각 줄을 누르면 `SettingsActivity` 가 패널 이름(`PANEL_API` · `PANEL_UPDATE` · `PANEL_SUPPORT`)을 받아 해당 화면 하나만 엽니다.
  - **🔑 API 입력** — data.go.kr 서비스키(필수) · 네이버 Client ID/Secret(선택) · 카카오 REST API 키(무료) + 「키 저장」 + 저장 상태 · 카카오 키 안내. 키는 이 휴대폰 `SharedPreferences` 에만 저장
  - **🔄 펌업 (앱 업데이트)** — 현재 버전 `v1.16 (versionCode 17)` · 최신 버전 확인 · 앱 펌업 버튼 · sha256.txt 와 내려받은 APK 해시가 같을 때만 설치 안내
  - **☕ 후원하기** — 「카카오페이 후원 QR 열기」 버튼 + 법적 고지·데이터 출처 안내
- 새 버전 배너·「API 키가 필요합니다」 안내 창도 해당 화면(펌업 / API 입력)을 바로 엽니다.
- v1.15 의 안경 자동 펌업·안경 버전 표시는 삭제 (폰 앱 자체 업데이트만)

### 4. 버전
- 폰 앱 `versionCode 17 / versionName 1.16` (`com.balni.aptdeal.phone`, 기존 debug 서명 키 유지)
- 안경 앱은 v1.15(`versionCode 16`)에서 멈춤 — v1.16 폰 앱에는 안경 연결 기능이 없습니다. 이 릴리스 자산은 폰 APK 와 sha256.txt 두 개입니다.

## 검증
- 전체 테스트 **426개** 통과 (shared 261 · phone 146 · glasses 19), 실패 0
  - `V116PhoneOnlyUiTest` 16: 블루투스·마이크·connectedDevice 권한 삭제, `dataSync` 타입만, `GlassesLink`·`VoiceController` 삭제, 안경 관련 레이아웃·문구 제거, 메인 화면 구성(검색·조건·고급 검색·직접 비교·결과), API 키·업데이트·후원이 메인에 없음, ⚙ 드롭다운 팝업 3줄(`PopupWindow`·`showAsDropDown(btnSettings`·둥근 흰색 배경), 세 패널 전환(`PANEL_API`/`PANEL_UPDATE`/`PANEL_SUPPORT`), API 입력·펌업·후원 화면 내용, 버전 1.16/17, 상태줄, 테스트 알림
  - `V115ReleaseLiveTest` → `V116ReleaseLiveTest` (versionCode 17 · 1.16 · 폰 APK + sha256.txt, 안경 APK 없음)
- 폰 APK `aapt2 dump badging` → `versionCode='17' versionName='1.16'`, debug 인증서 `SHA-256 e1044484…8462` (v1.15 와 같은 키)
- 폰 APK 매니페스트 권한: INTERNET · ACCESS_NETWORK_STATE · FOREGROUND_SERVICE · FOREGROUND_SERVICE_DATA_SYNC · POST_NOTIFICATIONS · WAKE_LOCK · REQUEST_INSTALL_PACKAGES · RECEIVE_BOOT_COMPLETED (BLUETOOTH/RECORD_AUDIO 없음), `DealMonitorService foregroundServiceType=dataSync`
- 원격 재다운로드 `sha256sum -c sha256.txt` → OK

## 미리보기
- `screenshots/preview_phone_v1_16_main.png` — 새 메인 화면(① 매물 찾기 ② 검색 조건 ③ 고급 검색 · 매물 직접 비교 ④ 급매 후보)
- `screenshots/preview_phone_v1_16_settings.png` — ⚙ 를 누르면 메인 상단 우측에 뜨는 둥근 흰색 드롭다운 팝업 3줄(🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)
- `screenshots/preview_phone_v1.png` — 새 메인(`preview_phone_v1_16_main.png`) 사본
