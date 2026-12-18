> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# 변경 이력 (CHANGELOG) — Balni 부동산 급매

`ssil247-boop/balni-apt-deal` — 국토교통부 실거래가와 네이버·카카오 공식 검색 API로 아파트 급매를 찾아
로키드 AI 글래스 HUD 로 알려 주는 두 APK(폰 + 안경) 앱입니다.

- 저장소: <https://github.com/ssil247-boop/balni-apt-deal>
- 최신 테스트 빌드: v1.17 (`versionCode 18`) — Release [`apk-latest`](https://github.com/ssil247-boop/balni-apt-deal/releases/tag/apk-latest)
- **이 저장소와 APK 는 개인 개발·테스트용이며 일반 사용자는 다운로드·설치하지 마세요.**

## 버전 요약

| 버전 | versionCode | 날짜 | 핵심 변경 | 오류·수정 |
| --- | --- | --- | --- | --- |
| v1.17 | 18 | 2026-12-19 | **검색 조건도 ⚙ 설정 안으로** — 메인의 검색 조건 카드(기간·지역·평형/면적·급매 기준 %·자동 스캔 간격)를 `SettingsActivity` `PANEL_CONDITIONS`(🔎 검색 조건)로 옮기고 메인에는 **조건 1줄 요약**(`ConditionSummary.line`, 예: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`)만, 메인 카드 3개(매물 찾기+요약 · 고급 검색 · 급매 후보), ⚙ 드롭다운 팝업 **4줄**(🔎 검색 조건 · 🔑 API 입력 · 🔄 펌업 · ☕ 후원하기), 뒤로가기 시 `onResume` 이 요약 재표시 + 간격이 바뀌었으면 `rescheduleInterval` 재동기화(`Prefs.lastScheduledIntervalDays`) | 테스트 27개 추가·갱신(437개) |
| v1.16 | 17 | 2026-12-19 | **폰 단독 앱 · 심플해진 메인 · ⚙ 드롭다운 3메뉴** — 안경 연결·음성 제어·안경 펌업 삭제(`GlassesLink`·`VoiceController`, 블루투스·마이크 권한), 메인 ① 매물 찾기 ② 검색 조건 ③ **고급 검색 · 매물 직접 비교**(실거래 급락 스위치·단지명/면적/호가 비교·테스트 알림) ④ 급매 후보, ⚙ 를 누르면 우측 상단 바로 아래 **둥근 흰색 드롭다운 팝업 3줄**(🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기) → 각 화면이 바로 열림, 칩 36dp→32dp | 테스트 16개 추가·갱신(426개) |
| v1.15 | 16 | 2026-12-19 | **시간 경과 후 비정상종료 수정** — 안경 연결(블루투스 SPP)은 시간 제한 없는 `connectedDevice` 타입, 주기 스캔은 WorkManager 예약(스캔 중에만 잠깐 `dataSync`), `Service.onTimeout(startId, fgsType)` 오버라이드로 크래시 없이 정리+다음 스캔 재예약, `ForegroundServiceStartNotAllowedException`·`SecurityException` 방어, `START_NOT_STICKY`, 크래시 요약 저장 | 테스트 15개 추가(410개) + 7일 시뮬레이션 |
| v1.14 | 15 | 2026-12-18 | **시장 동향·6억대 가격대 글 차단** — 공인중개사가 쓴 글이어도 `시장 동향`·`부동산 동향`·`거래 동향`·`매매 동향`·`전월세 시장`·`시장 흐름`·`월간/주간 동향`·`최근 실거래 자료`·`시황`·`동향` 표현이 있으면 즉시 제외(실제 제보: 이지영공인중개사사무소 「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」), `6억대`·`6억원대`·`6억 5천대`·`6억 초반/중반/후반/초중반`·`6억대 초반`·`6억~7억`·`6~7억` 같은 가격대·범위 표현은 호가로 파싱·채택하지 않음(`Reason.VAGUE_PRICE`), `6억 5,000만원`·`7.2억` 확정 호가는 통과, `AlertCachePolicy` 형식 7→8 | 테스트 13개 추가(391개) + 60회 스트레스 |
| v1.13 | 14 | 2026-12-18 | **블로그·웹(온라인 플랫폼) 중개소·직거래 단일 매물 검색** — 네이버 블로그 전용 제한 없음(티스토리·카카오 카페·중개소 홈페이지·당근부동산·블로그스팟 등), `단지명 급매 부동산` 검색어 + 카카오 웹 문서 검색(`BlogSource.web`) 보조, `당근부동산(daangn.com)`·개인 직거래 단일 매매글 허용(단지명+평형/층/동+호가 1건, 경매·뉴스·재테크·시세·모음 글 차단), `34A`/`34B`/`84A`/`110A/84㎡` 타입 표기와 `7.2억` 소수점 억 파싱, 스캔 시 입력칸 API 키 자동 저장, 급락 카드 문구(키 있음/없음) 구분, 카드 출처줄 `직거래`·`당근부동산` 표기 | 테스트 21개 추가(378개) + 60회 스트레스 |
| v1.12 | 13 | 2026-12-18 | **공인중개사가 쓴 단일 아파트 매매 글만 급매로** — 작성자 중개소 판별(`ㅇㅇ부동산`·`공인중개사사무소`·`중개법인`), 과거 실거래가·시세표·총정리·모음·TOP 글 차단, 다른 단지·매매가 2건 이상 나열 차단, 10% 이상·`급매`/`급급매` 키워드는 2차 정밀 검증(단지명+평형/층/동+매매 호가 1건), 카드에 작성 중개소명, `AlertCachePolicy` 형식 7 | 테스트 30개 추가(357개) + 60회 스트레스 |
| v1.11 | 12 | 2026-12-17 | **네이버부동산 링크를 `fin.land.naver.com/search?q=` 로 교체 · 403 오류 문구 정리** — 옛 `m.land.naver.com/search/result/` 제거, `실거래가 API 인증 실패 또는 일일 트래픽 한도 초과(403)` 로 `API API` 겹침 제거 | 테스트 7개 추가(327개) |
| v1.10 | 11 | 2026-12-17 | **최근 30일 실제 매물 글만 호가로 · 카드에 출처 글 링크** — 네이버 `sort=date`·카카오 `sort=recency`, 30일 초과/작성일 없음 글 제외, "체감 유동성"·입지 분석·청약·전망·총정리 같은 칼럼·홍보글 제외, `DealAlert.sourceUrl`/`sourceDate` + 폰 카드 `[출처 글]` 버튼·작성일, `AlertCachePolicy` 형식 6 | 테스트 17개 추가(320개) + 60회 스트레스 |
| v1.9 | 10 | 2026-12-17 | **급매물은 블로그·웹 게시글(호가)만 · 실거래가 정확도 근본 수정** — 키 없이 만든 '최근 3개월 최저 실거래' 급매 카드 제거(급락은 고급 옵션·기본 꺼짐), `fetchRtmsMonth` 최대 10페이지, 상한 이상치(중위가 +40%) 제외, 기준가 2층 이상 우선+최근 3개월 중위값, `areaKey` 1㎡ 단위, `AlertCachePolicy` 형식 5로 v1.8 이하 캐시 정리 | 실 API 검증(238건) + 60회 스트레스 + 테스트 22개 추가(303개) |
| v1.8 | 9 | 2026-12-17 | **비정상 급락 기준 25% 강화** — 낙폭 상한 40% → 25%(24% 통과·25% 이상 제외), 호가·실거래 급락·이상치 제거·캐시에 일관 적용, `AlertCachePolicy` 형식 4로 v1.7 이하 캐시 자동 정리, 조건 설정에 25% 안내 문구 | 테스트 3개 추가(281개) |
| v1.7 | 8 | 2026-12-17 | **동명이인 단지 분리 · 전세·대출 금액 오인 차단** — 묶음 키에 시·구·법정동 포함, 블로그 검색어에 동 이름, 금액 앞 문맥으로 비매매 금액 제외, 호가 모드 40% 이상 낙폭 차단, 알림 id 에 위치 포함, 옛 캐시 한 번 비우기 | 테스트 23개 추가(278개) |
| v1.6 | 7 | 2026-12-17 | **직거래·특수거래·비정상 이상치 자동 제외 · 시·구·동 위치 100% 보장 · 지역+단지명 검색** — `dealingGbn` 파싱, 직거래·40% 이상 낙폭 제외, 구버전 무위치 캐시 자동 정리, 네이버부동산·호갱노노·블로그 검색어에 위치 포함 | 테스트 28개 추가(255개) |
| v1.5 | 6 | 2026-12-17 | **찾은 매물에 시·구·동 표시** — 폰 카드 맨 위 위치 배지, 안경 HUD 요약·상세 `위치 인천 서해구 청라동` 줄, TTS 위치 안내, `DealLocation` 중복 제거·시·도 축약 | 테스트 25개 추가(227개) |
| v1.4 | 5 | 2026-12-17 | **자동 스캔 간격을 일 단위로 — `하루 · 일주일 · 수동입력(1~365일) · 끄기`** — 분/시간 칩 제거, 직접 입력 다이얼로그, 옛 분 단위 값 자동 마이그레이션, 폰 상태줄·안경 HUD `1일/N일 스캔` | 테스트 17개 추가(202개) |
| v1.3 | 4 | 2026-12-17 | **인천 2026 행정개편(서해구·검단구·제물포구·영종구) 반영 · 검색 키 없이 실거래 급락 자동 탐지 · 카카오/다음 검색 API · 실거래가 API 자동 fallback** — 옛 28260 폐지 코드 매핑, `카카오 REST API 키`, `[실거래 급락]` HUD, 상세→일반 API fallback | 개발 중 발견·수정 3건 + 테스트 29개 추가(185개) |
| v1.2 | 3 | 2026-12-17 | **자동 업데이트 · 안경 자동 펌업(APK 블루투스 전송 + SHA-256 검증) · 안경 음성 제어/폰 음성 명령** — GitHub Release `apk-latest` 확인, `업데이트 확인 · 자동 펌업`/`안경 자동 펌업`, `안경 음성 제어` 스위치와 `🎤 음성 명령`, 새버전 배너 | 개발 중 발견·수정 2건 + 시뮬레이션 테스트 15개 추가 |
| v1.1 | 2 | 2026-12-17 | **`안경 연결 / 연결 중지` 버튼을 `매물 찾기 시작 / 종료` 와 분리** — 안경 연결(SPP 서버)과 주기 스캔을 독립 상태(`MonitorState`)로 관리, 연결 중지 시 안경 `clear`(TTS/오디오 중지) 전송, 폰 미리보기 갱신 | 개발 중 발견·수정 2건(아래) |
| v1.0 | 1 | 2026-12-17 | 첫 배포. 폰↔안경 두 APK, 실거래가 6/9/12개월 비교, 서울·인천·경기 법정동코드 선택, 평형/타입 필터, 급매 기준 3·5·7·10%, 블루투스 SPP JSON 알림, 안경 초록 단색 HUD(상태줄 y=60), `매물 찾기 시작/종료` 토글, 테스트 가상 알림, 카카오페이 후원 | 개발 중 발견·수정 6건(아래) |

## v1.17 (versionCode 18, 2026-12-19)

### 왜 바꿨나
성실님 요청 — 「검색 조건도 설정 안으로」.
- v1.16 메인에는 아직 기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격을 고르는 **검색 조건 카드**가 있어 화면이 길었습니다.
- v1.17 은 검색 조건 카드를 **⚙ → 🔎 검색 조건** 화면으로 옮기고, 메인에는 **현재 조건 1줄 요약**만 남겼습니다.

### 바뀐 것
1. **검색 조건을 ⚙ 설정 안으로** (`MainActivity.kt` · `activity_main.xml`)
   - 메인에서 검색 조건 카드(비교 기간 · 지역 · 평형/면적 · 급매 기준 % · 자동 스캔 간격)와 리스너·다이얼로그(`showRegionDialog` · `showManualIntervalDialog` 등)를 모두 뺐습니다.
   - 상단 상태 카드 맨 아래에 **조건 1줄 요약** `conditionSummary`(`maxLines=1`, 회색 칩 배경) — `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`. 문구는 shared 순수 함수 `ConditionSummary.line(...)` (`shared/.../ui/ConditionSummary.kt`). 시도는 서울 → 인천 → 경기 순, 지역이 없으면 `지역 없음`.
   - 메인 카드 세 개: **① 매물 찾기 시작/종료 + 지금 한 번 스캔 + 마지막 스캔 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보**.
   - 「매물 직접 비교」에서 지역이 비어 있으면 `⚙ → 🔎 검색 조건` 안내와 함께 검색 조건 화면을 엽니다.
2. **⚙ 드롭다운 팝업 4줄** (`popup_settings_menu.xml`) — **🔎 검색 조건** (`menuConditions` → `PANEL_CONDITIONS`) · **🔑 API 입력** · **🔄 펌업 (업데이트)** · **☕ 후원하기**
3. **🔎 검색 조건 화면** (`activity_settings.xml` `panelConditions` · `SettingsActivity.kt` `PANEL_CONDITIONS = "conditions"`, `title_conditions`)
   - 실거래가 비교 기간(6/9/12개월 · 기간 안내줄) · 지역(서울/인천/경기 칩 + `구·시 자세히 선택` · 선택 요약) · 평형/면적(전체/20평대/30평대/40평+) · 급매 기준 %(3/5/7/10%) · 자동 스캔 간격(하루/일주일/수동입력 1~365일/끄기 · 안내줄) · 25% 이상 낙폭 제외 안내. 네 패널 중 고른 하나만 보입니다.
4. **돌아오면 즉시 반영** (`MainActivity.onResume` · `Prefs.lastScheduledIntervalDays` = `last_scheduled_interval_days`)
   - `loadSettings()` 로 1줄 요약을 다시 그리고, `prefs.lastScheduledIntervalDays != prefs.intervalDays` 이면 `DealMonitorService.rescheduleInterval(this)` 로 다음 스캔 예약을 새 간격에 맞춘 뒤 반영값을 저장합니다(한 번만 재예약 · 앱을 다시 열어도 이어짐).
5. **버전** — 폰 `versionCode 18 / versionName 1.17` (기존 debug 서명 키 유지), `glasses/build.gradle.kts` 도 18 / 1.17 로 맞춤. v1.15/v1.16 안전장치(폰 단독 · `dataSync` · WorkManager · `onTimeout` · `ForegroundPolicy` · `CrashRecorder`) 그대로.

### 검증
- 전체 테스트 **437개** 통과 (shared 267 · phone 151 · glasses 19), 실패 0 — 신규·갱신 27개
  - `V117SettingsConditionsUiTest` 21 (v1.16 `V116PhoneOnlyUiTest` 갱신): 메인 카드 3개뿐 · 검색 조건 입력칸 26개가 메인에서 모두 빠짐 · `conditionSummary` 위치와 `maxLines=1` · `ConditionSummary.line` 사용 · `onResume` 의 요약 재표시와 `rescheduleInterval` 재동기화 · `Prefs.lastScheduledIntervalDays` · ⚙ 팝업 4줄 · 4패널 전환 · `panelConditions` 의 다섯 조건 입력칸과 `SettingsActivity` 저장 로직 · v1.15/v1.16 안전장치 · 버전 1.17/18
  - `ConditionSummaryTest` 6: `조건: 1년 · 서울/인천 25곳 · 30평대 · 5% · 1일 간격`, 시도 순서, 지역 없음, 조각별 문구, 항상 5조각
  - `V116ReleaseLiveTest` → `V117ReleaseLiveTest` (versionCode 18 · 1.17 · 폰 APK + sha256.txt, 안경 APK 없음)
- 폰 APK `aapt2 dump badging` → `versionCode='18' versionName='1.17'`, debug 인증서 `SHA-256 e1044484…8462` (v1.16 과 같은 키)
- 폰 APK 7,527,952B · SHA-256 `a7ee36b75ebfff15f170aaf1d02740d880c342e98aacd007ae8e7ff518ea0213`, 원격 재다운로드 `sha256sum -c sha256.txt` → OK

### 미리보기
- `screenshots/preview_phone_v1_17_main.png` — 새 메인(① 매물 찾기 + 조건 1줄 요약 ② 고급 검색 · 매물 직접 비교 ③ 급매 후보)
- `screenshots/preview_phone_v1_17_settings.png` — 왼쪽 ⚙ 드롭다운 4줄, 오른쪽 🔎 검색 조건 화면
- `screenshots/preview_phone_v1.png` — 새 메인(`preview_phone_v1_17_main.png`) 사본

## v1.16 (versionCode 17, 2026-12-19)

### 왜 바꿨나
성실님 피드백 — 「메인 화면이 복잡하다 · ⚙ 설정에 입력칸이 한꺼번에 길게 펼쳐져 있다 · 안경은 이제 안 쓴다」.
- v1.15 메인에는 안경 연결·음성 제어 카드와 API 키·직접 비교·업데이트·후원까지 모두 있어 세로로 길었습니다.
- v1.16 은 **폰 단독 앱**으로 정리하고, 메인은 ① 검색 ② 조건 ③ 고급 검색·매물 직접 비교 ④ 결과만 남겼습니다.
- ⚙ 를 누르면 별도 화면이 아니라 **메인 우측 상단 ⚙ 바로 아래에 둥근 흰색 드롭다운 팝업 3줄**(🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)이 뜨고, 고른 항목의 화면이 바로 열립니다. (성실님이 보낸 카카오톡 설정 메뉴 사진과 같은 모양)

### 바뀐 것
1. **폰 단독 앱 — 안경 연결·음성 제어·안경 펌업 제거**
   - 삭제: `GlassesLink.kt`, `VoiceController.kt` (블루투스 SPP 서버·음성 인식·안경 APK 전송)
   - `AndroidManifest.xml`: `BLUETOOTH*` · `RECORD_AUDIO` · `MODIFY_AUDIO_SETTINGS` · `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 삭제. 서비스는 `dataSync` 타입 하나만 남김(WorkManager 승격 서비스 `dataSync` 유지). 남은 권한: INTERNET · ACCESS_NETWORK_STATE · FOREGROUND_SERVICE · FOREGROUND_SERVICE_DATA_SYNC · POST_NOTIFICATIONS · WAKE_LOCK · REQUEST_INSTALL_PACKAGES · RECEIVE_BOOT_COMPLETED
   - `DealMonitorService.kt`: 안경 연결·음성·안경 펌업 분기를 걷어내 642줄 감소. v1.15 의 `onTimeout` 안전 정리 · `START_NOT_STICKY` · FGS 시작 예외 방어 · 크래시 기록은 그대로 유지
   - 알림 카드의 「이 후보를 안경으로 보내기」 버튼 삭제 (`item_deal_card.xml`)
   - 상태줄: `매물 찾기 꺼짐` / `매물 찾는 중 · 1일 간격` (안경 상태 없음, `MonitorState.scanStatusLine`)
   - 「테스트용 가상 급매 알림」은 안경 대신 **폰 결과 목록에 가상 급매 카드 1장**을 넣습니다
2. **심플해진 메인 화면 — 고급 검색 · 매물 직접 비교는 메인으로** (`MainActivity.kt` · `activity_main.xml`)
   - ① **매물 찾기 시작/종료** · **지금 한 번 스캔** · 마지막 스캔 줄
   - ② **검색 조건** — 실거래가 비교 기간(6/9/12개월) · 지역(서울/인천/경기 + 구·시 자세히) · 평형/면적 · 급매 기준 % · 자동 스캔 간격. 칩 높이 36dp → 32dp
   - ③ **고급 검색 · 매물 직접 비교** (메인으로 복귀) — `실거래 급락도 함께 보기 (고급 · 기본 꺼짐)` 스위치, `매물 직접 비교`(단지명 · 전용면적(㎡) · 매물 호가(만원) → 「실거래가와 비교」, 결과를 급매 후보에 추가), 「테스트 알림」 버튼
   - ④ **급매 후보** 목록 + 빈 상태 안내
3. **⚙ 드롭다운 팝업 메뉴 3줄 → 각 화면이 바로** (`MainActivity.showSettingsPopup()` · `popup_settings_menu.xml` · `bg_popup_menu.xml`)
   - ⚙ 버튼을 누르면 그 바로 아래에 **둥근 흰색 `PopupWindow`**(모서리 16dp, elevation 12dp, 바깥 터치·뒤로가기로 닫힘)가 뜹니다. 3줄만: **🔑 API 입력** / **🔄 펌업 (업데이트)** / **☕ 후원하기**
   - 각 줄을 누르면 `SettingsActivity` 가 패널 이름(`PANEL_API` · `PANEL_UPDATE` · `PANEL_SUPPORT`)을 받아 해당 화면 하나만 엽니다.
     - **🔑 API 입력** — data.go.kr 서비스키(필수) · 네이버 Client ID/Secret(선택) · 카카오 REST API 키(무료) + 「키 저장」 + 저장 상태 · 카카오 키 안내. 키는 이 휴대폰 `SharedPreferences` 에만 저장
     - **🔄 펌업 (앱 업데이트)** — 현재 버전 `v1.16 (versionCode 17)` · 최신 버전 확인 · 앱 펌업 버튼 · sha256.txt 와 내려받은 APK 해시가 같을 때만 설치 안내
     - **☕ 후원하기** — 「카카오페이 후원 QR 열기」 버튼 + 법적 고지·데이터 출처 안내
   - 새 버전 배너·「API 키가 필요합니다」 안내 창도 해당 화면(펌업 / API 입력)을 바로 엽니다. v1.15 의 안경 자동 펌업·안경 버전 표시는 삭제(폰 앱 자체 업데이트만)
4. **버전** — 폰 앱 `versionCode 17 / versionName 1.16` (`com.balni.aptdeal.phone`, 기존 debug 서명 키 유지). 안경 앱은 v1.15(`versionCode 16`)에서 멈춤 — 이 릴리스 자산은 폰 APK 와 sha256.txt 두 개

### 검증
- 전체 테스트 **426개** 통과 (shared 261 · phone 146 · glasses 19), 실패 0 — 신규·갱신 16개 (`V116PhoneOnlyUiTest`)
  - 블루투스·마이크·connectedDevice 권한 삭제, `dataSync` 타입만, `GlassesLink`·`VoiceController` 삭제, 안경 관련 레이아웃·문구 제거, 메인 화면 구성(검색·조건·고급 검색·직접 비교·결과), API 키·업데이트·후원이 메인에 없음, ⚙ 드롭다운 팝업 3줄(`PopupWindow`·`showAsDropDown(btnSettings`·둥근 흰색 배경), 세 패널(`PANEL_API`/`PANEL_UPDATE`/`PANEL_SUPPORT`) 각각의 화면 내용, 버전 1.16/17, 상태줄, 테스트 알림
  - `V115ReleaseLiveTest` → `V116ReleaseLiveTest` (versionCode 17 · 1.16 · 폰 APK + sha256.txt, 안경 APK 없음)
- 폰 APK `aapt2 dump badging` → `versionCode='17' versionName='1.16'`, debug 인증서 `SHA-256 e1044484…8462` (v1.15 와 같은 키)
- 원격 재다운로드 `sha256sum -c sha256.txt` → OK

### 미리보기
- `screenshots/preview_phone_v1_16_main.png` — 새 메인 화면(① 매물 찾기 ② 검색 조건 ③ 고급 검색 · 매물 직접 비교 ④ 급매 후보)
- `screenshots/preview_phone_v1_16_settings.png` — ⚙ 를 누르면 메인 상단 우측에 뜨는 둥근 흰색 드롭다운 팝업 3줄(🔑 API 입력 · 🔄 펌업 (업데이트) · ☕ 후원하기)
- `screenshots/preview_phone_v1.png` — 새 메인(`preview_phone_v1_16_main.png`) 사본

## v1.15 (versionCode 16, 2026-12-19)

### 왜 고쳤나
성실님 제보 — 「앱실행 시간경과후 꺼져」.

원인은 Android 15(API 35)+ 의 `dataSync` 포그라운드 서비스 시간 제한이었습니다.
- 폰 앱은 `targetSdk 36`, `DealMonitorService` 는 `android:foregroundServiceType="dataSync"` 전경 서비스.
- Android 15+ 에서 `dataSync` 전경 서비스는 24시간 동안 최대 **6시간**만 허용됩니다. 한도를 넘기면 시스템이 `Service.onTimeout(startId, fgsType)` 을 부르고, 곧바로 멈추지 않으면 `RemoteServiceException: Foreground service of type dataSync timed out` 으로 앱이 강제 종료됩니다.
- 그런데 v1.14 까지 `DealMonitorService` 는 「매물 찾기」가 켜져 있으면 `START_STICKY` + 15초 티커(`Handler.postDelayed`)로 **하루 종일** `dataSync` 전경을 붙잡고 있었고, `onTimeout` 오버라이드가 없어 6시간이 지나면 크래시했습니다.

### 바뀐 것
1. **`Service.onTimeout` 오버라이드 — 크래시 대신 안전 종료 (`DealMonitorService.kt` · `ForegroundPolicy.kt`)**
   - `onTimeout(startId: Int, fgsType: Int)`(API 35+) 와 `onTimeout(startId: Int)`(API 34) 를 오버라이드했습니다.
   - 타임아웃이 오면 진행 중인 스캔·펌업·음성·SPP 연결을 정리하고, `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()` 로 즉시 내려갑니다.
   - 주기 스캔(`scanActive`)이 켜져 있었다면 다음 스캔을 **WorkManager** 로 다시 예약합니다 (`ForegroundPolicy.onSystemTimeout` · `ScanSchedule.nextScanDelayMs`: 마지막 스캔 + 간격 − 지금, 이미 지났으면 10초 뒤).
2. **`dataSync` 상시 점유 해소 — 주기 스캔을 WorkManager 로 이관 (`ScanScheduler.kt` · `DealScanWorker.kt` · `ScanRunner.kt` · `ScanNotifications.kt`)**
   - `androidx.work:work-runtime-ktx:2.10.5` 추가. 「매물 찾기 시작」은 서비스를 깨우지 않고 **3초 뒤 첫 스캔 OneTimeWorkRequest** 만 예약합니다. 스캔이 끝나면 다음 간격(하루·N일) 뒤의 작업을 다시 예약합니다(체인).
   - 스캔 작업(`DealScanWorker`)은 스캔하는 동안에만 잠깐 `dataSync` 포그라운드로 승격하고(알림 4102), 끝나면 WorkManager 가 알림을 내립니다. **대기 중에는 포그라운드를 전혀 잡지 않습니다.**
   - 「매물 찾기」 켜짐 상태는 `Prefs.scanActive` 에 저장 — 프로세스가 죽거나 재부팅해도 WorkManager 예약과 함께 유지됩니다.
   - 스캔 실행·결과 저장은 `ScanRunner` 로 뺐습니다 — 「지금 한 번 스캔」·음성 명령(서비스)과 예약 스캔(WorkManager)이 같은 검증·저장·중복 알림 방지 규칙을 씁니다.
   - 안경 연결 서비스가 살아 있고 안경이 붙어 있으면 예약 스캔 결과를 그 서비스의 SPP 로 보냅니다 (`DealMonitorService.deliverAlertsFromWorker`).
3. **포그라운드 타입 분리 — 안경 연결은 `connectedDevice` (`AndroidManifest.xml` · `DealMonitorService.ensureForeground`)**
   - `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 추가, 서비스 선언을 `android:foregroundServiceType="connectedDevice|dataSync"` 로.
   - 안경 연결(블루투스 SPP 서버)은 시간 제한이 없는 **connectedDevice** 타입으로 유지하고, `BLUETOOTH_CONNECT` 권한이 있을 때만 시작합니다(없으면 안내 후 시작하지 않음).
   - `ServiceCompat.startForeground(service, id, notification, type)` 로 타입을 지정하고, 실제 스캔·업데이트·음성·테스트 알림 같은 작업 중에만 `dataSync` 를 잠깐 얹었다가 끝나면 내립니다(`ForegroundPolicy.decide`).
   - WorkManager 의 `SystemForegroundService` 에도 `foregroundServiceType="dataSync"` 를 병합해 Android 14+ 에서 승격이 되게 했습니다.
4. **FGS 시작 예외 방어 (`DealMonitorService.kt`)**
   - `ensureForeground()` 가 `ForegroundServiceStartNotAllowedException`(API 31+) · `SecurityException` · `IllegalStateException` 을 잡아 앱이 죽지 않게 했습니다. connectedDevice 권한 문제(SecurityException)면 `dataSync` 만 남겨 한 번 다시 시도하고, 그래도 안 되면 `stopUnstartable()` 로 서비스를 안전하게 정리합니다.
   - 서비스 반환값을 `START_STICKY` → **`START_NOT_STICKY`** 로 바꾸고, 빈 인텐트(`intent == null`) 재시작이 와도 백그라운드에서 `startForeground` 를 시도하지 않고 정리만 합니다.
   - `scanNow` · `sendTestAlert` · `pushAlert` · `checkUpdate` · `updateGlasses` · `startVoice` · `connectGlasses` 는 `startForegroundish`(try/catch), `stopGlasses` · `stopScan` · `cancelVoice` · `syncSettings` 는 `startServiceSafely`(try/catch) 로 시작합니다. 실패하면 `Prefs.lastServiceNote` 에 기록합니다.
5. **예상치 못한 크래시 기록 (`AptDealApp.kt` · `CrashRecorder.kt` · `Prefs.kt`)**
   - `Application` 클래스(`AptDealApp`)의 기본 예외 처리기가 마지막 예외를 한 줄 요약(`MM-dd HH:mm · 스레드 · 예외클래스: 메시지` + 상위 6프레임 + 원인)으로 만들어 `Prefs.recordCrash` 로 **commit** 저장하고, 원래 처리기로 다시 넘깁니다.
   - 다음 `MainActivity` 실행 때 「지난 실행에서 앱이 비정상 종료되었습니다」 다이얼로그로 원인 요약을 한 번 보여 줍니다.
6. **버전**
   - 폰·안경 앱 둘 다 `versionCode 16 / versionName 1.15`.

### 검증
- 전체 테스트 **410개** 통과 (shared 261 · phone 130 · glasses 19), 실패 0 — 신규 19개
  - `V115ForegroundTimeoutTest` 19: connectedDevice/dataSync 타입 정책, BLUETOOTH_CONNECT 없음, SecurityException 폴백, ForegroundServiceStartNotAllowedException·IllegalStateException 시 재시도 없이 안전 종료, `foregroundNeeded`(스캔 대기 중 포그라운드 없음), `onTimeout` 정리·재예약 지연(19시간·10초), 수동/꺼짐, `nextScanDelayMs`, WorkManager 스캔 체인 7일 시뮬레이션(8회), 6시간 타임아웃 중간 발생 시 일정 유지, 7일간 dataSync 점유 2분/일(<6시간), 크래시 요약, `mergeAlerts`, 실패 시 재시도 루프 방지(`delayAfterRun`)
  - `V114ReleaseLiveTest` → `V115ReleaseLiveTest`(versionCode 16 · 1.15)
- 폰·안경 APK `aapt2 dump badging` → 둘 다 `versionCode='16' versionName='1.15'`, 같은 debug 인증서
- 폰 APK 매니페스트: `DealMonitorService foregroundServiceType=0x11`(connectedDevice|dataSync), `SystemForegroundService=0x1`(dataSync), `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 포함, dex 에 `ForegroundPolicy`·`DealScanWorker`·`ScanScheduler`·`AptDealApp` 포함
- 원격 재다운로드 `sha256sum -c sha256.txt` → 두 APK 모두 OK

### 미리보기
- `screenshots/preview_phone_v1_15.png` — v1.14 카드 내용 + `v1.15 시간 경과 후 꺼짐(비정상종료) 수정` 안내 카드(안경 연결 타입 connectedDevice · dataSync 잔여 점유 · onTimeout 안전 정리 · 주기 스캔 WorkManager · 포그라운드 시작 방어 · BLUETOOTH_CONNECT · 크래시 기록)

## v1.14 (versionCode 15, 2026-12-18)

### 왜 고쳤나
성실님 제보 — 「부동산앱 매물검색시 블로그 등 부동산 동향으로 두리뭉실 6억대 이런글은 제외해」.
실제 오탐 스크린샷: `이지영공인중개사사무소`의
「삼송동부동산, 2026년 12월 분양권·아파트 매매·전월세 시장 동향」(2026.12.03) —
제목엔 `매매·전월세 시장 동향`, 본문엔 `6억대`·`6억원대`·`6억 초중반`·`6억 5천대`·`6~7억`·`최근 실거래 자료`가 적혀 있었습니다.

원인은 두 가지였습니다.
1. `시장 동향`·`전월세 시장`·`시황` 같은 브리핑 표현이 `HISTORY_WORDS`·`STRICT_WORDS`에 없어, **공인중개사 상호만 확인되면** 동향 글이 단일 매물 글처럼 통과했습니다.
2. `NaverBlogParser.priceSpans`가 `6억대`·`6억원대`·`6억 초중반`·`6~7억`에서도 `6억` 또는 `7억`만 떼어내 **단일 호가로 파싱**했습니다.

### 바뀐 것
1. **시장 동향·시황 브리핑 글 차단 (`AgencyListingFilter.kt`)**
   - `HISTORY_WORDS`에 `시장 동향`, `시장동향`, `부동산 동향`, `부동산동향`, `거래 동향`, `거래동향`, `매매 동향`, `전월세 동향`, `전월세 시장`, `전월세시장`, `아파트 동향`, `시장 흐름`, `시장흐름`, `월간 동향`, `월간동향`, `주간 동향`, `주간동향`, `최근 실거래 자료`, `최근실거래자료`, `시장 브리핑`, `부동산 브리핑`, `시황`, `동향`을 추가했습니다.
   - `STRICT_WORDS`에도 같은 동향·시황·브리핑 표현(`브리핑` 포함)을 추가했습니다.
   - `checkSingleSalePost`·`verifyPrice`는 작성 중개소가 있어도 이 표현이 하나라도 있으면 `Reason.HISTORY`로 즉시 제외합니다.
   - `Reason.VAGUE_PRICE = "가격대·범위 표현(6억대·6억 초중반·6~7억 등)은 호가로 보지 않음"`을 추가했습니다. 가격대·범위 표현만 있고 확정 호가가 없는 글은 `checkSingleSalePost`에서 탈락하고, `verifyPrice`에 그 금액을 호가로 넣으면 `Reason.VAGUE_PRICE`로 거부합니다.
2. **두리뭉실한 가격대·범위 표현은 파싱 단계에서 차단 (`NaverBlogParser.kt`)**
   - `priceSpans`가 금액 뒤에 `대`·`원대`·`초반`·`중반`·`후반`·`초중반`이 붙거나(`6억대`, `6억원대`, `6억 5천대`, `6억 초반`, `6억 중반`, `6억 후반`, `6억 초중반`, `6억대 초반`, `6,000만원대`), `~`·`-` 로 두 금액을 이은 범위(`6억~7억`, `6~7억`, `6억-7억`)는 호가에서 제외합니다.
   - 제외한 금액은 `vaguePriceSpans`로 따로 돌려줍니다. `6억 5,000만원`, `6억 5천만원`, `7.2억`, `8억 5,000만원` 같은 확정 호가는 그대로 파싱되고, `6억 대비`·`6억 대출`(`대`로 시작하는 다른 낱말)은 가격대로 오차단하지 않습니다.
3. **캐시 형식 7 → 8 (`AlertCachePolicy.kt`)**
   - `FORMAT_TREND_AND_PRICE_BAND = 8`, `FORMAT_CURRENT = 8`. 업데이트 후 첫 실행 때 v1.13 이하 캐시에 남은 시장 동향·가격대 오탐 카드를 자동으로 정리합니다. `PURGE_NOTICE`에도 시장 동향·가격대 문구를 반영했습니다.
4. **테스트·시뮬레이션·예상화면**
   - `V114MarketTrendFilterTest` 8 · `V114TrendScanTest` 4 · `V114StressSimulationTest` 1(60회) — 스크린샷 원문 사례와 `6억대`·`6억원대`·`6억 5천대`·`6억 초반/중반/후반/초중반`·`6억대 초반`·`6억~7억`·`6~7억`을 단위 테스트·스캔 시나리오·60회 스트레스에 넣어 전수 통과. 전체 **391개** 통과(shared 261 · phone 111 · glasses 19).
   - `screenshots/preview_phone_v1_14.png`(+`screenshots/preview_phone_v1.png`) — `호반써밋1차` `7억 2,000만원`(16.3% 낮음) 카드 + `v1.14 시장 동향·6억대 가격대 글 차단` 안내 카드.

## v1.13 (versionCode 14, 2026-12-18)

### 왜 고쳤나
실제 카카오 블로그 검색(`dapi.kakao.com/v2/search/blog`)으로 `송도더샵센트럴파크 급매`·`청라자이 급매`·`검단 호반써밋 급매`를 조회해 보니
- 상위 10개에 경매·시세 뉴스·재테크 글이 많아 실제 중개소 매물이 밀려났고,
- 실제 중개소 글(`♣호반 다드림부동산`: `검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!`)도 `34A`(평 생략)·`7.2억`(소수점 억) 표기 때문에 놓치기 쉬웠으며,
- `지금 한 번 스캔`을 누를 때 `키 저장`을 안 누르면 입력칸 키가 저장되지 않았고, 검색 키가 있어도 `DealCardTexts`에 `호가·후기 키가 없어…` 문구가 뜨는 문제가 있었습니다.

성실님 지시로 방향을 잡았습니다 — 「네이버블로그만 제한하지말고 구글·당근 등 다른 온라인 플랫폼 게시글도 검색해서 찾아」 · 「당근부동산 게시글등도 찾구」 · 「개인 직거래 제한도 두지마」. **네이버 블로그 전용 도메인 필터는 넣지 않았습니다.**

### 바뀐 것
1. **온라인 플랫폼을 가리지 않는 검색** — `AgencyListingFilter` / `DealScanner`에서 출처 도메인을 제한하지 않고 네이버 블로그·티스토리·카카오/다음 카페·중개소 홈페이지·블로그스팟·당근부동산(`daangn.com`) 등 공개 플랫폼 글을 모두 후보로 봅니다.
2. **검색어 개선 (`DealScanner`)** — 기본 `quoteQuery`를 `법정동 단지명 급매` → **`법정동 단지명 급매 부동산`**, 보조 `agencyQuery`는 **`법정동 단지명 매매 공인중개사`**. 블로그 검색에서 단일 매물 글이 없으면 **카카오 웹 문서 검색(`BlogSource.web` · `ApiKakaoBlogSource.web`)** 으로 한 번 더 찾아 티스토리·카페·중개소 홈페이지·당근부동산 글을 보완합니다.
3. **중개소 + 당근부동산 + 개인 직거래 허용 (정확도는 유지)**
   - `ㅇㅇ부동산`·`공인중개사사무소`·`중개법인` 상호가 확인되면 중개소 글(기존 v1.12 검증 유지: 과거 실거래가·시세표·총정리·모음·TOP·경매·공매·재테크 글 차단, 다른 단지·매매 호가 2건 이상 차단, 10% 이상·`급매`/`급급매` 키워드는 2차 정밀 검증).
   - 상호가 없어도 **당근부동산(`daangn.com`·`당근부동산` 표기)** 이거나 **명확한 단일 매매/직거래 글**(단지명 + 평형/층/동 + 매매 호가 1건 + `매매`·`급매`·`직거래` 의사, `시세`·분석·경매·뉴스·재테크 낱말 없음)이면 통과합니다. 비중개소 글은 할인율과 무관하게 정밀 검증을 받습니다.
   - `당근`·`당근부동산` 자체는 플랫폼 표기로 보고 중개소 상호로 치지 않지만, 함께 `다드림부동산` 같은 상호가 있으면 중개소로 판정합니다. 개인 시세·경매·재테크·모음 글은 여전히 탈락합니다.
   - 결과줄 필터 통계: `단일 매물 글 아님 N건 제외 · 실거래·급매 모음 글 N건 제외 · 10% 이상·급매 키워드 정밀검증 N건 제외`, 후보 없을 때 `공인중개사·직거래 단일 매매 글이 없습니다`.
4. **`34A`·`84A`·`110A/84㎡` 타입 표기 + `7.2억` 소수점 억 파싱** — `NaverBlogParser.mentionsArea`/`mentionsAnyArea`/`areaTypeNumbers`/`hasAreaTypeNotation`이 `평`·`㎡` 글자가 없는 타입 표기를 해당 평형/면적으로 인식하고, `priceSpans`가 `7.2억`·`6.7억`을 각각 720,000,000원·670,000,000원으로 한 금액으로 읽습니다(`2억`으로 잘못 잡던 문제 수정). `AgencyListingFilter.hasAreaBefore`·`hasUnitSignal`·`priceRole`·`PRICE_TOKEN`도 타입 표기·소수점 억을 반영합니다.
5. **스캔 시 입력칸 API 키 자동 저장** — `MainActivity`의 `btnScanNow`(`지금 한 번 스캔`)·`btnToggle`(`매물 찾기 시작`) 클릭 시 `saveKeys(showToast=false)`로 `inputDataKey`·`inputNaverId`·`inputNaverSecret`·`inputKakaoKey`를 먼저 조용히 저장한 뒤 검증·스캔합니다.
6. **급락 카드 문구 정리** — `DealCardTexts.review(alert, hasQuoteKeys)`가 키가 있을 때는 `실거래 급락(참고용 · 과거 거래 기준) — 호가·후기는 급매 카드에서 확인`, 키가 정말 없을 때만 `호가·후기 키가 없어 실거래만으로 판정했습니다`를 씁니다.
7. **카드 출처줄의 직거래·당근부동산 표기** — `DealCandidate`/`DealAlert`에 `platform` 추가(안경 JSON `platform` 키 왕복). 중개소명이 있으면 `○○부동산 작성 · 출처 글 …`, 없으면 `당근부동산 · 출처 글 …` 또는 `직거래 · 출처 글 …`으로 표시합니다. `AlertCachePolicy`는 10% 이상이어도 `platform`(직거래·당근부동산)으로 검증된 카드를 통과시킵니다.

### 검증
- 전체 테스트 **378개** 통과(shared 253 · phone 106 · glasses 19), 실패 0 — 신규 21개
  - `V113ParsingTest` 12 · `V113OnlineScanTest` 8 · `V113StressSimulationTest` 1(60회)
- 실제 카카오 블로그 응답 모양(`♣호반 다드림부동산`, `검단 호반써밋1차 34A 정남향 인기동 7.2억 급매!`)을 그대로 넣어 스캔 → 카드 → 안경 JSON 왕복까지 확인
- 60회 무작위 스트레스: 중개소(네이버블로그·티스토리·카카오 카페·중개소 홈페이지)·당근부동산·개인 직거래 단일 매물 + 경매·시세·재테크·실거래가 정리·여러 단지 모음·급매 리스트 방해 글을 섞어, 후보 호가는 모두 실제 매물 값이고 출처 표시·안경 JSON 왕복 유지
- 폰·안경 APK `aapt2 dump badging` → 둘 다 `versionCode='14' versionName='1.13'`

## v1.12 (versionCode 13, 2026-12-18)

### 왜 고쳤나
성실님 지적 — 「부동산앱 매물결과를 블로그등에서 찾을때 **과거 실거래된 가격을 매물로 등록하는 문제점**이 있어.
이러한 글을 매물로 찾을때는 **하나의 아파트 매물만 매매한다는 글**위주로 찾고 **작성자가 ㅇㅇ부동산에서 작성한것만** 찾아.
그리고 **10% 이상 급매는 오류일 가능성이 커**.」 + 「**키워드 급매, 급급매**라는것도 필터링하고 이러한글은 조금 더 확인하면 좋을듯해」
(이어서 「낚시성 글일수도 있구, **오히려 실제 매물일수도 있어** — 작성자가 ㅇㅇ부동산·중개업인지, 매물 하나만 있는지 확인하면 되겠지」).

### 바뀐 것
1. `shared/parse/AgencyListingFilter.kt` 신규 — ① 작성자 중개소 판별 ② 과거 실거래·목록 글 차단
   ③ 다른 단지·매매가 2건 이상 나열 차단 ④ 금액 문맥 판정(매매·급매·호가 vs 실거래·시세·신고가·전세·대출)
2. `NaverBlogParser.priceSpans()` — 금액의 글자 위치까지 돌려줘 앞뒤 문맥을 본다(기존 `extractPrices` 동작 유지)
3. `DealScanner` — 1차 통과 뒤 **10% 이상 또는 `급매`/`급급매` 키워드 글은 2차 정밀 검증** 통과분만 후보로 채택,
   첫 검색에 중개소 글이 없으면 `법정동 단지명 매매 공인중개사`로 한 번 더 검색, 결과줄에 제외 내역 표시
4. `DealCandidate`/`DealAlert`에 `agency` 추가 + 안경 JSON `agency` 키 + 카드 출처줄 `대박부동산 작성 · 출처 글 …`
5. `AlertCachePolicy` 형식 7 — v1.11 이하 캐시 첫 실행 정리, 10% 이상인데 중개소가 없는 호가 카드는 화면에서 제외

### 검증
- 전체 테스트 357개 통과(shared 241 · phone 97 · glasses 19), 신규 30개(`V112AgencyFilterTest` 18 · `V112AgencyScanTest` 10 · `V112StressSimulationTest` 60회 · `V112ReleaseLiveTest` 1)
- 폰·안경 APK `aapt2 dump badging` → `versionCode='13' versionName='1.12'`

## v1.11 (versionCode 12, 2026-12-17)

### 왜 고쳤나
1. 카드의 **`네이버부동산`** 버튼이 `https://m.land.naver.com/search/result/<지역 단지명>` 로 열렸습니다. 이 주소는 더 이상 쓰지 않는 옛 경로여서, 지금은 `fin.land.naver.com` 으로 넘어가거나 "검색결과가 없습니다" 화면이 나왔습니다.
2. 실거래가 403 오류가 **`실거래가 API API 인증 실패(403)`** 처럼 `API` 가 두 번 겹쳐 나왔습니다.

### 1. 네이버부동산 링크 — 현재 정식 주소로
- `DealLinks.naverLand()` → **`https://fin.land.naver.com/search?q=<지역 단지명>`**
  (예: `https://fin.land.naver.com/search?q=인천 서해구 청라동 두산` — 공백은 `%20`)
- 검색어는 v1.6 그대로 **`지역 단지명`** 이고, 위치를 모르면 단지명만 씁니다.
- 2026-12 브라우저 확인: `fin.land.naver.com/search?q=역삼자이` → `단지 1개 · 아파트 역삼자이 서울시 강남구 역삼동` 정상 표시,
  `search?q=서울 강남구 역삼동 역삼자이`(지역+단지명 형식)도 단지 1개를 찾습니다.
- 참고: 옛 `m.land.naver.com/search/result/…` 는 **죽은 주소가 아니라 `fin` 으로 리다이렉트되는 별칭**이었습니다(같은 날 확인). 그래도 레거시 경로에 기대지 않도록 정식 주소로 바꿉니다.
- 네이버 지도·호갱노노·네이버 블로그 링크는 변경 없음.

### 2. 403 오류 문구
- 원인: `ApiClients.requestText(authLabel: String = "API")` 기본값 + `"${authLabel} API 인증 실패($code)"` 조합.
  실거래가(공공데이터포털) 호출은 `authLabel` 을 넘기지 않아 `API API …` 가 됐습니다.
- 기본값을 **`"실거래가"`** 로 바꾸고 문구를 **`quotaMessage()`** 로 분리했습니다.
  - `실거래가 API 인증 실패 또는 일일 트래픽 한도 초과(403) — 키·활용신청·일일 한도를 확인하세요`
  - `네이버 API …(403)`, `카카오 API …(401)` 도 같은 형식으로 겹침 없이 나옵니다.
- 403 은 키 오류와 하루 호출 한도 초과 둘 다에서 오므로 두 가지를 함께 안내합니다.

### 테스트·검증
- **전체 327개 테스트 통과** (shared 222 · phone 86 · glasses 19, 실패 0) — 신규 7개
  - `V111LinkQuotaTest` 6 — 카드 버튼 주소가 `fin` 인지·옛 경로 미포함, 위치 없을 때 단지명만, 403/401 문구에 `API` 1회만, 실거래가·네이버·카카오 문구 형식
  - `DealLinksTest` +1 — `fin.land.naver.com/search?q=` 로만 만들고 `m.land.naver.com`·`/search/result/`·`+` 를 쓰지 않음
  - `DealLinksTest`·`ProtocolTest`·`DirectDealScanSimulationTest` 의 옛 `m.land` 단언을 `fin` 으로 교체
- 60회 스트레스(`V110StressSimulationTest`, `V19StressSimulationTest`)·시뮬레이션 전수 포함 통과
- 폰·안경 release APK 를 `aapt2 dump badging` 으로 확인 → 두 APK 모두 `versionCode='12' versionName='1.11'`,
  서명은 v1.10 과 같은 debug 인증서(SHA-256 `e1044484…8462`), dex 문자열에 `fin.land.naver.com`·`일일 트래픽 한도 초과` 포함·`m.land.naver.com` 없음

## v1.10 (versionCode 11, 2026-12-17)

### 왜 고쳤나 — 성실님 지적
> 「이 매물은 어디서 찾은 거야? 네이버부동산·호갱노노에도 매물 없던데」
> (경기 광주시 매산동 오포대성 · 매물 2억원 · "빠르며 실거주·임대 모두에서 '체감 유동성'을 제공합니다" 카드)

세 가지가 원인이었습니다.
1. 카카오 블로그 검색이 `sort=accuracy`(정확도순)여서 오래된 글·일반 홍보글이 섞여 왔고, 작성일 30일 제한이 없었습니다.
2. `"체감 유동성"` 같은 칼럼·AI 홍보글 속 숫자 `"2억"`을 매물 호가로 읽었습니다.
3. 카드에 그 호가를 뽑은 원문 글 링크가 없어 출처를 확인할 수 없었습니다.

### 1. 검색은 최신순으로
- `ApiClients`: 네이버 블로그 `sort=sim` → **`sort=date`**, 카카오 블로그·웹 `sort=accuracy` → **`sort=recency`**.
  주소 생성은 `naverBlogUrl`·`kakaoBlogUrl`·`kakaoWebUrl` 로 분리해 테스트가 정렬값을 직접 확인합니다.

### 2. 최근 30일 실제 매물 글만 호가로
- `NaverBlogParser.MAX_POST_AGE_DAYS = 30`, `parsePostDate`·`isRecentPost` — 작성일이 없거나 30일을 넘긴 글, 미래 날짜 글은 호가 대상에서 뺍니다(경계: 30일 전 글까지 통과).
- `NaverBlogParser.isListingPost` — ① `체감 유동성`·`유동성`·`입지 분석`·`청약`·`분양가 상한제`·`전망`·`총정리`·`칼럼`·`시장 분석` 등이 있으면 매물 글이 아니고,
  ② `급매`·`매물`·`층`·`동`·`문의`·`연락`·`중개`·`공인중개`·`올수리`·`입주` 같은 구체 단서가 하나도 없으면 추상 문구뿐인 글로 봅니다(단, `34평 9억`처럼 평형+금액을 함께 적은 글은 실제 매물 글로 인정).
- `DealScanner`: `listingSnippets(최근 30일 + 매물 글)`만 호가를 뽑고, `priceSources` 로 **그 금액을 적은 글**까지 함께 받아 카드의 출처로 씁니다.

### 3. 카드에 출처 글 링크·작성일
- `DealAlert`·`DealCandidate` 에 `sourceUrl`, `sourceDate`(`YYYY.MM.DD`) 추가, `DealCodec` 은 `"src"` / `"srcDate"` 로 주고받습니다(안경 JSON 왕복에서도 유지).
- 폰 카드(`item_deal_card.xml`)에 **`출처 글 2026.12.10 작성`** 줄과 **`[출처 글]`** 버튼 — 누르면 원문 글로 바로 이동합니다(주소가 없으면 줄을 숨김).
- `AlertCachePolicy.FORMAT_CURRENT = FORMAT_SOURCE_LINK = 6` — v1.9 이하의 무출처 캐시를 첫 실행 때 통째로 비웁니다.

### 4. 검증
- 전체 테스트 **320개**(shared 221 · phone 80 · glasses 19) 통과, 실패 0 — 신규 `V110PostFilterTest`(9)·`V110QuoteSourceTest`(7)·`V110StressSimulationTest`(60회)
  - 30일 초과 글 제외, 작성일 없음·미래 날짜 제외, `"체감 유동성"` 2억 홍보글 제외, 최근 30일 실제 매물 통과
  - 홍보글·오래된 글이 섞여도 최저 호가는 매물 글에서만, `sourceUrl`/`sourceDate` JSON 왕복, 캐시 형식 6 정리, 검색 정렬 파라미터
  - 60회 무작위: 홍보 2억·오래된 3억·날짜 없는 8억이 호가로 새지 않고 모든 호가 후보에 출처가 붙음
- `:phone:assembleRelease`·`:glasses:assembleRelease` — `versionCode 11 / versionName 1.10`, v1.9 와 같은 debug 인증서(SHA-256 `e1044484…a8462`)
- 미리보기 `preview_phone_v1_10.png` (출처 줄·`[출처 글]` 버튼 포함)

## v1.9 (versionCode 10, 2026-12-17)

### 왜 고쳤나 — 성실님 지적
> 「부동산앱 아직도 실거래가 틀려. 너 자꾸 왜그래? 그리고 블로그등 게시글을 통해 실거래가 비교 급매를 찾아야지 급매물소개라고 말은 하면서 낮은 실거래가 소개는 뭐야.」

두 가지가 원인이었습니다.
1. 검색 키가 없으면 `DealDropDetector`(최근 3개월 최저 실거래 vs 직전 평균)를 자동으로 돌려 **이미 팔린 낮은 거래**를 급매물 카드로 띄웠습니다.
2. 실거래가 계산이 (a) 한 달 1,000건이 넘으면 뒤 페이지가 잘리고, (b) 상한 이상치를 안 걸러 기준가가 튀고,
   (c) 1층 거래 한 건이 기준가를 끌어내리고, (d) 59.84㎡·59.93㎡ 가 0.1㎡ 단위로 쪼개져 표본이 부족했습니다.

### 1. 낮은 실거래가를 급매물로 소개하는 기본 동작 제거
- `DealScanner`: 검색 키가 없으면 후보 0건 + `"블로그·웹 급매물 검색을 위해 카카오 REST API 키(무료)를 입력해 주세요"` 안내(`needsQuoteKey`).
- `includeTradeDrops = false` 기본값 — `DealDropDetector` 는 옵션을 켠 경우에만 `급락` 카드로 붙습니다.
- 폰 UI: 키 상태줄·카카오 키 안내 배너·「실거래 급락도 함께 보기(고급·기본 꺼짐)」 스위치, 키 없이 스캔 시 안내 창.
- `Prefs.includeTradeDrops`(기본 false), 캐시에서도 급락 카드는 옵션이 켜져야만 표시.

### 2. 실거래가 정확도
- `ApiClients.fetchRtmsMonth`: `totalCount` 를 보고 **최대 10페이지**(`MAX_RTMS_PAGES`)까지 이어 받기, 중간 실패 시 부분 반환. `MolitTradeClient.maxPages` 3 → 10.
- `DealAnalyzer.withoutAbnormalOutliers`: 하한 25% + **상한 40%** 양방향 제거(표본 2건 이하에서는 상한 규칙 미적용).
- `DealAnalyzer.benchmark`: **2층 이상 정상 거래 우선** + **최근 3개월 중위값**(±3% 안이면 실제 거래가, 벗어나면 중위값), 날짜는 마지막 정상 거래일.
- `AreaCalc.areaKey`: 0.1㎡ → **1㎡ 단위**(59.84·59.93 합산, 84·59 분리).
- `AlertCachePolicy.FORMAT_CURRENT = 5`: v1.8 이하 캐시 자동 정리.

### 3. 검증
- 전체 테스트 **303개**(shared 212 · phone 72 · glasses 19) 통과, 실패 0 — 신규 `V19AccuracyTest`·`RtmsPaginationTest`·`V19QuoteOnlyScanTest`·`V19StressSimulationTest`(60회)·`LiveRtmsApiTest`
- 실 API: 인천 서해구 2026-11 상세 API `totalCount=238` == 받은 238건(페이지 잘림 없음), 표본 `루원시티2차SKLeaders VIEW 84.96㎡ 10건 → 기준 5억 8,000만원 (2026-11-30)`
- `:phone:assembleRelease`·`:glasses:assembleRelease` — `versionCode 10 / versionName 1.9`, 같은 debug 인증서

## v1.8 (versionCode 9, 2026-12-17)

### 왜 고쳤나 — 성실님 지적
> 「너 실거래가 데이터 문제 있는거아냐? 가격이 안맞아」 / 「실거래가 40%급락이 말이되니」

낙폭 상한 40% 는 실제 아파트 급매 범위(3~25%)보다 너무 넓어서, 10억대 단지에 6억·5억대 호가가
「25~39% 급락」 카드로 그대로 올라왔습니다. 상한을 25% 로 낮춰 **25% 이상 낙폭은 호가·실거래 급락 모두에서 제외**합니다.

### 1. 비정상 이상치·낙폭 상한 40% → 25%
- **`DealAnalyzer.MAX_ABNORMAL_DROP_PCT = 25.0`** (기존 40.0) — 중위 거래가 대비 25% 이상 낮은 거래는
  호가 비교·실거래 급락·기준가에서 모두 빠집니다. 경계는 **24% 통과 / 25%·26%·39% 제외**입니다.
- **`DealAnalyzer.withoutAbnormalOutliers()`** — 금액이 중위가의 75% 이하(25% 이상 낙폭)면 제외하도록 `>` 비교로 변경.
- **`DealDropDetector.MAX_NORMAL_DROP_PCT`** — `DealAnalyzer.MAX_ABNORMAL_DROP_PCT` 별칭으로 25.0. 최근 거래에서도
  25% 이상 낙폭은 최저가로 고르지 않습니다.
- **`DealScanner` 호가 모드** — `isPlausibleAsking()` 이 기준가 대비 25% 이상 낮은 호가를 버리고, 후보 생성 뒤에도 `diffPct >= 25` 재확인.
- **`AlertCachePolicy`** — `FORMAT_CURRENT = FORMAT_DROP_CAP_25 = 4` 로 올려 v1.7 이하 캐시를 첫 실행 시 통째로 비웁니다
  (v1.7 이하 캐시에 남아 있던 25~39% 이상치 카드까지 정리). 캐시를 읽을 때도 `diffPct >= 25` 인 알림은 내보내지 않습니다.
- **UI** — 조건 설정의 「급매 기준」 아래에 「기준가 대비 25% 이상 낮은 거래·호가는 이상치(전세·오타·다른 단지)로 보고 제외합니다 · 실제 급매 3~24%만 알립니다」 안내줄 추가.

### 2. 테스트·예상화면
- `DirectDealFilterTest` — 39%/40%/41% 경계 테스트를 **24% 통과 / 25%·26%·39% 제외**로 교체, `이상치 경계` 테스트 추가.
- `DuplicateNameScanSimulationTest` — 38.5% 통과 테스트를 24%(7억 9,040만원 / 기준 10억 4,000만원) 통과로 교체,
  **25%·26%·39% 호가는 모두 제외** 스캔 테스트 추가.
- `AlertCachePolicyTest` — `FORMAT_CURRENT = 4` 고정, 25% 이상 낙폭 알림은 캐시에서도 차단.
- **전체 281개 통과** (shared 202 · phone 60 · glasses 19, 실패 0) — 신규 3개
- 예상화면 `preview_phone_v1_8.png` — `v1.8 비정상 급락 기준 25% 강화` 카드(24% 통과 · 25%/26%/39% 제외 · v1.7 캐시 자동 정리),
  조건 설정의 25% 안내줄, 하단 `v1.8 (versionCode 9)`.

## v1.7 (versionCode 8, 2026-12-17)

### 왜 고쳤나 — 성실님 신고
> 「넌 3억대 매물급매라는데 네이버부동산 접속해서 보면 10억대잖아. 오류수정해 펌업해」

같은 이름의 단지가 다른 동네에 있는데 한 단지로 합쳐져 있었고, 블로그 글의 **전세·대출 금액**을
매매 호가로 읽어 10억대 단지가 3억대 급매로 보였습니다.

### 1. 동명이인 단지 분리
- **묶음 키에 위치 포함** — `DealAnalyzer.groupKey()` 가 `시·구(regionName)|법정동(umdNm)|단지명|전용면적(0.1㎡)` 로 묶습니다.
  `group()`·`filterStats()` 가 같은 키를 써서, 기준가와 `이상치 N건 제외` 집계도 동네별로 따로 계산됩니다.
  (예: `인천 미추홀구 주안동 두산` 3억대와 `인천 서해구 청라동 두산` 10억대 → 2개 묶음 유지)
- **`DealScanner`** — 호가 후보와 급락 후보의 중복 판정 키(`takenKeys`·`distinctBy`)를 `위치|단지명|타입` 으로 바꿨습니다.
- **알림 id 에 위치 포함** — `DealCandidate.id` 가 위치를 포함합니다. 위치가 빠지면 다른 동네 동명 단지의
  같은 가격 후보가 같은 id 가 되어 알림 한 건이 사라지고, 캐시 병합에서도 덮어써집니다.
- **블로그 검색어에 법정동** — `법정동 단지명 급매`, `법정동 단지명 실거주 후기` (동을 모르면 예전처럼 단지명만).

### 1-1. 옛 캐시 한 번 비우기 (v1.7)
- 알림 id 에 위치가 들어가면서 v1.6 이하 캐시의 id 와 달라집니다. 그대로 두면 예전에 찾은 잘못된 카드(3억대 급매)가
  새 결과와 다른 id 로 나란히 남기 때문에, `AlertCachePolicy.FORMAT_SPLIT_BY_DONG(3)` 로 형식을 올렸습니다.
- v1.6 이하 캐시는 앱·서비스 시작 시 **한 번 비우고**, `지금 한 번 스캔` 으로 다시 찾도록 안내합니다.

### 2. 전세·보증금·대출 금액 오인 차단 + 호가 모드 이상치 차단
- **`NaverBlogParser.isNonSaleAmount()`** — 금액 **앞 15자**(괄호·쉼표·줄바꿈 뒤는 새 문맥)에서
  `전세·반전세·월세·보증금·보증·대출·융자·실투자·투자금·계약금·중도금·잔금·관리비·분양권프리미엄` 이
  매매 낱말(`매매가·매매·급매·시세·호가·매물·분양가`)보다 가까우면 그 금액을 호가에서 뺍니다.
  - `10억 매매 / 전세 3억 / 대출 2억` → `10억` 만
  - `매매 8억 5,000 (전세 4억)` → `8억 5,000` 만
  - `전세 4억 매매 8억` → `8억` (더 가까운 낱말이 `매매`)
  - `대출 2억 끼고 10억` → `10억` (낱말과 금액 사이에 다른 금액이 있으면 앞 금액의 낱말)
- **호가 모드 40% 이상 낙폭 차단** — `DealScanner.scan()` 이 기준가 대비 `MAX_ABNORMAL_DROP_PCT(40%)` 넘게 낮은 호가를
  먼저 버리고 남은 정상 호가로 최저가를 고릅니다. 후보 생성 뒤에도 `diffPct >= 40` 이면 한 번 더 제외합니다.
  10억 단지에 3억만 있으면 후보 없음, 같은 글에 9억(13.5%)이 있으면 9억으로 판정.

### 3. 테스트·예상화면
- `ComplexNameSplitTest` 6 · `PriceContextTest` 10 · `DuplicateNameScanSimulationTest` 7 — 총 23개 추가(278개 전부 통과).
- 예상화면 `preview_phone_v1_7.png` — `v1.7 동명이인 분리 · 전세 오인 차단` 카드(주안동 두산 알림 · 청라동 두산 알림 ·
  전세·대출 제외 · 3억 71% 제외), 하단 `v1.7 (versionCode 8)`.

## v1.6 (versionCode 7, 2026-12-17)

### 왜 고쳤나 — 성실님 폰 스크린샷에서 확인된 2가지
1. `두산 25평형(59.94㎡)` 최근 3개월 최저 실거래 **8,900만원**(직전 평균 9억 8,357만원 대비 **91% 낮음**),
   `공작아파트 20평형(50.02㎡)` **8,400만원**(6억 7,789만원 대비 **87.6% 낮음**) 이 1·2번으로 올라와
   진짜 5~15% 급매를 모두 묻어 버렸습니다. 공유지분·직거래·특수거래가 섞인 결과였습니다.
2. 카드 맨 위 `cardLocation` 위치 배지가 보이지 않았습니다. v1.4 이하에서 저장된 캐시에 `"loc"` 키가 없어
   디코드할 때 `location` 이 빈 문자열이 된 것이 원인이었습니다.

### 1. 직거래·특수거래·비정상 이상치 자동 제외
- **`dealingGbn`(거래유형) 파싱** — `RtmsXmlParser` 가 XML·JSON 모두에서 `중개거래`/`직거래` 를 읽어
  `TradeRecord.dealingGbn` 에 담고 `isDirectDeal` 로 노출합니다.
- **`DealAnalyzer.usable()`** — 해제 거래에 더해 **직거래**도 기준가 계산에서 뺍니다(친족·특수관계 거래가 대부분).
- **40% 이상 낙폭 이상치 제거** — `DealAnalyzer.withoutAbnormalOutliers()` 가 단지·타입 묶음의
  **중위 거래가 대비 40% 넘게 낮은 단일 이상치**를 빼고, 기준가(`benchmark`)·최근 거래 목록에도 적용됩니다.
  (직거래 표기가 없는 공유지분·경매성 거래까지 막는 방어선)
- **`DealDropDetector`** — 직전 평균 대비 **40% 이상 떨어진 거래는 후보에서 제외**하고,
  그런 거래가 최근 기간에 섞여 있으면 그 아래 정상 거래로 최저가를 다시 찾습니다.
- **결과줄 안내** — 폰 상태줄에 `직거래 3건·이상치 1건 제외` 처럼 뺀 건수를 표시합니다(안경 상태줄은 간결하게 유지).
- 실제 스크린샷 사례 고정: 두산 8,900만원(직거래)·공작아파트 8,400만원(중개거래, 87.6%)은 후보에서 사라지고
  같은 데이터의 청라자이 6억원(5.66%)만 남습니다. 39%는 통과, 40.0%·41%는 제외.

### 2. 시·구·동 표시 100% 보장 + 구버전 캐시 정리
- `DealScanner.scan()`·`compareManual()` 가 후보의 `location` 을 끝까지 채웁니다(스캔 → 카드 → SPP JSON → HUD → TTS).
- **`AlertCachePolicy`** — 캐시 형식 번호(`alert_cache_format`)를 저장하고,
  위치가 들어간 형식(v1.6)보다 낮은 캐시는 **앱·서비스 시작 시 통째로 비웁니다**(v1.4 이하의 위치 없는 카드,
  직거래로 만들어진 91%·87.6% 가짜 카드가 함께 사라짐). 다시 스캔하도록 안내 토스트를 띄웁니다.
- 읽을 때 **위치가 빈 알림은 화면으로 내보내지 않습니다** — 배지 없는 카드가 남지 않습니다.

### 3. 지역 + 단지명으로 검색 (성실님 지적)
- "위치, 지역이 떠야 네이버부동산, 호갱노노 검색시 매물검색이되지" — `두산`, `공작아파트` 처럼 전국에 같은 이름
  단지가 많은 경우 단지명만으로 검색하면 엉뚱한 지역이 열렸습니다.
- `DealLinks.query()` 가 **`지역 단지명`** 을 만들고 `naverLand`·`hogangnono`·`naverMap`·`naverBlog` 가 위치를 받습니다.
  예) `https://m.land.naver.com/search/result/인천 서해구 청라동 두산` · `.../search?q=인천 서해구 청라동 공작아파트`
  *(→ v1.11 에서 네이버부동산 주소는 `fin.land.naver.com/search?q=…` 로 바뀜)*
- 폰 카드의 `네이버부동산` / `호갱노노` / `평면도·후기` 버튼과 스캐너가 만드는 블로그 링크가 모두 위치를 포함합니다.
  위치를 모르면 예전처럼 단지명만 씁니다.

### 테스트·검증
- **전체 255개 테스트 통과** (shared 184 · phone 52 · glasses 19, 실패 0) — 신규 28개
  - `DirectDealFilterTest` 12 — `dealingGbn` XML·JSON 파싱, 직거래 제외, 두산·공작아파트 재현, 정상 5·12·25% 통과,
    39%/40.0%/41% 경계, 이상치 아래 정상 급락 대체, 기준가 방어, 표본 1·2건 처리, 필터 건수 문구
  - `DealLinksTest` 6 — `지역 단지명` 조합, 네이버부동산·호갱노노·블로그·지도 URL 인코딩(%20), 위치 없을 때 예전 동작
  - `AlertCachePolicyTest` 5 — 형식 낮은 캐시 비우기, v1.4 형식(`loc` 없음) 디코드 결과 차단, v1.6 캐시 유지, 안내 문구
  - `DirectDealScanSimulationTest` 5 — 스크린샷 데이터 그대로 스캔(두산·공작 사라지고 청라자이만), 위치 → 카드 → JSON → 검색 URL,
    전부 직거래일 때 빈 결과, 호가 모드 기준가 방어, 직접 비교 방어

## v1.5 (versionCode 6, 2026-12-17)

### 새 기능
- **찾은 매물이 어느 시·구·동인지 알려 줍니다** — 사용자 요청: "찾은매물 어느지역인지 무슨구인지 무슨동인지 알려줘야지"
  - **폰 급매 후보 카드**: 맨 윗줄에 `인천 서해구 청라동` 위치 배지 (단지명 위). 일반 급매 · 실거래 급락 · 매물 직접 비교 · 테스트 가상 알림 **4종 모두**.
  - **안경 HUD**: 제목 아래 `위치 인천 서해구 청라동` 줄 — **요약·상세 화면 모두**. 긴 지명(`경기 용인시 수지구 상현동`)은 말줄임 대신 글자 크기를 줄여 다 보여 줍니다(480×480 · 480×640 · 640×480 검증).
  - **안경 TTS**: `급매 알림. 인천 서해구 청라동. 청라자이. 59평형. 매물 6억원. 기준 실거래가 대비 5퍼센트 낮음.` (급락 모드는 `실거래 급락 알림`으로 시작)
- **위치 문자열 헬퍼 `DealLocation`**
  - 실거래 응답에는 법정동(`umdNm`)만 있고 시·구는 조회 지역에만 있으므로, `DealScanner` 가 월별 조회 때 지역 이름(`Region.fullName`)을 거래(`TradeRecord.regionName`)에 붙입니다(스캔·직접 비교 모두).
  - 중복 제거: `인천 서해구` + `서해구 청라동` → `인천 서해구 청라동`, 법정동이 구 이름뿐이면 시·구만.
  - 시·도 축약: `인천광역시 서해구` → `인천 서해구`, `경기도 용인시 수지구` → `경기 용인시 수지구`.
  - 동이 없으면 시·구만, 지역을 모르면 동만, 둘 다 모르면 위치줄을 숨깁니다.
- **SPP 호환**: 알림 JSON 에 `"loc"` 키 추가. 위치 키가 없는 예전 형식도 그대로 읽습니다.
- **폰 카드 문구를 `shared/ui/DealCardTexts` 로 분리** — 화면 없이 카드 내용을 검증할 수 있게 했습니다.

### 테스트·검증
- `DealLocationTest` 6 · `DealCardTextsTest` 4 · `ProtocolTest` +3 · `HudLayoutTest` +4 · 폰 시뮬레이션 +4 · 급락 시뮬레이션 +1 · 안경 왕복 +1 · E2E +1
- **전체 227개 테스트 통과** (shared 161 · phone 47 · glasses 19)
- 480×640 긴 지명(`경기 용인시 수지구 상현동`)에서 글자 겹침 0건, 위치줄이 화면·폭을 넘지 않음

## v1.4 (versionCode 5, 2026-12-17)

### 새 기능
- **자동 스캔 간격을 일(day) 단위로 바꿨습니다** — 사용자 요청: "부동산앱 검색기간을 시간단위는 너무 짧아. 하루, 일주일, 수동입력으로 변경. 수동입력 누르고 직접 기간 일수 입력가능하게."
  - 칩: `15분 · 30분 · 1시간 · 수동` → **`하루 · 일주일 · 수동입력 · 끄기`**
    - `하루` = 1일 = 1,440분 = 24시간
    - `일주일` = 7일 = 10,080분 = 168시간
    - `수동입력` = 1~365일 직접 입력 (칩 아래 안내줄 `현재 14일 간격 (336시간)`)
    - `끄기` = 0일 = 자동 스캔 안 함 (`지금 한 번 스캔` 만 사용)
  - **「자동 스캔 간격 직접 입력」 다이얼로그** — 숫자 입력칸, `1~365` 정수만 저장. 빈칸·`0`·음수·`365` 초과·소수·글자는 저장되지 않고 오류를 표시하며, `취소` 하면 이전 칩으로 돌아갑니다.
  - 스캔이 도는 중에 간격을 바꾸면 **다음 스캔 시각을 지금부터 새 간격으로 다시 잡습니다**(`ACTION_RESYNC_INTERVAL`).
- **저장 구조·마이그레이션** — `SharedPreferences` 키를 `interval_minutes`(분) → `interval_days`(일) 로 바꿨습니다.
  - 새 키가 없고 옛 키만 있으면 옛 15·30·60분은 **하루(1일)** 로 올리고, 옛 「수동」(0)은 `끄기` 로 유지한 뒤 옛 키를 지웁니다(두 번 변환 없음).
  - 새 설치 기본값은 **하루(1일)**, 안내줄에 `이전 15분 간격을 하루로 바꿨습니다` 를 한 번 보여 줍니다.
  - 저장값은 항상 `0` 또는 `1~365` 로 정규화합니다(음수·초과 방어).
- **알림의 「마지막 스캔」 표시** — 하루 이상 간격에서는 오늘이면 `HH:mm`, 다른 날이면 `MM-dd HH:mm` 로 보여 줍니다.
- **상태 문구 일관성** — 폰 상태줄 `매물 찾는 중 · 1일 간격` / `7일 간격` / `N일 간격` / `수동 스캔`, 안경 HUD 상태줄 `1일 스캔` / `7일 스캔` / `N일 스캔` / `수동 스캔`. 전경 알림 문구도 같은 규칙을 씁니다.

### 테스트·검증
- 일 단위 변환·경계값·직접 입력 검증·마이그레이션 8개(`ScanIntervalTest`)
- 15초 티커 가상 시계 스캔 스케줄 시뮬레이션 9개(`ScanScheduleSimulationTest`) — 하루/3일/7일/365일/끄기, 간격 변경 재계산, 스캔 지연 누적 없음
- HUD 480×640 `1일~365일 스캔` 상태줄 겹침 0건(`HudLayoutTest`)
- **전체 202개 테스트 통과** (shared 142 · phone 42 · glasses 18)

## v1.3 (versionCode 4, 2026-12-17)

### 새 기능
- **검색 키가 없어도 동작 — 실거래 급락 자동 탐지**
  - data.go.kr 실거래가 키 하나만 있으면 `지금 한 번 스캔`·주기 스캔이 그대로 돕니다.
  - 단지·타입(전용면적)별로 **최근 3개월 최저 실거래가**를 **그 이전 기간 평균**과 비교해, 설정 기준(3·5·7·10%) 이상 낮은 곳을 후보로 만듭니다(`DealDropDetector`).
  - 폰 카드: 배지 `실거래 급락 5.7%`, 금액 `최근 3개월 최저 실거래 6억원`, 비교줄 `2026.09.28 직전 평균 6억 3,200만원 대비 3,200만원(5.1%) 낮음`.
  - 안경 HUD: 제목 `[실거래 급락]`, `최근 3개월 최저 실거래` + 금액 박스, `직전 평균 … 대비 …낮음`, 후기 대신 최근 실거래 2건.
  - 네이버부동산·호갱노노는 단지명 **검색 링크만** 붙입니다(크롤링 없음).
- **카카오/다음 검색 API (선택)** — `developers.kakao.com` REST API 키를 넣으면 `dapi.kakao.com/v2/search/blog`(비면 `web`)로 급매 호가·실거주 후기를 읽습니다. 네이버 키가 없어도 호가 모드가 됩니다.
  - 폰 설정에 `카카오 REST API 키 (선택)` 입력칸, 키 상태줄에 `네이버 없음 · 카카오 저장됨 → 호가+실거래 급락` 처럼 현재 모드를 표시.
  - 네이버 키와 카카오 키가 모두 있으면 네이버를 먼저 씁니다.
- **인천 2026-07-01 행정체제 개편 반영**
  - 인천 지역 목록을 2군 9구로 교체: **제물포구(28125) · 영종구(28155) · 서해구(28275) · 검단구(28290)** + 미추홀·연수·남동·부평·계양·강화·옹진.
  - 폐지된 옛 코드(중구 28110, 동구 28140, **서구 28260**)는 저장된 선택값이어도 새 코드로 펼쳐 조회합니다(28260 → 서해구 + 검단구).
- **실거래가 API 자동 fallback** — `MolitTradeClient` 가 「아파트 매매 실거래가 상세 자료」가 0건·오류면 「아파트 매매 실거래가 자료」로 한 번 더 조회하고, 결과·이유를 상태줄에 남깁니다(일반 API 활용신청이 없으면 그 사실을 안내).

### 개발 중 발견·수정한 오류
1. **인천 서구 실거래가 0건의 원인은 데이터 공백이 아니라 행정개편** — 옛 28260 은 2022~2026년 전 구간 `totalCount=0`, 서해구 28275(294건)·검단구 28290(267건)에 데이터가 있었습니다. 지역 코드 매핑으로 해결.
2. **일반 실거래가 API 는 키 활용신청이 따로 필요** — 사용자 키로 호출하면 `SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30)`. fallback 실패를 조용히 0건으로 처리하지 않고 상태줄에 이유를 남기도록 수정.
3. **급락 후보가 호가 후보를 덮어쓰는 문제(시뮬레이션에서 발견)** — 키가 있을 때 급락 후보를 뒤에 붙이고 같은 단지·타입은 호가 후보를 남기도록 중복 제거.

### 검증
- 단위·통합 테스트 **185개 전부 통과**(`shared` 134 · `phone` 33 · `glasses` 18). v1.2 156개 + 29개.
- 새 테스트: `DealDropDetectorTest` 8, `KakaoSearchParserTest` 6, `MolitTradeClientTest` 8, `TradeOnlyScanSimulationTest` 4, `HudLayoutTest` +2(480×640 겹침 0건·급락 모드), `RegionCatalogTest` +2(개편 코드·별칭).
- `./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest :phone:assembleRelease :glasses:assembleRelease` 성공, 두 APK `versionCode 4 / versionName 1.3`.
- 실제 공공데이터(`TAGO_API_KEY`) 실측: 서해구 2025-08~11 **1,138건** 파싱, 옛 28260 → 새 코드 조회 확인, 일반 API code 30 안내 확인, 실데이터 급락 탐지 10건.
- **실기기 확인은 남아 있습니다** — SPP 연결, 안경 무선 펌업, SCO 마이크 음성 인식, 카카오 키로 실제 검색.

## v1.2 (versionCode 3, 2026-12-17)

### 새 기능
- **자동 업데이트 (폰)** — 앱 실행 시 백그라운드 + `업데이트 확인 · 자동 펌업` 버튼으로 GitHub Release `apk-latest` 확인 (공개 API, 토큰 없음).
  - 릴리스 노트의 `VERSION_CODE` / `VERSION_NAME` 을 읽어 비교하고 자산 `size`·`updated_at` 표시.
  - 상태줄 `최신 버전 사용 중 (v1.2)` / `새 버전 있음 (v1.3) → 지금 업데이트`, 새 버전일 때만 위쪽 얇은 배너.
  - 내려받은 폰 APK 는 릴리스 `sha256.txt` 와 SHA-256 이 **일치할 때만** 설치 화면을 엽니다(불일치 파일 삭제).
- **안경 자동 펌업 (폰 → 안경, 블루투스)** — `apk_start` / `apk_chunk` / `apk_end` 로 안경 앱 APK 를 3,072바이트 조각으로 전송.
  - 진행률 `안경 전송 중 45%...` 를 폰 알림·상태줄·안경 HUD 에 표시.
  - 안경은 접속 시 `version_info`(versionCode)를 보고하고, 받은 APK 의 크기·SHA-256 을 검증해 `apk_result` 로 회신한 뒤 설치 화면을 엽니다.
  - `연결 시 안경 자동 펌업` 체크(기본 켜짐) + `안경 자동 펌업` 버튼. 같은 버전은 성공 후 반복하지 않고, 버전을 보고하지 않는 v1.1 이하 안경은 한 번만 시도합니다.
- **안경 음성 제어** — 폰의 `안경 음성 제어` 스위치를 켜면 안경 한 번 탭이 음성 명령이 됩니다.
  - 폰이 블루투스 SCO 마이크(SCO 불가 시 폰 마이크, `RECORD_AUDIO`)로 한국어를 듣고 `voice_status` 로 결과를 안경에 표시합니다.
  - 명령: `다음`/`다음 매물` · `상세`/`자세히`/`후기` · `요약` · `스캔`/`새로고침`/`매물 찾기` · `매물 찾기 종료` · `연결 중지` · `종료` · `업데이트`/`펌업`
  - 안경 HUD: `듣는 중...` / 알아들음 / 실패 문구를 화면 아래 박스에 표시하고 TTS 확인. 바닥 안내줄이 `탭: 음성 명령 …` 으로 바뀝니다.
  - 폰 앱의 `🎤 음성 명령` 버튼으로 같은 명령을 폰에서도 실행합니다.
- **예상화면** — `tools/render_preview.py` 를 갱신해 `downloads/balni-apt-deal/preview_phone_v1_2.png` 재생성, 저장소 `screenshots/preview_phone_v1.png` 도 같은 이미지로 교체.

### 개발 중 발견·수정한 오류
1. **깨진 JSON 한 줄이 블루투스 연결을 끊음** — `MiniJson` 은 잘못된 입력에 예외를 던지므로, 블루투스로 들어온 잡음·깨진 줄 하나로 수신 루프가 종료될 수 있었습니다. `ReleaseManifest` 와 `DealCodec` 의 모든 디코더를 `runCatching` 으로 감싸 해당 줄만 버리도록 수정(시뮬레이션 테스트에서 발견).
2. **`VERSION_CODE` 가 없는 릴리스에서 새 버전으로 오인** — 릴리스 노트에 표식이 없으면 `versionCode = 0` 으로 두고 업데이트 판단을 하지 않도록 명시(엉뚱한 설치 방지).

### 검증
- 단위·통합 테스트 **156개 전부 통과**(`shared` 117, `phone` 21, `glasses` 18). v1.1 90개 + v1.2 66개.
  - 새 테스트: `ReleaseManifestTest` 7, `ApkTransferTest` 7, `UpdatePolicyTest` 11, `VoiceCommandTest` 12, `VoiceProtocolTest` 6, `EndToEndSimulationTest` 11, `GlassesRoundTripSimulationTest` 4, `HudStateTest` +6, `HudLayoutTest` +1, `ProtocolTest` 유지.
- `./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest :phone:assembleDebug :glasses:assembleDebug` 성공, 두 APK `versionCode 3 / versionName 1.2`.
- **실기기 확인은 남아 있습니다** — SPP 연결, 안경 무선 펌업 전송 시간·설치 화면, SCO 마이크 음성 인식.

## v1.1 (versionCode 2, 2026-12-17)

### 새 기능
- **폰 앱 — 첫 화면 맨 위 버튼 2개로 분리**
  - **`안경 연결` / `연결 중지`**: 블루투스 SPP 서버만 따로 켜고 끈다.
    - `안경 연결`: 매물 찾기를 켜지 않아도 `안경 연결 대기 중` → 안경 앱 접속 시 `안경 연결됨 (1대)`.
    - `연결 중지`: 안경에 `clear` 메시지를 보내 **TTS/오디오를 멈추고** SPP 서버·세션을 정리한 뒤 `안경 미연결` 로 돌린다.
      매물 찾기도 꺼져 있으면 전경 서비스까지 끝낸다.
  - **`매물 찾기 시작` / `매물 찾기 종료`**: 주기 스캔만 따로 켜고 끈다.
    - 안경이 연결돼 있으면 새 급매를 안경 HUD 로 자동 전송한다.
    - `매물 찾기 종료` 를 눌러도 안경 연결이 켜져 있으면 연결은 유지되고, 둘 다 꺼지면 스캔 스레드·SPP·세션·전경 알림·WakeLock 을 모두 정리한다.
  - 상태줄: `안경 미연결` / `안경 연결 대기 중` / `안경 연결됨 (1대)` + `매물 찾는 중 · 15분 간격` 또는 `매물 찾기 꺼짐`
- **안경 앱** — 폰의 `연결 중지`(`clear`)를 받아 TTS/오디오를 즉시 중지하고 HUD를 대기 화면으로 되돌린다.
- **예상화면** — `tools/render_preview.py` 를 갱신해 새 2버튼 상단 카드를 반영, `downloads/balni-apt-deal/preview_phone_v1_1.png` 및 저장소 `screenshots/preview_phone_v1.png` 재생성.

### 개발 중 발견·수정한 오류
1. **v1.0 `지금 한 번 스캔`·`테스트 알림`·`알림 보내기` 가 서비스를 계속 켜 둠** — 원샷 작업을 위해 켠 서비스가 `running` 상태로 남았음. v1.1 에서는 `oneShotPending` 으로 잠깐만 유지하고 작업이 끝나면(안경 연결·매물 찾기가 꺼져 있으면) 바로 정리하도록 수정.
2. **`매물 찾기 시작` 직후 첫 스캔이 실제로는 15초 티커를 기다림** — 시작 3초 뒤 첫 스캔을 실행하도록 `scanTicker` 예약을 수정.

### 검증
- 단위·통합 테스트 **90개 전부 통과**(`shared` 62, `phone` 21, `glasses` 7).
  - 새 테스트: `MonitorStateTest` 7개(안경 연결만·매물 찾기만·둘 다·한쪽만 끄기·원샷·전체 정리), `HudStateTest` 의 `clear` 처리 1개.
- `./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest :phone:assembleDebug :glasses:assembleDebug` 성공.
- **실기기(폰·안경) SPP 연결과 안경 시야 확인은 남아 있습니다.**


## v1.0 (versionCode 1, 2026-12-17)

### 새 기능
- **폰 앱**
  - 첫 화면 상단 **`매물 찾기 시작`(초록) / `매물 찾기 종료`(빨강) 토글** — 시작하면 전경 서비스·블루투스 SPP 서버·주기 스캔이 함께 시작되고, 종료하면 스캔 스레드·SPP 서버·안경 세션·전경 알림·WakeLock 을 모두 정리합니다.
  - 실거래가 비교 기간 **6개월 / 9개월 / 1년**(이번 달 포함).
  - 지역 **서울 25개 구 · 인천 10개 구·군 · 경기 42개 시·구** — 시도 칩으로 일괄 선택, `구·시 자세히 선택`에서 다중 선택.
  - 평형/면적 필터(전체·20평대·30평대·40평대 이상) — 전용면적 ㎡를 공급면적 기준 평형으로 환산(전용/0.74).
  - 급매 기준(기준가 대비 3·5·7·10%), 자동 스캔 간격(15분·30분·1시간·수동).
  - 국토교통부 **아파트 매매 실거래가 상세 자료 API**, 네이버 **블로그/이미지 검색 API** 연동. 키는 `SharedPreferences` 에만 저장.
  - **매물 직접 비교**(단지명·전용면적·호가) → 기준 실거래가와 비교 후 안경 전송.
  - 후보 카드: 평수/타입, 매물가, **기준 실거래가(날짜) 대비 얼마·몇% 낮음**, 실거주 후기 요약, 최근 실거래, **네이버 부동산/호갱노노/평면도·후기 바로가기**.
  - **`테스트용 가상 급매 알림 보내기`** — 키 없이도 안경 HUD 시험 가능.
  - 카카오페이 후원 QR, 데이터 출처 고지.
- **안경 앱**
  - 검정 바탕 + 녹색 단색(`#00FF66`) HUD, **상태줄 y=60**(로키드 OS 상단 바 회피).
  - 요약: `[급매 알림]` · 단지명 · 평형/전용면적 · 매물가(테두리 박스) · 기준 실거래가(날짜) 대비 낮은 금액·% · 후기 한 줄 · 조작 안내.
  - 상세(길게): 최근 실거래 이력 · 실거주 후기 전문.
  - 한 번 탭 = 다음 알림, 길게 = 요약/상세, 두 번 탭 = 종료, 새 알림 TTS.
  - HUD 좌표는 `shared` 의 `HudLayoutEngine` 이 계산 → 기기 화면과 미리보기 이미지가 동일.

### 개발 중 발견·수정한 오류
1. **금액 파서가 "120억"을 "20억"으로 잘라 읽음** — 정규식이 앞자리를 무시하고 부분 일치했음. 숫자 경계(`(?<![\d,])`)와 4자리 허용으로 수정, 범위(3,000만~50억) 밖은 버림.
2. **"8억 5,000만"을 억+만 두 번 세어 5,000만원이 별도 호가로 잡힘** — 억/만을 한 번의 스캔으로 가장 길게 매칭하도록 통합.
3. **평형을 밝히지 않은 급매 글의 호가를 다른 평형 그룹에 사용** — 이제 해당 평형을 명시한 글만 사용하고, 다른 평형만 언급한 글뿐이면 그 타입은 후보에서 제외.
4. **전용면적→평형 변환에서 Long/Double 혼합 컴파일 오류, 테스트 기대값 오류**(41평형/중위가) — 수정 후 82개 테스트 통과.
5. **같은 급매를 스캔마다 다시 전송** — 이미 알린 후보 id 를 `SharedPreferences` 에 남겨 새 후보만 안경으로 보내도록 수정.
6. **HUD 바닥 안내줄이 내용 바로 아래에 붙어 상세 화면에서 후기와 겹침** — 바닥 고정 + 구분선으로 수정, 7종 해상도 경계 테스트로 재확인.

### 검증
- 단위·통합 테스트 **82개 전부 통과**(`shared` 62, `phone` 14, `glasses` 6).
  - 기간 계산, 지역 코드 선택, 평형 환산, 급매 비교, XML/JSON/블로그 파싱, 프로토콜 왕복, HUD 좌표(480×480~640×640), 스캔→JSON→HUD 통합 시뮬레이션.
- 실제 API: 이 개발 환경에서는 공공데이터포털 키가 **아파트 매매 실거래가 API 활용신청 전**이어서 `SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30)` 응답까지만 확인했습니다(https·http 모두 동일). 승인된 키를 폰에 넣으면 동작합니다.
- **실기기(폰·안경) SPP 연결과 안경 시야 확인은 남아 있습니다.**
