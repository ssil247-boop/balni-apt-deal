> [!WARNING]
> ### ⚠️ 다운로드 주의 — 개인 개발·테스트용 저장소입니다
>
> **이 저장소와 APK 빌드는 개인 실험·개발 중인 테스트 빌드이며, 모든 기기·환경에서 검증되지 않았습니다. 일반 사용자는 다운로드 및 설치하지 마세요.**
>
> **⚠️ DO NOT DOWNLOAD / INSTALL** — This repository and its APK builds are **personal experimental, in-development test builds**, unverified across all devices and environments. **General users should NOT download or install the APKs.** Use at your own risk.

---

# Balni 부동산 급매 v1.0 (versionCode 1)

국토교통부 실거래가 + 네이버 검색 **공식 API**로 아파트 급매를 찾아 **로키드 AI 글래스 HUD**로 알려 주는 폰·안경 두 APK 앱입니다. 비공식 크롤링·스크래핑은 하지 않습니다.

## 내려받기
| 파일 | 설명 |
| --- | --- |
| `balni-apt-deal-phone-debug.apk` | 폰 앱 — 조건 설정·스캔·안경 전송 |
| `balni-apt-deal-glasses-debug.apk` | 로키드 안경 앱 — 초록 단색 HUD |
| `sha256.txt` | 두 APK 의 SHA-256 |

## v1.0 기능
- **`매물 찾기 시작` / `매물 찾기 종료` 토글** — 시작하면 전경 서비스·블루투스 SPP 서버·주기 스캔, 종료하면 스캔 스레드·SPP 서버·안경 세션·알림·WakeLock 모두 정리
- 실거래가 비교 기간 **6개월 / 9개월 / 1년**, 지역 **서울 25구 · 인천 10구군 · 경기 42시구**(단일·중복 선택), 평형 **20·30·40평대**, 급매 기준 **3·5·7·10%**, 자동 스캔 **15분/30분/1시간/수동**
- 국토교통부 **아파트 매매 실거래가 상세 자료 API** + 네이버 **블로그/이미지 검색 API** (키는 폰 `SharedPreferences` 에만 저장, 코드·APK 에 하드코딩 없음)
- **매물 직접 비교**(단지명·전용면적·호가), **네이버 부동산 / 호갱노노 / 평면도·후기 바로가기**
- **테스트용 가상 급매 알림 보내기** — 키 없이 안경 HUD 시험 가능
- 안경 HUD: `[급매 알림]` · 단지명 · 평형/전용면적 · 매물가 · **기준 실거래가(날짜) 대비 얼마/몇% 낮음** · 실거주 후기 한 줄, 상태줄 y=60, 한 번 탭=다음 / 길게=상세 / 두 번 탭=종료, TTS
- 카카오페이 후원 QR

## 검증
- 단위·통합 테스트 **82개 통과**(shared 62, phone 14, glasses 6) — 기간 계산, 지역 코드, 평형 환산, 급매 비교, XML/JSON/블로그 파싱, 프로토콜 왕복, HUD 좌표(480×480~640×640), 스캔→JSON→HUD 통합 시뮬레이션
- 실제 API: 개발 환경의 공공데이터포털 키가 실거래가 API 활용신청 전이라 `SERVICE_KEY_IS_NOT_REGISTERED_ERROR(30)` 응답까지만 확인(https·http 동일). 승인된 키를 폰에 넣으면 동작합니다.
- **실기기(폰·안경) SPP 연결과 안경 시야 확인은 남아 있습니다.**

## 설치
1. 폰에 phone APK 설치 → 블루투스·알림 권한 허용
2. 안경에 glasses APK 설치
3. 폰과 안경을 블루투스로 페어링 → 폰 `매물 찾기 시작` → 안경 앱 실행
4. 폰에서 data.go.kr 키와 네이버 키 저장 → 조건 선택

## 데이터 출처
국토교통부 실거래가 공개시스템 Open API · 네이버 검색 Open API · 안경 연결 구조는 Rokid-Maps / Rokid-Relay 아키텍처를 참고했습니다.
