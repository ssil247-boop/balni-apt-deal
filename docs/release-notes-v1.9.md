> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.9 (versionCode 10)

국토교통부 실거래가 Open API 와 네이버·카카오 **공식 검색 API**로 아파트 급매를 찾아 **로키드 AI 글래스 HUD**로 알려 주는 폰·안경 두 APK 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다.

이 릴리스는 앱이 직접 읽는 표식을 포함합니다 (아래 두 줄, 앱이 versionCode 로 버전을 비교).

VERSION_CODE=10
VERSION_NAME=1.9

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — **급매물은 블로그·웹 게시글(호가)만** · 실거래가 정확도 수정(페이지 전부·1층 방어·상한 이상치·1㎡ 묶음) · 동명이인 단지 분리 · 직거래·이상치 제외 · 시·구·동 표시 · 실거래 급락은 고급 옵션(기본 꺼짐) · 자동 스캔 간격 일 단위 · 업데이트/자동 펌업 · 음성 제어 (v1.9, versionCode 10) |
| `balni-apt-deal-glasses-debug.apk` | 로키드 안경 앱 — 초록 단색 HUD · `위치 시·구·동` 줄 · TTS 위치 안내 · 음성 명령 · 무선 펌업 수신 (v1.9, versionCode 10) |
| `sha256.txt` | 두 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

## v1.9 변경점 — 급매물은 게시글 호가로만, 실거래가는 다시 계산

> 「부동산앱 아직도 실거래가 틀려. 너 자꾸 왜그래? 그리고 블로그등 게시글을 통해 실거래가 비교 급매를 찾아야지 급매물소개라고 말은 하면서 낮은 실거래가 소개는 뭐야.」

### 1. 낮은 실거래가를 급매물로 소개하던 기본 동작 제거
- **`DealScanner`** — 검색 키가 없으면(`blogs.available == false`) 후보를 **비우고** 안내만 돌려줍니다.
  `"블로그·웹 급매물 검색을 위해 카카오 REST API 키(무료)를 입력해 주세요 · 단지 N곳 실거래가 확인"`,
  `ScanResult.needsQuoteKey = true`.
- **`includeTradeDrops` 기본 `false`** — `DealDropDetector`(최근 3개월 최저 실거래 vs 직전 평균)는 이 옵션을 켠 경우에만 `급락` 카드로 붙습니다. 기본값에서는 급매물 목록에 절대 섞이지 않습니다.
- **폰 UI** — API 키 카드에 키 상태(`급매물 검색 키 없음 — 카카오 REST API 키(무료) 필요`)와 안내 배너,
  「실거래 급락도 함께 보기 (고급 · 기본 꺼짐)」 스위치 추가. 키 없이 `지금 한 번 스캔`/`매물 찾기 시작`을 누르면
  카카오 developers.kakao.com 무료 발급 안내 창이 뜹니다.
- **`Prefs.includeTradeDrops`** — 기기에 저장(기본 false). 캐시를 읽을 때도 급락 카드는 이 값이 켜져 있을 때만 화면으로 나갑니다.

### 2. 실거래가 정확도 근본 수정
- **페이지네이션 누락 (`ApiClients.fetchRtmsMonth`)** — v1.8 까지 `pageNo = 1` 만 읽어 한 달 거래가 1,000건을 넘는 구는 뒤 페이지가 잘렸습니다.
  이제 `totalCount` 를 보고 **최대 10페이지**까지 이어 받습니다(`ApiClients.MAX_RTMS_PAGES = 10`, `MolitTradeClient.maxPages` 3 → 10).
  중간 페이지가 실패하면 받은 만큼으로 계속합니다.
- **양방향 이상치 (`DealAnalyzer.withoutAbnormalOutliers`)** — 하한(중위가 대비 **25% 이상 낮음**)에 더해
  상한(**중위가 대비 40% 이상 높음**)도 제외합니다. 표본이 2건 이하일 때는 상한 규칙을 쓰지 않습니다(두 값의 중간이 중위값이라 정상 거래까지 빠짐).
- **기준 실거래가 (`DealAnalyzer.benchmark`)** — ① `2층 이상` 정상 중개거래가 있으면 2층 이상 최근 정상 거래를 우선 사용(모두 1층이면 1층 사용),
  ② 최근 **3개월 중위값**을 보고 마지막 정상 거래가가 그 중위값 ±3% 안이면 **실제 거래 금액**을, 벗어나면 중위값을 씁니다.
  날짜는 언제나 마지막 정상 거래일입니다(`BENCHMARK_RECENT_MONTHS = 3`, `BENCHMARK_MEDIAN_TOLERANCE_PCT = 3.0`).
  → 1층 급처분·한 건짜리 급매가 단지 시세를 끌어내리지 않고, 네이버부동산 최근 실거래와 어긋나지 않습니다.
