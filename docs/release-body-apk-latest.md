> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.16 (versionCode 17)

국토교통부 실거래가 Open API 와 네이버·카카오 **공식 검색 API**(블로그 + 카카오 웹 문서)로 아파트 급매를 찾아 주는 **폰 단독** 안드로이드 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다. v1.16 부터 안경 연결·음성 제어 기능은 제거했습니다.

이 릴리스는 앱이 직접 읽는 표식을 포함합니다 (아래 두 줄, 앱이 versionCode 로 버전을 비교).

VERSION_CODE=17
VERSION_NAME=1.16

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — **v1.16 폰 단독 앱 · 심플해진 메인 · ⚙ 드롭다운 3메뉴(🔑 API 입력 · 🔄 펌업 · ☕ 후원하기) · 고급 검색·매물 직접 비교 메인 복귀** · 실거래가 대비 급매 감시 · 자동 스캔 간격 일 단위(하루·일주일·수동입력·끄기) · 블로그·웹 게시글 호가 · 출처 글 링크 · 앱 자체 펌업 (v1.16, versionCode 17) |
| `sha256.txt` | 폰 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

> 안경 앱(`balni-apt-deal-glasses-debug.apk`)은 v1.15 까지였습니다. v1.16 폰 앱은 폰 단독 앱이라 안경 연결·안경 펌업 기능이 없습니다.

## v1.16 변경점 — 심플해진 메인 화면 · ⚙ 드롭다운 3메뉴 · 폰 단독 앱

### 1. 폰 단독 앱 — 안경 연결·음성 제어·안경 펌업 제거
- `GlassesLink.kt` · `VoiceController.kt` 삭제. `AndroidManifest.xml` 에서 `BLUETOOTH*` · `RECORD_AUDIO` · `MODIFY_AUDIO_SETTINGS` · `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한을 뺐습니다.
- `DealMonitorService` 는 `dataSync` 타입 하나만 남았습니다(WorkManager 승격 서비스 유지). v1.15 의 `onTimeout` 안전 정리 · `START_NOT_STICKY` · FGS 시작 예외 방어 · 크래시 요약 기록은 그대로.
- 카드의 「이 후보를 안경으로 보내기」 버튼 삭제. 상태줄은 `매물 찾기 꺼짐` / `매물 찾는 중 · 1일 간격`.
- 테스트 알림은 폰 결과 목록에 가상 급매 카드 1장을 넣습니다.

### 2. 심플해진 메인 화면 — 고급 검색 · 매물 직접 비교는 메인으로
- ① **매물 찾기 시작/종료** · **지금 한 번 스캔** · 마지막 스캔 줄
- ② **검색 조건** — 기간(6/9/12개월) · 지역(서울/인천/경기 + 구·시 자세히) · 평형/면적 · 급매 기준 % · 자동 스캔 간격 (칩 36dp → 32dp 로 콤팩트)
- ③ **고급 검색 · 매물 직접 비교** — `실거래 급락도 함께 보기` 스위치 · 단지명/전용면적/매물 호가 + 「실거래가와 비교」 · 「테스트 알림」
- ④ **급매 후보** 목록

### 3. ⚙ 드롭다운 팝업 메뉴 3줄 → 각 화면이 바로 열림
- 메인 우측 상단 **⚙** 를 누르면 그 바로 아래에 **둥근 흰색 드롭다운 팝업**(`PopupWindow`, 모서리 16dp, 은은한 그림자)이 뜹니다.
- 3줄만: **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**
  - **🔑 API 입력** — data.go.kr 서비스키 · 네이버 Client ID/Secret · 카카오 REST API 키 + 「키 저장」 + 저장 상태 (이 휴대폰 SharedPreferences 에만 저장)
  - **🔄 펌업 (앱 업데이트)** — 현재 `v1.16 (versionCode 17)` · 최신 버전 확인 · 앱 펌업 버튼 · sha256 안내
  - **☕ 후원하기** — 카카오페이 후원 QR 열기 버튼 + 법적 고지·출처 안내
- 새 버전 배너와 「API 키가 필요합니다」 안내 창도 해당 화면(펌업 / API 입력)을 바로 엽니다.

## 검증
- 전체 테스트 **426개** 통과 (shared 261 · phone 146 · glasses 19), 실패 0 — 신규·갱신 `V116PhoneOnlyUiTest` 16개
  - 블루투스·마이크·connectedDevice 권한 삭제, `dataSync` 타입만, `GlassesLink`·`VoiceController` 삭제, 안경 관련 레이아웃·문구 제거
  - 메인 화면 구성(검색·조건·고급 검색·직접 비교·결과), ⚙ 드롭다운 팝업 3줄(`PopupWindow`·둥근 흰색 배경), 세 패널(`PANEL_API`/`PANEL_UPDATE`/`PANEL_SUPPORT`) 각각의 화면 내용
  - `V115ReleaseLiveTest` → `V116ReleaseLiveTest` (versionCode 17 · 1.16 · 폰 APK + sha256.txt)
- 폰 APK `aapt2 dump badging` → `versionCode='17' versionName='1.16'`, debug 인증서 `SHA-256 e1044484…8462` (v1.15 와 같은 키)
- 원격 재다운로드 `sha256sum -c sha256.txt` → OK

## 미리보기
- `screenshots/preview_phone_v1_16_main.png` — 새 메인 화면(고급 검색 · 매물 직접 비교 포함)
- `screenshots/preview_phone_v1_16_settings.png` — ⚙ 를 눌렀을 때 메인 상단 우측에 뜨는 둥근 흰색 드롭다운 팝업 3줄
- `screenshots/preview_phone_v1.png` — 새 메인 사본
