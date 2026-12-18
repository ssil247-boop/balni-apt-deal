> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.15 (versionCode 16)

국토교통부 실거래가 Open API 와 네이버·카카오 **공식 검색 API**(블로그 + 카카오 웹 문서)로 아파트 급매를 찾아 **로키드 AI 글래스 HUD**로 알려 주는 폰·안경 두 APK 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다.

이 릴리스는 앱이 직접 읽는 표식을 포함합니다 (아래 두 줄, 앱이 versionCode 로 버전을 비교).

VERSION_CODE=16
VERSION_NAME=1.15

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — **시간 경과 후 꺼짐(비정상종료) 수정** · 안경 연결(블루투스 SPP)은 시간 제한 없는 `connectedDevice` 타입 · 주기 스캔은 WorkManager 예약(스캔 중에만 잠깐 `dataSync`) · `Service.onTimeout` 안전 정리 + 다음 스캔 재예약 · `ForegroundServiceStartNotAllowedException`·`SecurityException` 방어 · `START_NOT_STICKY` · 크래시 요약 저장 · 시장 동향·6억대 가격대 글 차단 · 공인중개사·직거래 단일 매물 검색 · 자동 스캔 간격 일 단위 · 업데이트/자동 펌업 · 음성 제어 (v1.15, versionCode 16) |
| `balni-apt-deal-glasses-debug.apk` | 로키드 안경 앱 — 초록 단색 HUD · `위치 시·구·동` 줄 · TTS 위치 안내 · 음성 명령 · 무선 펌업 수신 (v1.15, versionCode 16) |
| `sha256.txt` | 두 APK 의 SHA-256 (앱이 내려받은 APK 를 이 값과 대조한 뒤에만 설치합니다) |

## v1.15 변경점 — 시간 경과 후 비정상종료 수정

### 왜 고쳤나
> "앱실행 시간경과후 꺼져"

원인은 Android 15(API 35)+ 의 `dataSync` 포그라운드 서비스 시간 제한이었습니다. `targetSdk 36` 인데 `DealMonitorService` 가 `android:foregroundServiceType="dataSync"` 전경 서비스로, 「매물 찾기」가 켜져 있으면 15초 티커와 함께 하루 종일 `dataSync` 전경을 붙잡고 있었습니다. Android 15+ 는 `dataSync` 전경 서비스를 24시간 중 최대 **6시간**만 허용하고, 한도를 넘기면 `Service.onTimeout(startId, fgsType)` 을 부른 뒤 멈추지 않으면 `RemoteServiceException: Foreground service of type dataSync timed out` 으로 앱을 강제 종료합니다. v1.14 까지는 `onTimeout` 오버라이드가 없었습니다.

### 1. `onTimeout` 안전 정리 + 다음 스캔 재예약
- `DealMonitorService.onTimeout(startId, fgsType)`(API 35+) · `onTimeout(startId)`(API 34) 오버라이드: 진행 중인 스캔·펌업·음성·SPP 연결을 정리하고 `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()` 로 즉시 내려갑니다.
- 주기 스캔(`scanActive`)이 켜져 있었다면 `ForegroundPolicy.onSystemTimeout` 이 다음 스캔을 **WorkManager** 로 다시 예약합니다(마지막 스캔 + 간격 − 지금, 이미 지났으면 10초 뒤).

### 2. `dataSync` 상시 점유 해소 — 주기 스캔 WorkManager 이관
- `androidx.work:work-runtime-ktx:2.10.5`. 「매물 찾기 시작」은 서비스를 깨우지 않고 3초 뒤 첫 스캔 OneTimeWorkRequest 만 예약하고, 스캔이 끝나면 다음 간격 뒤를 다시 예약합니다(`ScanScheduler` · `DealScanWorker` · `ScanRunner` · `ScanNotifications`).
- 스캔 작업은 스캔 중에만 잠깐 `dataSync` 포그라운드(알림 4102)로 승격하고, 대기 중에는 포그라운드를 잡지 않습니다. 켜짐 상태는 `Prefs.scanActive` 에 저장되어 프로세스가 죽어도 유지됩니다.
- 안경 연결 서비스가 살아 있고 안경이 붙어 있으면 예약 스캔 결과를 그 서비스의 SPP 로 보냅니다.

### 3. 포그라운드 타입 분리 — 안경 연결은 `connectedDevice`
- `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 + `android:foregroundServiceType="connectedDevice|dataSync"`. 안경 연결(블루투스 SPP 서버)은 시간 제한 없는 `connectedDevice` 타입(권한 `BLUETOOTH_CONNECT` 있을 때만 시작), 실제 스캔·업데이트·음성 중에만 잠깐 `dataSync` 를 얹었다가 내립니다.
- `ServiceCompat.startForeground(service, id, notification, type)` 로 타입 지정, WorkManager `SystemForegroundService` 에도 `dataSync` 타입 병합.

### 4. FGS 시작 예외 방어
- `ensureForeground()` 가 `ForegroundServiceStartNotAllowedException` · `SecurityException` · `IllegalStateException` 을 잡아 안전하게 정리합니다(SecurityException 이면 `dataSync` 로 한 번 재시도). `START_NOT_STICKY` + 빈 인텐트 재시작 가드. `scanNow`·`sendTestAlert`·`pushAlert`·`checkUpdate` 등 시작 헬퍼 모두 try/catch.
- `AptDealApp` 기본 예외 처리기가 마지막 예외 요약을 `Prefs.recordCrash`(commit) 로 저장, 다음 `MainActivity` 실행 때 다이얼로그로 원인을 한 번 보여 줍니다.

## 검증
- 전체 테스트 **410개** 통과 (shared 261 · phone 130 · glasses 19), 실패 0 — 신규 19개 (`V115ForegroundTimeoutTest`)
  - connectedDevice/dataSync 타입 정책, BLUETOOTH_CONNECT 없음, SecurityException 폴백, ForegroundServiceStartNotAllowedException·IllegalStateException 시 재시도 없이 안전 종료, 스캔 대기 중 포그라운드 없음, `onTimeout` 정리·재예약 지연, WorkManager 스캔 체인 7일 시뮬레이션, 6시간 타임아웃 중간 발생 시 일정 유지, 7일간 dataSync 점유 2분/일(<6시간), 크래시 요약, `mergeAlerts`, 실패 시 재시도 루프 방지(`delayAfterRun`)
- 폰·안경 APK `aapt2 dump badging` → 둘 다 `versionCode='16' versionName='1.15'`, 같은 debug 인증서
- 폰 APK 매니페스트 `DealMonitorService foregroundServiceType=0x11`(connectedDevice|dataSync) · `SystemForegroundService=0x1`(dataSync)
- 원격 재다운로드 `sha256sum -c sha256.txt` → 두 APK 모두 OK

## 미리보기
- `screenshots/preview_phone_v1_15.png` — v1.14 카드 내용 + `v1.15 시간 경과 후 꺼짐(비정상종료) 수정` 안내 카드