- **면적 소수점 분리 보정 (`AreaCalc.areaKey`)** — 0.1㎡ → **1㎡ 단위**(`Math.round`). `59.84㎡`·`59.93㎡` 가 같은 타입으로 합산되고 84㎡·59㎡는 그대로 분리됩니다.
- **구버전 캐시 자동 제거 (`AlertCachePolicy`)** — `FORMAT_CURRENT = 5`로 올려 **v1.8 이하 캐시를 첫 실행 때 통째로 비웁니다**(위치 없는 카드·25% 이상 이상치·키 없이 만든 급락 카드 포함).

### 3. 검증
- **전체 테스트 303개 통과** (shared 212 · phone 72 · glasses 19, 실패 0) — 신규 6개 파일
  - `V19AccuracyTest` — 상한 이상치 40% 제외·39% 유지, 2건 표본에서는 상한 규칙 미적용, 1층 거래 방어(2층 이상 우선)·모두 1층이면 1층 사용,
    최근 3개월 중위값(마지막 거래가 15% 낮아도 기준가는 중위값), ±3% 허용, 3개월 밖 거래 제외, 59.84·59.93㎡ 한 묶음
  - `RtmsPaginationTest` — `totalCount` 만큼 3페이지 이어 받기, 1,000건이면 1회, **최대 10페이지 상한**, 첫 페이지 오류 시 중단, 중간 실패 시 부분 반환
  - `V19QuoteOnlyScanTest` — 키 없으면 0건+안내, 키가 있어도 급락 옵션이 꺼져 있으면 급락 카드 미포함, 옵션을 켜면 포함, 59㎡대 표본 합산, JSON 왕복
  - `V19StressSimulationTest` — **60회** 무작위 XML → `RtmsXmlParser` → `DealAnalyzer` → `DealScanner` → 안경 JSON → HUD 좌표, **실패 0건**
  - `LiveRtmsApiTest` — `RTMS_SERVICE_KEY` 환경변수가 있으면 **실제 국토교통부 API 호출**(없으면 건너뜀)
  - 기존 `AlertCachePolicyTest`·`AreaCalcTest`·`ComplexNameSplitTest`·`DuplicateNameScanSimulationTest`·`TradeOnlyScanSimulationTest`·`DirectDealScanSimulationTest` 를 v1.9 동작에 맞게 갱신
- **실 API 검증 (2026-12-17, 인천 서해구 2026-11 상세 API)** — `resultCode=000`, `totalCount=238`, 받은 건수 **238건**(페이지 잘림 없음),
  `MolitTradeClient` 도 238건(DETAIL). 분석기 표본 `루원시티2차SKLeaders VIEW 84.96㎡ 10건 → 기준 5억 8,000만원 (2026-11-30), 중위 5억 9,600만원`.
- 예상화면: `screenshots/preview_phone_v1_9.png` — 키 상태·카카오 키 안내 배너·급락 옵션(꺼짐), 키가 없을 때의 급매 후보 화면(낮은 실거래가는 소개하지 않음),
  v1.9 수정 요약 카드, 하단 `v1.9 (versionCode 10)`.
- `:phone:assembleRelease` · `:glasses:assembleRelease` 성공 — 두 APK 모두 `versionCode 10 / versionName 1.9`,
  기존과 같은 debug 인증서(`SHA-256 e1044484…`)로 서명(설치본 위 업데이트 가능). `sha256.txt` 로 해시 확인.

## 업데이트 방법
1. 폰 앱에서 `업데이트 확인 · 자동 펌업` → `지금 업데이트` (해시가 맞을 때만 설치 화면이 열립니다).
2. 안경은 폰과 연결하면 자동 펌업으로 전송·설치됩니다(`안경 자동 펌업` 버튼으로 수동 전송도 가능).
3. **v1.9 로 올린 뒤 「API 키」 칸에 카카오 REST API 키를 넣고 저장한 다음 `지금 한 번 스캔` 을 눌러 주세요.**
   - 카카오 키는 <https://developers.kakao.com> → 내 애플리케이션 → REST API 키 에서 무료로 발급받습니다.
   - 캐시 형식(5)이 바뀌어 예전(v1.8 이하) 후보 카드는 앱을 열 때 한 번 비워지고 토스트로 안내됩니다.

## 알아둘 점(의도된 동작)
- **검색 키가 없으면 급매 후보가 나오지 않습니다.** 낮은 실거래가는 이미 팔린 거래이므로 급매물이 아닙니다.
  지난 거래 기준 급락까지 보고 싶으면 「실거래 급락도 함께 보기」를 직접 켜세요(기본 꺼짐, 25% 이상 낙폭은 켜도 제외).
- 급매 판정 기준(3·5·7·10%)과 25% 낙폭 상한은 그대로입니다(경계 24% 이하 통과).
- 기준가는 2층 이상 정상 거래로 만들고, 최근 3개월 중위값에서 3% 넘게 벗어난 마지막 거래 한 건은 기준가로 쓰지 않습니다.
- 직거래·해제 거래는 v1.6부터 계속 후보에서 빠집니다(정상 직거래 급매도 포함).
