# Balni 부동산 급매 v1.15 (versionCode 16) — 릴리스 노트

> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**

VERSION_CODE=16
VERSION_NAME=1.15

## 왜 고쳤나
성실님 제보 — 「앱실행 시간경과후 꺼져」.

원인은 Android 15(API 35)+ 의 `dataSync` 포그라운드 서비스 시간 제한이었습니다.
- 폰 앱은 `targetSdk 36`, `DealMonitorService` 는 `android:foregroundServiceType="dataSync"` 전경 서비스입니다.
- Android 15+ 에서 `dataSync` 전경 서비스는 24시간 동안 최대 **6시간**만 허용됩니다. 한도를 넘기면 시스템이 `Service.onTimeout(startId, fgsType)` 을 부르고, 곧바로 멈추지 않으면 `RemoteServiceException: Foreground service of type dataSync timed out` 으로 앱이 강제 종료됩니다.
- 그런데 v1.14 까지 `DealMonitorService` 는 「매물 찾기」가 켜져 있으면 `START_STICKY` + 15초 티커(`Handler.postDelayed`)로 **하루 종일** `dataSync` 전경을 붙잡고 있었고, `onTimeout` 오버라이드가 없어 6시간이 지나면 크래시했습니다.

## 바뀐 것

### 1. `Service.onTimeout` 오버라이드 — 크래시 대신 안전 종료 (`DealMonitorService.kt` · `ForegroundPolicy.kt`)
- `onTimeout(startId: Int, fgsType: Int)`(API 35+) 와 `onTimeout(startId: Int)`(API 34) 를 오버라이드했습니다.
- 타임아웃이 오면 진행 중인 스캔·펌업·음성·SPP 연결을 정리하고, `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()` 로 즉시 내려갑니다.
- 주기 스캔(`scanActive`)이 켜져 있었다면 다음 스캔을 **WorkManager** 로 다시 예약합니다 (`ForegroundPolicy.onSystemTimeout` · `ScanSchedule.nextScanDelayMs`: 마지막 스캔 + 간격 − 지금, 이미 지났으면 10초 뒤).

### 2. `dataSync` 상시 점유 해소 — 주기 스캔을 WorkManager 로 이관 (`ScanScheduler.kt` · `DealScanWorker.kt` · `ScanRunner.kt` · `ScanNotifications.kt`)
- `androidx.work:work-runtime-ktx:2.10.5` 추가. 「매물 찾기 시작」은 서비스를 깨우지 않고 **3초 뒤 첫 스캔 OneTimeWorkRequest** 만 예약합니다. 스캔이 끝나면 다음 간격(하루·N일) 뒤의 작업을 다시 예약합니다(체인).
- 스캔 작업(`DealScanWorker`)은 스캔하는 동안에만 잠깐 `dataSync` 포그라운드로 승격하고(알림 4102), 끝나면 WorkManager 가 알림을 내립니다. **대기 중에는 포그라운드를 전혀 잡지 않습니다.**
- 「매물 찾기」 켜짐 상태는 `Prefs.scanActive` 에 저장 — 프로세스가 죽거나 재부팅해도 WorkManager 예약과 함께 유지됩니다.
- 스캔 실행·결과 저장은 `ScanRunner` 로 뺐습니다 — 「지금 한 번 스캔」·음성 명령(서비스)과 예약 스캔(WorkManager)이 같은 검증·저장·중복 알림 방지 규칙을 씁니다.
- 안경 연결 서비스가 살아 있고 안경이 붙어 있으면 예약 스캔 결과를 그 서비스의 SPP 로 보냅니다 (`DealMonitorService.deliverAlertsFromWorker`).

