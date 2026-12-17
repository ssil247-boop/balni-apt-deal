# Balni 부동산 급매 v1.11 (versionCode 12) — 릴리스 노트

> [!WARNING]
> **개인 개발·테스트용 빌드입니다.** 일반 사용자는 다운로드·설치하지 마세요.
> 모든 기기·환경에서 검증되지 않았습니다.

- 폰 APK: `balni-apt-deal-phone-debug.apk`
- 안경 APK: `balni-apt-deal-glasses-debug.apk`
- 서명: v1.10 과 같은 debug 인증서 (SHA-256 `e1044484fa7416eb97bf5f90d2465766775c59e5d20df848bd5679b81d7a8462`)
- 앱이 읽는 표식: `VERSION_CODE=12`, `VERSION_NAME=1.11`

## 무엇이 바뀌었나

1. **네이버부동산 바로가기 링크 교체**
   - 카드의 `네이버부동산` 버튼이 `https://m.land.naver.com/search/result/<지역 단지명>` 으로 열렸는데,
     지금은 쓰지 않는 옛 경로여서 `fin.land.naver.com` 으로 넘어가거나 "검색결과가 없습니다" 화면이 나왔습니다.
   - 현재 정식 주소인 **`https://fin.land.naver.com/search?q=<지역 단지명>`** 로 바꿨습니다.
     예) `https://fin.land.naver.com/search?q=인천 서해구 청라동 두산`
   - 검색어는 v1.6 그대로 `지역 단지명` 이고, 위치를 모르면 단지명만 씁니다.
   - 브라우저 확인: `fin.land.naver.com/search?q=역삼자이` → `단지 1개 · 아파트 역삼자이 서울시 강남구 역삼동` 정상,
     `search?q=서울 강남구 역삼동 역삼자이`(지역+단지명)도 단지 1개를 찾습니다.
   - 옛 `m.land.naver.com/search/result/…` 는 죽은 주소가 아니라 `fin` 으로 리다이렉트되는 별칭이었습니다(같은 날 확인). 그래도 레거시 경로에 기대지 않도록 정식 주소로 바꿉니다.

2. **403 오류 문구 정리**
   - `실거래가 API API 인증 실패(403)` → **`실거래가 API 인증 실패 또는 일일 트래픽 한도 초과(403) — 키·활용신청·일일 한도를 확인하세요`**
   - 원인은 `requestText()` 의 기본 `authLabel = "API"` 와 `"${authLabel} API 인증 실패"` 문구가 겹친 것이었습니다.
     기본값을 `실거래가` 로 바꾸고 문구를 `quotaMessage()` 로 분리해, 네이버·카카오(401/403)도 같은 형식으로 나옵니다.

## 검증

- 전체 테스트 **327개** 통과(shared 222 · phone 86 · glasses 19), 실패 0 — 신규 7개
  - `V111LinkQuotaTest` 6, `DealLinksTest` +1
- `DealLinksTest`·`ProtocolTest`·`DirectDealScanSimulationTest` 의 옛 `m.land` 단언을 `fin` 으로 교체
- 60회 스트레스 시뮬레이션 포함 전수 통과
- 폰·안경 APK `aapt2 dump badging` → 둘 다 `versionCode='12' versionName='1.11'`
- dex 문자열: `fin.land.naver.com` 있음 · `m.land.naver.com` 없음 · `일일 트래픽 한도 초과` 있음

## 미리보기

- 화면 구성 변화는 없습니다(링크 주소·오류 문구만 변경). v1.10 미리보기(`screenshots/preview_phone_v1.png`)를 그대로 씁니다.
