> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.17 (versionCode 18)

국토교통부 실거래가 Open API 와 네이버·카카오 **공식 검색 API**(블로그 + 카카오 웹 문서)로 아파트 급매를 찾아 주는 **폰 단독** 안드로이드 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다. v1.16 부터 안경 연결·음성 제어 기능은 제거했습니다.

이 릴리스는 앱이 직접 읽는 표식을 포함합니다 (아래 두 줄, 앱이 versionCode 로 버전을 비교).

VERSION_CODE=18
VERSION_NAME=1.17

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — **v1.17 검색 조건도 ⚙ 설정 안으로 · 조건 1줄 요약 · ⚙ 드롭다운 4줄(🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 · ☕ 후원하기)** · 실거래가 대비 급매 감시 · 자동 스캔 간격 일 단위(하루·일주일·수동입력·끄기) · 블로그·웹 게시글 호가 · 출처 글 링크 · 앱 자체 펌업 (v1.17, versionCode 18) |
| `sha256.txt` | 폰 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

> 안경 앱(`balni-apt-deal-glasses-debug.apk`)은 v1.15 까지였습니다. v1.16 이후 폰 앱은 폰 단독 앱이라 안경 연결·안경 펌업 기능이 없습니다.

## v1.17 변경점 — 검색 조건도 ⚙ 설정 안으로

### 1. 검색 조건을 ⚙ 설정 안으로 이동
- 메인에서 **검색 조건 카드**(비교 기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)를 뺐습니다.
- 대신 상단 상태 카드 아래에 **현재 설정된 검색 조건 1줄 요약**만 표시합니다 — 예: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격` (`ConditionSummary.line(...)`).
- 메인 화면은 세 카드뿐: **① 매물 찾기 시작/종료 + 지금 한 번 스캔 + 마지막 스캔 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보**.

### 2. ⚙ 드롭다운 팝업 4줄
- **🔎 검색 조건** / **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**
- 🔎 **검색 조건** — 실거래가 비교 기간(6/9/12개월) · 지역(서울/인천/경기 + `구·시 자세히 선택`) · 평형/면적 · 급매 기준 % · 자동 스캔 간격(하루/일주일/수동입력/끄기)
  - 바꾸고 뒤로가기로 메인에 돌아오면 `MainActivity.onResume` 이 즉시 조건 1줄 요약을 다시 그리고, 스캔 간격이 바뀌었으면 `DealMonitorService.rescheduleInterval` 로 다음 스캔 예약을 새 간격에 맞춥니다(`Prefs.lastScheduledIntervalDays`).
- 🔑 **API 입력** — data.go.kr 서비스키 · 네이버 Client ID/Secret · 카카오 REST API 키 + 「키 저장」 + 저장 상태 (이 휴대폰 SharedPreferences 에만 저장)
- 🔄 **펌업 (앱 업데이트)** — 현재 `v1.17 (versionCode 18)` · 최신 버전 확인 · 앱 펌업 버튼 · sha256 안내
- ☕ **후원하기** — 카카오페이 후원 QR 열기 버튼 + 법적 고지·출처 안내

### 3. 안전장치 유지
- 폰 단독 앱(안경 연결·음성 없음), `WorkManager` 주기 스캔, `dataSync` 타입 하나, `onTimeout`, `ForegroundPolicy`, `CrashRecorder`, `START_NOT_STICKY` 그대로.

### 4. 버전
- 폰 앱 `versionCode 18 / versionName 1.17` (안경 모듈도 18 / 1.17 로 맞춤 · 릴리스 자산은 폰 APK + sha256.txt)

## 검증
- 전체 테스트 **437개** 통과 (shared 267 · phone 151 · glasses 19), 실패 0 — 신규·갱신 `V117SettingsConditionsUiTest` 21 · `ConditionSummaryTest` 6
  - 메인 카드 3개뿐, 검색 조건 입력칸 26개가 메인에서 모두 빠짐, `conditionSummary` 한 줄 요약(`ConditionSummary.line`), `onResume` 의 요약 재표시 + `rescheduleInterval` 재동기화
  - ⚙ 드롭다운 4줄(`PopupWindow` · 둥근 흰색 16dp), 네 패널(`PANEL_CONDITIONS`/`PANEL_API`/`PANEL_UPDATE`/`PANEL_SUPPORT`) 각각의 화면 내용
  - `V116ReleaseLiveTest` → `V117ReleaseLiveTest` (versionCode 18 · 1.17 · 폰 APK + sha256.txt)
- 폰 APK `aapt2 dump badging` → `versionCode='18' versionName='1.17'`, debug 인증서 `SHA-256 e1044484…8462` (v1.16 과 같은 키)
- 폰 APK 크기 7,527,952B · SHA-256 `a7ee36b75ebfff15f170aaf1d02740d880c342e98aacd007ae8e7ff518ea0213`
- 원격 재다운로드 `sha256sum -c sha256.txt` → OK

## 미리보기
- `screenshots/preview_phone_v1_17_main.png` — 새 메인 화면(① 매물 찾기 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보)
- `screenshots/preview_phone_v1_17_settings.png` — 왼쪽 ⚙ 드롭다운 4줄, 오른쪽 🔎 검색 조건 화면
- `screenshots/preview_phone_v1.png` — 새 메인 사본
