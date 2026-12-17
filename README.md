> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 (balni-apt-deal) v1.2

아파트 **실거래가 대비 급매**를 찾아 **로키드 AI 글래스 HUD**로 알려 주는 안드로이드 앱입니다.
폰 앱이 국토교통부 실거래가 Open API로 기준가를 만들고, 네이버 검색 Open API로 급매 호가·실거주 후기를 확인한 뒤,
조건에 맞는 매물을 블루투스 SPP로 안경에 밀어 줍니다. **비공식 크롤링·스크래핑은 하지 않습니다.**

- 폰 APK: `balni-apt-deal-phone-debug.apk`
- 안경 APK: `balni-apt-deal-glasses-debug.apk`
- 최신 테스트 빌드: Release [`apk-latest`](https://github.com/ssil247-boop/balni-apt-deal/releases/tag/apk-latest)

## 예상화면

| 폰 앱 | 로키드 안경 HUD (480×480) |
| --- | --- |
| ![폰 화면](screenshots/preview_phone_v1.png) | ![안경 HUD](screenshots/preview_glasses_hud_v1.png) |

- 폰: **`안경 연결/연결 중지`** + **`매물 찾기 시작/종료`** 2버튼·**`안경 음성 제어` 스위치·`🎤 음성 명령`**·조건 설정·API 키·매물 직접 비교·급매 후보 카드·**`업데이트 확인 · 자동 펌업` / `안경 자동 펌업`**
- 안경: 왼쪽 = 급매 알림 요약, 오른쪽 = 길게 눌러 상세(최근 실거래·실거주 후기). 상태줄 y=60, `#00FF66` 단색.
- 이미지는 앱이 실제로 쓰는 `HudLayoutEngine` 좌표(JSON)로 `tools/render_preview.py` 가 그린 것입니다.
- v1.2 미리보기 원본: `downloads/balni-apt-deal/preview_phone_v1_2.png` (저장소에는 `screenshots/preview_phone_v1.png` 로 반영)

## 무엇을 하는 앱인가

```
[폰] 조건 설정 → 국토교통부 실거래가 API(6/9/12개월) → 단지+타입(전용면적) 묶음
      → 기준 실거래가(가장 최근 정상 거래 + 날짜) 계산
      → 네이버 검색 API "단지명 급매" 글의 호가와 비교
      → 기준보다 3·5·7·10% 이상 낮으면 급매 후보
      → 블루투스 SPP(JSON 한 줄) → [안경] 초록 단색 HUD 알림 + TTS
```

### 폰 앱 (com.balni.aptdeal.phone)
- **첫 화면 맨 위 2버튼 — 안경 연결과 매물 찾기를 따로 켜고 끕니다 (v1.1).**
  - **`안경 연결` / `연결 중지`** — 블루투스 SPP 서버만 따로 켜고 끕니다.
    - `안경 연결`: 매물 찾기를 켜지 않아도 `안경 연결 대기 중` → 안경 앱이 접속하면 `안경 연결됨 (1대)`.
      매물 찾기를 꺼도 안경 연결은 유지됩니다.
    - `연결 중지`: 안경에 `clear`(TTS/오디오 중지)를 보낸 뒤 SPP 서버·세션을 정리하고 `안경 미연결` 로 돌립니다.
      매물 찾기도 꺼져 있으면 전경 서비스까지 종료합니다.
  - **`매물 찾기 시작` / `매물 찾기 종료`** — 주기 스캔만 따로 켜고 끕니다.
    - `매물 찾기 시작`: 전경 서비스 + 주기 스캔(15분/30분/1시간) + 알림. 안경이 연결돼 있으면 새 급매를 안경으로 자동 전송.
    - `매물 찾기 종료`: 스캔 루프만 멈춥니다. 안경 연결이 켜져 있으면 연결은 그대로 유지됩니다.
    - 둘 다 꺼지면 스캔 스레드·블루투스 SPP 서버·안경 세션·전경 알림·WakeLock 을 모두 정리하고 서비스가 종료됩니다.
  - 상태줄: `안경 미연결` / `안경 연결 대기 중` / `안경 연결됨 (1대)` + `매물 찾는 중 · 15분 간격` 또는 `매물 찾기 꺼짐`
- **조건 설정**
  - 실거래가 비교 기간: **6개월 / 9개월 / 1년** (이번 달 포함, 예: 2026-12 기준 6개월 = 2026.07~2026.12)
  - 지역: **서울(25개 구) / 인천(10개 구·군) / 경기(42개 시·구)** — 시도 칩으로 한 번에 고르거나 `구·시 자세히 선택`에서 중복 선택
  - 평형/면적: 전체 / 20평대 / 30평대 / 40평대 이상 (전용면적 ㎡를 공급면적 기준 평형으로 환산)
  - 급매 기준: 기준 실거래가 대비 3% / 5% / 7% / 10% 이상 낮음
- **공식 API 키 입력** — `data.go.kr` 서비스키, 네이버 `X-Naver-Client-Id` / `X-Naver-Client-Secret`.
  입력값은 **이 휴대폰의 `SharedPreferences` 에만** 저장되고 소스·APK·저장소에는 들어가지 않습니다.
- **매물 직접 비교** — 단지명·전용면적·매물 호가(만원)를 넣으면 그 단지·타입의 기준 실거래가와 비교해 카드로 보여 주고, 안경으로도 보냅니다.
- **바로가기 링크** — 카드에서 **네이버 부동산 / 호갱노노 / 평면도·후기(네이버 검색)** 로 한 번에 이동합니다.
  (링크만 제공하며, 매물 사이트를 긁어 오지 않습니다.)
- **안경 음성 제어 (v1.2)** — `안경 음성 제어` 스위치를 켜면 **안경 한 번 탭이 음성 명령**이 됩니다(끄면 한 번 탭 = 다음 알림).
  - 폰이 **블루투스 SCO 마이크**(SCO 를 쓸 수 없으면 폰 마이크, `RECORD_AUDIO` 권한)로 한국어를 듣고, 알아들은 명령을 안경에 돌려줍니다.
  - 명령: `다음`/`다음 매물` · `상세`/`자세히`/`후기` · `요약` · `스캔`/`새로고침`/`매물 찾기` · `매물 찾기 종료` · `연결 중지` · `종료` · `업데이트`/`펌업`
  - 스위치 값은 이 휴대폰에 저장되고 SPP `settings` 로 안경에 즉시 동기화됩니다.
  - **`🎤 음성 명령`** 버튼으로 폰에서 같은 명령을 말해 실행할 수 있습니다.
- **업데이트 확인 · 자동 펌업 (v1.2)** — 앱 정보 · 후원 카드에서
  - 앱을 열 때 백그라운드로, 그리고 `업데이트 확인 · 자동 펌업` 버튼으로 GitHub Release `apk-latest` 를 확인합니다(공개 API, 토큰 없음). 릴리스 노트의 `VERSION_CODE` 로 비교하고 자산 크기·갱신 시각을 표시합니다.
  - 상태줄 `최신 버전 사용 중 (v1.2)` / `새 버전 있음 (v1.3) → 지금 업데이트`, 새 버전일 때만 위쪽에 얇은 배너.
  - **폰 업데이트**: `sha256.txt` 의 해시와 내려받은 APK 의 SHA-256 이 **일치할 때만** `FileProvider` 로 설치 화면을 엽니다. 불일치 파일은 삭제합니다.
  - **안경 자동 펌업**: 안경 앱 APK 를 3,072바이트 조각으로 나눠 블루투스 SPP 로 보내고 `안경 전송 중 45%...` 진행률을 표시합니다. 안경은 크기·SHA-256 을 검증한 뒤 설치 화면을 엽니다.
  - `연결 시 안경 자동 펌업` 체크(기본 켜짐) + `안경 자동 펌업` 수동 버튼. 같은 버전은 성공 후 다시 보내지 않습니다.
- **테스트용 가상 급매 알림 보내기** — API 키가 없어도 안경 HUD 를 바로 시험할 수 있습니다.
- **지금 한 번 스캔**, **카카오페이 후원 QR**(`https://qr.kakaopay.com/281006011000037244641399`), 데이터 출처 고지.

### 안경 앱 (com.balni.aptdeal.glasses)
- 검정 바탕 + **녹색 단색**(`#00FF66` / `#00CC52` / `#007A33`) HUD, 도파관에서 시야를 가리지 않는 구성
- **상태줄 y = 60** — 로키드 OS 상단 바와 겹치지 않게 내림
- 표시 내용: `[급매 알림]` · 단지명 · **평수/전용면적(타입)** · **매물가** · **기준 실거래가(날짜) 대비 얼마/몇% 낮음** · 실거주 후기 한 줄
- 터치: **한 번 탭 = 다음 알림**(음성 제어가 켜져 있으면 **한 번 탭 = 음성 명령**), **길게 = 상세(최근 실거래 이력·후기 전문)**, **두 번 탭 = 종료**
- 새 알림은 한국어 TTS 로 한 번 읽어 줍니다.
- 폰에서 **`연결 중지`** 를 누르면 `clear` 를 받아 TTS/오디오를 즉시 멈추고 HUD 를 대기 화면으로 돌립니다 (v1.1).
- **음성 안내 (v1.2)** — `듣는 중...` / 알아들음 / 실패 문구를 화면 아래 박스에 겹쳐 보여 주고 TTS 로 짧게 확인합니다. 바닥 안내줄도 `탭: 음성 명령 …` 으로 바뀝니다.
- **무선 펌업 수신 (v1.2)** — 접속하면 `version_info` 로 자기 versionCode 를 알리고, 폰이 보낸 `apk_start`/`apk_chunk`/`apk_end` 로 새 APK 를 받아 **크기·SHA-256 검증** 후 `apk_result` 로 회신하고 설치 화면을 엽니다. 진행률은 `안경 앱 업데이트 중 45%` 로 표시됩니다.
- HUD 좌표는 `shared/HudLayoutEngine` 이 계산합니다 → **기기 화면과 미리보기 이미지의 배치가 동일**하고, 480×480 ~ 640×640 화면 경계를 단위 테스트로 검사합니다.

## 설치

1. 폰에 `balni-apt-deal-phone-debug.apk` 설치 → 블루투스/알림 권한, 음성을 쓸 때 마이크 권한 허용
2. 안경에 `balni-apt-deal-glasses-debug.apk` 설치 (최초 1회는 Rokid CXR / ADB 설치, 이후에는 폰의 `안경 자동 펌업` 으로 무선 업데이트)
3. 폰과 안경을 **블루투스로 페어링**한 뒤, 폰에서 `안경 연결` → 안경 앱 실행 (`안경 연결 대기 중` → `안경 연결됨 (1대)`)
4. 폰 설정에서 API 키 저장 → 조건 선택 → `매물 찾기 시작` (안경은 `연결 중지` 를 누를 때까지 연결 유지, 매물 찾기와 독립)
5. 음성 명령을 쓰려면 폰에서 `안경 음성 제어` 를 켜고, 안경을 한 번 탭한 뒤 말합니다 (`🎤 음성 명령` 으로 폰에서도 가능).

> 안경 앱은 페어링된 기기 중 폰(주요 기기 클래스 0x200)을 먼저 찾아 SPP 로 접속합니다.

## API 키 발급

| API | 쓰임 | 발급처 |
| --- | --- | --- |
| 국토교통부 아파트 매매 실거래가 상세 자료 (`RTMSDataSvcAptTradeDev`) | 기준 실거래가·거래일 | 공공데이터포털(data.go.kr) → 활용신청 → 일반 인증키(Decoding) |
| 네이버 검색 Open API (블로그/이미지) | 급매 호가·실거주 후기·평면도 | developers.naver.com → 애플리케이션 등록 → Client ID/Secret |

- `data.go.kr` 키를 넣을 때 **활용신청이 승인된 키**여야 합니다. 승인되지 않으면 앱이
  `서비스키가 이 API에 등록되어 있지 않습니다 …` 라는 안내를 보여 줍니다(코드 30).
- 네이버 키가 없으면 실거래가 비교는 되지만, 급매 호가를 읽지 못해 후보가 만들어지지 않습니다.

## 데이터 출처와 법적 원칙

- **국토교통부 실거래가 공개시스템 Open API** — 아파트 매매 실거래가(공공데이터, 공공누리)
- **네이버 검색 Open API** — 블로그/이미지 검색 결과(공식 API)
- **Rokid-Maps / Rokid-Relay / rokid-vibe-notify** — 블루투스 SPP JSON 브리지와 초록 단색 HUD 구조를 참고했습니다.
  (`rokid-maps-kr` 앱의 `ProtocolCodec` · `HudStreamingService` · `HudView` 패턴을 이 앱 규모에 맞게 단순화)
- **비공식 크롤링·스크래핑을 하지 않습니다.** 네이버 부동산(`land.naver.com`)·호갱노노(`hogangnono.com`)는
  단지명 **검색 링크만** 만들어 사용자가 직접 열도록 합니다.
- **샘플 키·하드코딩 키가 없습니다.** 저장소·APK 어디에도 API 키가 들어가지 않으며, 키는 사용자가 폰에서 입력해 `SharedPreferences` 에만 저장됩니다.

## 개인정보

- API 키는 폰의 `SharedPreferences`(`balni_apt_deal_prefs`)에만 저장됩니다.
- 서버로 보내는 것은 공식 API 요청(법정동코드·계약월·검색어)뿐이며, 사용자 위치·연락처·계정 정보는 쓰지 않습니다.
- 알림 기록은 폰 안에만 남습니다(같은 매물 중복 알림 방지용 id 포함).

## 빌드

```bash
# JDK 17, Android SDK 36 필요
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
echo "sdk.dir=$ANDROID_HOME" > local.properties

./gradlew :shared:testDebugUnitTest :phone:testDebugUnitTest :glasses:testDebugUnitTest   # 단위·통합 테스트
./gradlew :phone:assembleDebug :glasses:assembleDebug          # APK 2개

# 결과
phone/build/outputs/apk/debug/phone-debug.apk      → balni-apt-deal-phone-debug.apk
glasses/build/outputs/apk/debug/glasses-debug.apk  → balni-apt-deal-glasses-debug.apk
```

### 예상화면 미리보기

```bash
./gradlew :shared:testDebugUnitTest --tests '*PreviewExportTest*'   # HUD 좌표 JSON 내보내기
python3 tools/render_preview.py                                     # 미리보기 이미지 렌더
```
→ `downloads/balni-apt-deal/preview_phone_v1_2.png`, `downloads/balni-apt-deal/preview_glasses_hud_v1.png`
(저장소 `screenshots/preview_phone_v1.png` 는 `preview_phone_v1_2.png` 의 사본)

## 검증 상태 (v1.2)

**자동 테스트로 확인한 것 (156개 전부 통과 — shared 117 · phone 21 · glasses 18)**
- v1.0·v1.1 검증 항목 전체 (기간 계산, 지역 카탈로그, 평형 환산·필터, 기준 실거래가·급매 비교, XML/JSON/블로그 파싱, 프로토콜 왕복, HUD 좌표 7종 해상도, 스캔→JSON→HUD 통합 시뮬레이션)
- **v1.2 업데이트·펌업 (`ReleaseManifestTest` 7 · `ApkTransferTest` 7 · `UpdatePolicyTest` 11)**: 릴리스 JSON/`VERSION_CODE`/`VERSION_NAME`/`sha256.txt` 파싱, 해시 대소문자·불일치, 조각 수·재조립·해시, `apk_start`/`apk_chunk`/`apk_end` 왕복, 상태 문구·배너, 자동 펌업 트리거(낮은 버전·미보고 버전·반복 방지·자동 펌업 끔)
- **v1.2 음성 (`VoiceCommandTest` 12 · `VoiceProtocolTest` 6 + 안경 `HudStateTest`)**: 12가지 발화 → 명령, `voice_start`/`voice_status`/`settings`/`version_info`/`apk_result` 왕복, 특수문자, 음성 설정 동기화, 듣는 중/알아들음/오류 표시, 상세·요약·다음 적용
- **v1.2 끝에서 끝까지 시뮬레이션 (`EndToEndSimulationTest` 11 · `GlassesRoundTripSimulationTest` 4)**: 릴리스 확인 → 폰/안경 새 버전 판단 → 자동 펌업 1회·반복 방지 → APK 66조각 전송·재조립·SHA-256 일치/불일치/중간 끊김/다른 해시 4가지 → 음성 왕복 → 설정 동기화 → 음성 켜짐 HUD 좌표(480~640)
- **v1.1 독립 상태 전이 (`MonitorStateTest`, 7개)**:
  - 안경 연결만 켜기/중지 — 매물 찾기는 꺼진 채 `안경 연결 대기 중` → `안경 연결됨 (1대)` → `안경 미연결`
  - 매물 찾기만 시작/종료 — `안경 미연결 · 매물 찾는 중` → `안경 미연결 · 매물 찾기 꺼짐` (수동 스캔 포함)
  - 둘 다 켜고 한쪽만 끄기 — 매물 찾기만 끄면 안경 연결 유지, 연결 중지만 하면 매물 찾기 유지
  - 임시 작업(지금 한 번 스캔·테스트 알림)은 주기 스캔을 켜지 않고 서비스만 잠깐 유지
  - 전체 정리(`stopAll`) 시 연결·스캔·작업 상태가 모두 초기화
- 안경 `clear` 처리 (`HudStateTest` 1개): 연결 중지 메시지를 받으면 알림을 비우고 대기 화면으로 복귀

**실기기 확인이 필요한 것**
- 폰과 로키드 안경의 실제 SPP 연결(페어링 상태·기기 클래스에 따라 접속 방식이 달라질 수 있음)
- 실제 안경 앱 APK 무선 펌업(7MB 전송 시간·끊김 여부)과 안경의 패키지 설치 화면
- 블루투스 SCO 마이크로 하는 한국어 음성 인식 정확도, 폰 마이크 대체 동작
- 안경 해상도·시야에서 글자 크기 적정성, 도파관 밝기
- data.go.kr 활용신청이 승인된 키로 실제 실거래가 수신(이 저장소 개발 환경에서는 키 미승인으로 오류 코드 30까지만 확인)
- 네이버 키로 실제 호가·후기 수신

## 라이선스

개인 개발·테스트용 저장소입니다. 참고한 오픈소스(Rokid-Maps 등)의 라이선스와 데이터 제공기관의 이용 조건을 따릅니다.
