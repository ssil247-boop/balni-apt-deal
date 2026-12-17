> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.2 (versionCode 3)

국토교통부 실거래가 + 네이버 검색 **공식 API**로 아파트 급매를 찾아 **로키드 AI 글래스 HUD**로 알려 주는 폰·안경 두 APK 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다.

이 릴리스는 앱이 직접 읽는 표식을 포함합니다 (아래 두 줄, 앱이 versionCode 로 버전을 비교).

VERSION_CODE=3
VERSION_NAME=1.2

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — 안경 연결·매물 찾기·**업데이트 확인/자동 펌업**·**안경 음성 제어**·조건 설정·스캔 (v1.2, versionCode 3) |
| `balni-apt-deal-glasses-debug.apk` | 로키드 안경 앱 — 초록 단색 HUD · TTS · **음성 명령(한 번 탭)** · **블루투스 자동 펌업 수신** (v1.2, versionCode 3) |
| `sha256.txt` | 두 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

## v1.2 변경점

### 1. 자동 업데이트 · 안경 자동 펌업
- **앱 실행 시 자동 확인** — 백그라운드로 `https://api.github.com/repos/ssil247-boop/balni-apt-deal/releases/tags/apk-latest` 를 읽어(공개 API, 토큰 없음) 이 릴리스 노트의 `VERSION_CODE` 와 자산(`size`, `updated_at`)을 확인합니다.
- **`업데이트 확인 · 자동 펌업` 버튼** (앱 정보 · 후원 카드) — 상태줄이 `최신 버전 사용 중 (v1.2)` 또는 `새 버전 있음 (v1.3) → 지금 업데이트` 로 바뀌고, 새 버전일 때만 화면 위에 얇은 배너가 보입니다.
- **폰 앱 자체 업데이트** — `sha256.txt` 를 먼저 받아 해시를 읽고, APK 를 받으면서 SHA-256 을 계산해 **일치할 때만** `FileProvider` 로 패키지 설치 화면을 엽니다. 불일치 파일은 즉시 삭제합니다. (`REQUEST_INSTALL_PACKAGES`, 출처 불명 앱 설치가 꺼져 있으면 설정 화면으로 안내)
- **안경 무선 자동 펌업** — 폰이 `apk_start` / `apk_chunk` / `apk_end` 로 안경 앱 APK 를 3,072바이트 조각(약 4KB JSON 줄)으로 나눠 블루투스 SPP 로 보냅니다. 진행률은 `안경 전송 중 45%...` 로 폰 알림·상태줄·안경 HUD 에 함께 표시됩니다.
  - 안경은 크기와 **SHA-256** 을 검증하고 `apk_result` 로 결과를 돌려준 뒤 설치 화면을 엽니다.
  - 안경이 접속하면 `version_info` 로 자기 versionCode 를 알리고, 폰은 그 값과 릴리스 `VERSION_CODE` 를 비교합니다. v1.1 이하 안경 앱(버전 보고 없음)은 한 번만 밀어 주고, 같은 버전을 성공적으로 보낸 뒤에는 연결할 때마다 반복하지 않습니다.
  - **`연결 시 안경 자동 펌업`** 체크(기본 켜짐) + **`안경 자동 펌업`** 수동 버튼.

### 2. 안경 음성 제어 · 폰 음성 명령
- **안경 한 번 탭 = 음성 명령** (음성 제어가 켜져 있을 때). 꺼져 있으면 기존처럼 한 번 탭 = 다음 알림. HUD 바닥 안내줄이 `탭: 음성 명령   길게: 상세   두번: 종료` 로 바뀝니다.
- 안경이 `voice_start` 를 보내면 폰이 **블루투스 SCO 마이크**(SCO 불가 시 폰 마이크, `RECORD_AUDIO`)로 한국어를 듣고, 알아들은 명령을 `voice_status` 로 돌려줍니다. HUD 아래 박스에 `듣는 중...` / 알아들음 / 실패가 표시되고 TTS 로 짧게 확인해 줍니다.
- 명령: `다음`·`다음 매물` → 다음 알림 / `상세`·`자세히`·`후기` → 상세 보기 / `요약` → 요약 보기 / `스캔`·`새로고침`·`매물 찾기` → 지금 한 번 스캔 / `매물 찾기 종료` → 주기 스캔 종료 / `연결 중지` → 안경 연결 중지 / `종료` → 안경 앱 종료 / `업데이트`·`펌업` → 업데이트 확인.
- 폰 앱에 **`안경 음성 제어` 스위치**(이 휴대폰에 저장 → SPP `settings` 로 안경에 즉시 동기화)와 **`🎤 음성 명령` 버튼**(폰에서 같은 명령 실행).

### 3. 안정성
- 블루투스로 들어온 줄이 JSON 이 아니거나 깨져도 파서 예외로 연결이 끊기지 않도록 모든 디코더를 방어적으로 처리했습니다. (시뮬레이션 테스트에서 발견·수정)

## v1.1 기능 (포함)
- `안경 연결 / 연결 중지` 와 `매물 찾기 시작 / 종료` 분리, 연결 중지 시 안경 `clear`(TTS/오디오 중지)
- 실거래가 비교 기간 6/9/12개월, 지역 서울 25구·인천 10구군·경기 42시구, 평형 20·30·40평대, 급매 기준 3·5·7·10%, 자동 스캔 15분/30분/1시간/수동
- 국토교통부 아파트 매매 실거래가 API + 네이버 블로그/이미지 검색 API (키는 폰 `SharedPreferences` 에만)
- 매물 직접 비교, 네이버 부동산 / 호갱노노 / 평면도·후기 바로가기, 테스트용 가상 알림, 카카오페이 후원

## 검증
- 단위·통합 테스트 **156개 통과** (shared 117 · phone 21 · glasses 18)
- **끝에서 끝까지 시뮬레이션** (`EndToEndSimulationTest` 11개 · `GlassesRoundTripSimulationTest` 4개): 릴리스 응답 파싱 → 폰/안경 새 버전 판단 → 자동 펌업 1회·반복 방지 → APK 66조각 전송·재조립·SHA-256 일치/불일치/중간 끊김/다른 해시 → 음성 12개 발화 왕복 → 음성 제어 설정 동기화 → 음성 켜짐 상태 HUD 좌표(480~640)
- `./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest :phone:assembleDebug :glasses:assembleDebug` 성공, 두 APK `versionCode 3 / versionName 1.2` 확인
- **실기기(폰·안경) 확인은 남아 있습니다** — SPP 연결, SCO 마이크 음성 인식, 안경 설치 화면, 실제 GitHub 응답으로 내려받기.

## 설치·업데이트
1. 폰에 phone APK 설치 → 블루투스·알림 권한, (음성 사용 시) 마이크 권한 허용
2. 안경에 glasses APK 설치 (최초 1회는 ADB/CXR 설치, 이후로는 폰의 `안경 자동 펌업` 으로 무선 업데이트)
3. 폰과 안경을 블루투스로 페어링 → 폰 `안경 연결` → 안경 앱 실행
4. 폰에서 data.go.kr 키와 네이버 키 저장 → 조건 선택 → `매물 찾기 시작`
5. 음성 명령을 쓰려면 폰에서 `안경 음성 제어` 를 켜고, 안경을 한 번 탭한 뒤 말합니다.