### 3. 포그라운드 타입 분리 — 안경 연결은 `connectedDevice` (`AndroidManifest.xml` · `DealMonitorService.ensureForeground`)
- `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 추가, 서비스 선언을 `android:foregroundServiceType="connectedDevice|dataSync"` 로.
- 안경 연결(블루투스 SPP 서버)은 시간 제한이 없는 **connectedDevice** 타입으로 유지하고, `BLUETOOTH_CONNECT` 권한이 있을 때만 시작합니다(없으면 안내 후 시작하지 않음).
- `ServiceCompat.startForeground(service, id, notification, type)` 로 타입을 지정하고, 실제 스캔·업데이트·음성·테스트 알림 같은 작업 중에만 `dataSync` 를 잠깐 얹었다가 끝나면 내립니다(`ForegroundPolicy.decide`).
- WorkManager 의 `SystemForegroundService` 에도 `foregroundServiceType="dataSync"` 를 병합해 Android 14+ 에서 승격이 되게 했습니다.

### 4. FGS 시작 예외 방어 (`DealMonitorService.kt`)
- `ensureForeground()` 가 `ForegroundServiceStartNotAllowedException`(API 31+) · `SecurityException` · `IllegalStateException` 을 잡아 앱이 죽지 않게 했습니다. connectedDevice 권한 문제(SecurityException)면 `dataSync` 만 남겨 한 번 다시 시도하고, 그래도 안 되면 `stopUnstartable()` 로 서비스를 안전하게 정리합니다.
- 서비스 반환값을 `START_STICKY` → **`START_NOT_STICKY`** 로 바꾸고, 빈 인텐트(`intent == null`) 재시작이 와도 백그라운드에서 `startForeground` 를 시도하지 않고 정리만 합니다.
- `scanNow` · `sendTestAlert` · `pushAlert` · `checkUpdate` · `updateGlasses` · `startVoice` · `connectGlasses` 는 `startForegroundish`(try/catch), `stopGlasses` · `stopScan` · `cancelVoice` · `syncSettings` 는 `startServiceSafely`(try/catch) 로 시작합니다. 실패하면 `Prefs.lastServiceNote` 에 기록합니다.

### 5. 예상치 못한 크래시 기록 (`AptDealApp.kt` · `CrashRecorder.kt` · `Prefs.kt`)
- `Application` 클래스(`AptDealApp`)의 기본 예외 처리기가 마지막 예외를 한 줄 요약(`MM-dd HH:mm · 스레드 · 예외클래스: 메시지` + 상위 6프레임 + 원인)으로 만들어 `Prefs.recordCrash` 로 **commit** 저장하고, 원래 처리기로 다시 넘깁니다.
- 다음 `MainActivity` 실행 때 「지난 실행에서 앱이 비정상 종료되었습니다」 다이얼로그로 원인 요약을 한 번 보여 줍니다.

### 6. 버전
- 폰·안경 앱 둘 다 `versionCode 16 / versionName 1.15`.

## 검증
- 전체 테스트 **410개** 통과 (shared 261 · phone 130 · glasses 19), 실패 0 — 신규 19개
  - `V115ForegroundTimeoutTest` 19: connectedDevice/dataSync 타입 정책, BLUETOOTH_CONNECT 없음, SecurityException 폴백, ForegroundServiceStartNotAllowedException·IllegalStateException 시 재시도 없이 안전 종료, `foregroundNeeded`(스캔 대기 중 포그라운드 없음), `onTimeout` 정리·재예약 지연(19시간·10초), 수동/꺼짐, `nextScanDelayMs`, WorkManager 스캔 체인 7일 시뮬레이션(8회), 6시간 타임아웃 중간 발생 시 일정 유지, 7일간 dataSync 점유 2분/일(<6시간), 크래시 요약, `mergeAlerts`, 실패 시 재시도 루프 방지(`delayAfterRun`)
  - `V114ReleaseLiveTest` → `V115ReleaseLiveTest`(versionCode 16 · 1.15)
- 폰·안경 APK `aapt2 dump badging` → 둘 다 `versionCode='16' versionName='1.15'`, 같은 debug 인증서
- 폰 APK 매니페스트: `DealMonitorService foregroundServiceType=0x11`(connectedDevice|dataSync), `SystemForegroundService=0x1`(dataSync), `FOREGROUND_SERVICE_CONNECTED_DEVICE` 권한 포함, dex 에 `ForegroundPolicy`·`DealScanWorker`·`ScanScheduler`·`AptDealApp` 포함
- 원격 재다운로드 `sha256sum -c sha256.txt` → 두 APK 모두 OK

## 미리보기
- `screenshots/preview_phone_v1_15.png` — v1.14 카드 내용 + `v1.15 시간 경과 후 꺼짐(비정상종료) 수정` 안내 카드(안경 연결 타입 connectedDevice · dataSync 잔여 점유 · onTimeout 안전 정리 · 주기 스캔 WorkManager · 포그라운드 시작 방어 · BLUETOOTH_CONNECT · 크래시 기록)
