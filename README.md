# 펫생 (PetSaeng)

반려동물 생애주기 통합 플랫폼. 국가동물등록번호를 기준으로 반려동물의 기록을 보호자가 바뀌어도 이어지게 관리한다.

React·TypeScript 프런트엔드와 Java 21·Spring Boot 백엔드로 만든다.

## 로컬 실행

Java 21과 Node.js 24를 사용한다. 새 터미널 두 개에서 아래 명령을 각각 실행한다.

```sh
cd backend
./gradlew bootRun
```

```sh
cd frontend
npm ci
npm run dev
```

브라우저에서 [http://localhost:5173](http://localhost:5173)을 열면 회원 로그인 화면이 뜬다. 운영자 콘솔은 `/operator/login`이다.
Vite는 개발 중 `/api` 요청을 포트 8080의 Spring Boot에 전달한다. 서버 상태는 `GET /api/health`로 확인한다.

## 환경 변수

백엔드는 실행 환경 변수나 프로젝트 맨 위 `.env.nts.properties`(Git에 올리지 않음)에서 읽는다.
프런트엔드 키는 `frontend/.env.local`(Git에 올리지 않음, 예시는 `frontend/.env.example`)에 둔다.

| 변수 | 쓰는 곳 |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL 접속(로컬 기본값은 `compose.yaml`과 같다) |
| `SUPER_ADMIN_LOGIN`, `SUPER_ADMIN_PASSWORD`, `SUPER_ADMIN_NAME` | 최고 관리자 계정을 처음 한 번 만든다 |
| `PORTONE_STORE_ID`, `PORTONE_CHANNEL_KEY`, `PORTONE_API_SECRET` | 회원가입 본인확인 |
| `NTS_SERVICE_KEY` | 업체 가입 사업자등록 확인(국세청) |
| `ANIMAL_REGISTRY_SERVICE_KEY` | 반려동물 등록번호 조회 |
| `PUBLIC_DATA_SERVICE_KEY` | 동물병원 목록 동기화(없으면 위 키를 쓴다) |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | 기록에 물어보기(AI). 모델 기본값 `gemini-3.5-flash`. 무료 등급은 입력이 Google 서비스 개선에 쓰일 수 있어 가상 기록으로만 시연한다 |
| `VITE_KAKAO_JS_KEY` | 업체 찾기 지도(프런트엔드) |

## 빌드 확인

```sh
(cd backend && ./gradlew build)
(cd frontend && npm ci && npm run build)
```

## PostgreSQL

데이터베이스 개발을 시작할 때 Docker 환경에서 `docker compose up -d postgres`를 실행한다.
Compose는 로컬 전용 PostgreSQL을 포트 5432에 띄운다. 접속 설정은 `compose.yaml`에서 확인할 수 있다.
백엔드를 실행하기 전에 PostgreSQL을 시작한다. 배포 시에는 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 서버 환경 변수로 설정한다.

## 구조

```
backend/src/main/java/com/petlifecycle/
├── security/   Spring Security 설정, 회원·운영자 로그인 정보, 운영자 권한, CSRF 토큰 발급
├── member/     회원 로그인, 회원가입, 포트원 본인확인, /api/me
├── operator/   운영자 로그인·비밀번호 변경, 운영자 계정 관리, 최고 관리자 생성
├── business/   사업자 확인, 업체 신청 조회·취소, 운영자 심사, 업체 홈(내 업체·연락처 수정)
├── place/      업체 찾기, 공공데이터 동물병원 동기화, 운영 정보(운영시간·응급), 펫생 직접 등록 업체·합치기
├── reservation/ 예약 요청·변경·취소, 업체 예약 관리, 업체 화면 실시간 알림(SSE)
├── ai/         생성형 AI 호출(AiClient, Gemini 구현)
├── pet/        반려동물 등록·수첩(기록·일정 수정·삭제)·가족 공유·프로필 사진·기록에 물어보기
├── dev/        로컬 bootRun에서만 켜지는 데모 데이터(데모 동물병원 두 곳과 예약)
└── common/     헬스 체크, 정기 작업 설정, 공용 유틸
backend/src/main/resources/db/migration/   Flyway 마이그레이션(DB 공통)
backend/src/main/resources/db/vendor/      DB마다 문법이 다른 마이그레이션(postgresql, 테스트용 h2)

frontend/src/
├── api/          서버 호출. http.ts의 apiFetch가 CSRF 토큰을 붙이고, ApiError가 서버의 오류 문구를 전한다
├── components/   공용 Modal(기본 dialog + Motion), Select(Radix UI), 업체 카드, 운영 정보·예약 폼, 계정 설정
├── lib/          카카오맵 불러오기·주소 좌표 찾기
├── styles/       _colors.scss(모든 색 변수), global.scss
└── pages/        login(로그인·가입), home(보호자: 수첩·내 예약·내 정보), business(업체 콘솔),
                  places(업체 찾기), operator(운영자 콘솔)
```

### 인증과 보안

- Spring Security가 세션 기반으로 인증한다. 회원은 `POST /api/login`(이메일), 운영자는 `POST /api/operator/login`(아이디)으로 로그인하고, 성공하면 기존 세션을 버리고 새 세션을 만든다.
- 로그인 없이 쓰는 API: `/api/health`, `/api/csrf`, `/api/login`, `/api/signup`, `/api/identity-verifications/**`,
  `/api/businesses/**`, `/api/operator/login`, 업체 찾기 조회(`GET /api/places`, `GET /api/places/regions`). 나머지는 로그인이 필요하다(없으면 401).
- `/api/operator/**`는 운영자만, 그 외 `/api/**`는 회원만 쓸 수 있다(아니면 403). 운영자 메뉴는 권한별로 다시 나뉜다(아래 업체 등록 심사 참고).
- 상태를 바꾸는 요청에는 CSRF 토큰이 필요하다. 토큰은 세션에 저장되고, 프런트엔드의 `apiFetch`가 `GET /api/csrf`에서 받아 `X-CSRF-TOKEN` 헤더로 보낸다. 로그인·로그아웃으로 세션이 바뀌어 토큰이 거절되면(응답 헤더 `X-CSRF-Rejected`) 새 토큰으로 한 번 다시 보낸다. 새 API 호출도 `fetch` 대신 `apiFetch`를 쓴다.

### 데이터베이스 마이그레이션

스키마는 Flyway가 관리한다. 스키마를 바꿀 때는 이미 적용된 파일을 고치거나 지우지 말고 다음 번호로 새 파일을 추가한다.
DB마다 문법이 다른 변경은 `db/vendor/postgresql`과 `db/vendor/h2`에 같은 번호로 하나씩 둔다.
Flyway 도입 전부터 쓰던 로컬 DB는 처음 실행할 때 자동으로 기준을 잡고 V1을 적용한다. V1은 `IF NOT EXISTS`로 작성되어 기존 데이터에 영향이 없다.

## 개발 범위(V1.0)

회원 인증, 반려동물 등록·수첩·가족 공유, 업체 가입·심사, 업체 찾기(동물병원)와 운영 정보, 예약(요청·확정·변경·취소),
업체 콘솔, 운영자 콘솔까지 만들었다.
데모 모드, 디지털 신분증, 리뷰, 문자·알림톡 알림은 이어서 만든다.

### 예약

- 보호자는 업체 찾기에서 펫생 인증 병원에 예약을 요청한다. 병원은 진료·건강검진·예방접종 중에서 고르고, 진료면 증상을 적는다.
- 업체 예약 목록의 보호자 번호는 회원의 지금 번호다. 보호자는 내 정보에서 다시 본인확인해 번호를 바꾼다(가입할 때와 같은 사람(CI)일 때만).
- 상태: 확인 중(requested) → 확정(confirmed) / 거절(declined) / 취소(canceled). 보호자가 시각을 바꾸면 다시 확인 중이 되고,
  업체가 바꾸면 보호자에게 제안이 가고 보호자가 수락해야 확정된다(`changed_by`, 바꾸기 전 시각을 남긴다). 응답 없이 시각이 지난 요청은 지난 예약으로 넘어간다.
- 공휴일: 공공데이터포털 '한국천문연구원_특일 정보'에서 올해·내년 공휴일(설·추석 연휴, 대체·임시공휴일 포함)을 매일 받아 `public_holidays`에 둔다.
  키가 없거나 API가 안 되면 날짜가 고정된 공휴일만 넣는다. 업체는 공휴일을 평소대로·휴진·시간 따로 중에서 고르고, 영업 중 표시와 예약 칸에 반영된다.
- 병원 예약은 칸(슬롯)으로 받는다. 병원이 예약 단위(기본 30분)와 한 칸에 받는 수(기본 1건)를 정하고, 운영 관리의 휴진 달력에서 날짜를 골라 그날 휴진할 시간 칸을 고른 뒤 저장한다.
  확정된 예약과 확인 중인 요청이 자리를 차지하며, 다 찬 칸과 막은 시간·운영시간 밖은 보호자가 고를 수 없다. 서버도 요청·변경 때 같은 규칙으로 한 번 더 확인한다(`reservation_settings`, `reservation_blocks`).
- 업체는 전화·네이버 등으로 받은 예약도 직접 추가해 한곳에서 관리한다(`source`). 업종 규칙은 `ReservationKind`에 모여 있다.
- 확정된 예약은 보호자 수첩의 다가오는 일정에 함께 보인다(복사하지 않고 예약 표에서 읽는다).
- 보호자가 요청·변경·취소하면 업체 화면에 SSE(`GET /api/me/businesses/{사업자번호}/reservations/events`)로 바로 알린다.
  업체가 확정·거절·변경·취소하면 보호자(와 함께 돌보는 가족) 화면에도 SSE(`GET /api/me/reservations/events`)로 알려 바로 바뀐다.
  연결은 서버 메모리에 있으므로 서버를 여러 대로 늘리면 Redis pub/sub 등으로 서버끼리 전달해야 한다.

### 기록에 물어보기(AI)

- 보호자 수첩에서 반려동물의 기록·일정, 확정 예약, 특이사항을 근거로 질문한다(`POST /api/pet-notebook/pets/{id}/questions`).
- 서버가 읽기 권한을 먼저 확인하고(없으면 AI를 부르지 않는다), 그 반려동물의 자료에만 id를 붙여 넘긴다.
- AI는 답과 근거 id를 JSON으로 돌려준다. 서버는 실제로 넘긴 자료의 id만 남기고, 근거가 하나도 없으면 답 대신 "찾지 못했어요"를 보여 준다.
- AI 호출은 `AiClient` 인터페이스 뒤에 있어 회사를 바꿀 수 있다(지금은 `GeminiClient`). 회원마다 1분에 5번까지 묻는다.

## KG이니시스 본인확인 테스트

포트원 관리자 콘솔에서 만든 KG이니시스 통합인증 테스트 채널을 사용한다.
`PORTONE_*` 환경 변수 세 개(위 표)를 설정한 뒤 백엔드를 다시 실행한다.

- `PORTONE_STORE_ID`: 포트원 Store ID
- `PORTONE_CHANNEL_KEY`: KG이니시스 통합인증 테스트 채널의 전체 채널 키
- `PORTONE_API_SECRET`: 포트원 V2 API Secret

채널 설정 화면의 KG이니시스 `apikey`는 Spring Boot에 입력하는 V2 API Secret과 별개다.
API Secret은 로컬 실행 환경에만 설정하고 공유 실행 구성이나 Git에 저장하지 않는다.
개발 화면은 프런트엔드 주소의 `/signup`에서 확인한다.
이메일 가입에서는 본인확인 뒤 가입하기를 누르면 회원 계정이 PostgreSQL에 저장된다. 서버는 세션에 보관된 인증 요청 ID로 포트원 결과를 다시 조회하고, CI 해시의 고유 제약으로 중복 가입을 차단한다. 이메일 로그인은 저장된 비밀번호 해시와 대조한다. 소셜 가입은 미리보기다.

### 업체 가입

업체 가입에서 업체명, 사업자등록번호, 대표자명, 개업일, 업체 전화번호, 주소와 유형을 입력한다.
백엔드 실행 환경에 공공데이터포털의 국세청 사업자등록정보 API 일반 인증키(Decoding)를
`NTS_SERVICE_KEY`로 설정하면 사업자 상태를 조회할 수 있다.
업체 가입에서는 계속사업 상태와 사업자등록번호·대표자명·개업일의 일치 여부를 확인한다.
서버는 확인 결과를 같은 세션에 30분간 보관하고, 가입 요청 시 그 값이 그대로인지 검사한다.
업종은 하나만 고른다. 동물병원은 공공데이터(행정안전부 인허가) 목록에서 자기 병원을 고르면 업체명·주소·전화번호가 채워지고,
목록에 없으면(막 개업 등) 사업자등록증(jpg·png·pdf, 5MB 이하, `business_documents`)을 올린다.
운영자는 가입 심사에서 고른 병원과의 비교표나 사업자등록증을 보고 승인하며, 승인하면 그 병원이 업체 찾기에서 펫생 등록 업체로 표시된다.
가입 시 본인확인한 회원과 업체 등록 신청을 함께 저장한다. 업체 등록 신청의 초기 상태는 확인 중이며, 신청자는 로그인 후 자신의 신청 상태를 볼 수 있다.

### 운영자 콘솔

운영자는 회원과 따로 `/operator/login`에서 아이디·비밀번호로 로그인한다(`operators` 테이블).

- **최고 관리자**: 하나만 있다. 서버를 처음 켤 때 `SUPER_ADMIN_LOGIN`, `SUPER_ADMIN_PASSWORD`(선택: `SUPER_ADMIN_NAME`)로
  만들어지고, 이미 있으면 설정값을 바꿔도 그대로다. 모든 권한을 가지며, 다른 누구도 최고 관리자를 고치거나 지울 수 없다.
- **권한**: `business_review`(업체 등록 심사), `place_info`(업체 운영 정보), `operator_admin`(운영자 관리). 메뉴별 URL을 서버가 막는다.
- **운영자 관리**(`/operator/accounts`): 최고 관리자와 `operator_admin`을 가진 운영자가 쓴다(`OperatorAccountPolicy`).
  - 최고 관리자는 다른 모든 운영자를 추가·수정·삭제하고 권한을 바꾼다.
  - `operator_admin`을 가진 운영자는 일반 운영자를 관리하되 자기가 가진 권한만 주거나 뺀다. `operator_admin`은 최고 관리자만 준다.
  - 같은 관리 권한을 가진 사람끼리(자기 포함)는 이름·부서·직급·직책·연락처만 고칠 수 있다. 권한·사용 여부·비밀번호·삭제는 못 한다.
  - 목록 응답의 `access`가 보는 사람 기준으로 할 수 있는 일을 알려 주고, 화면은 그에 맞춰 버튼을 보여 준다.
- **새 운영자**: 임시 비밀번호로 처음 로그인하면 비밀번호를 바꿔야 메뉴를 쓸 수 있다.
- **삭제**: 업체 심사·운영 정보에 "누가 했는지"가 남아 있어서 행을 지우지 않고 `deleted_at`만 표시한다. 목록에서 빠지고 로그인할 수 없으며, 그 아이디는 다시 쓰지 않는다.
- 권한을 바꾸거나 계정을 끄면 이미 로그인한 세션에도 다음 요청부터 반영된다(`OperatorSessionFilter`).
- 운영자 세션으로는 회원 API를, 회원 세션으로는 운영자 API를 쓸 수 없다.
- 운영자 비밀번호는 10자 이상이고 아이디를 넣을 수 없다. 로컬 개발용 최고 관리자(예: admin / 0000)만 예외로 경고만 남긴다.
  **배포 환경에는 긴 비밀번호를 설정하거나, 첫 로그인 뒤 비밀번호 변경 메뉴에서 바꾼다.**

업체 등록 심사(`/operator`)에서 신청을 확인하고 승인 또는 반려한다.
반려 사유는 신청자에게 표시되며, 승인·반려를 완료한 신청은 다시 처리할 수 없다.

### 반려동물 등록

수첩에서 국가동물등록번호를 확인한 뒤 강아지 프로필을 등록한다. 중성화 여부는 조회값을 기본으로 표시하며 보호자가 등록 시점과 이후에 수정할 수 있다.
농림축산검역본부 동물등록 정보조회 서비스(공공데이터포털 데이터 ID 15098913)의 일반 인증키(Decoding)를
백엔드 실행 환경의 `ANIMAL_REGISTRY_SERVICE_KEY`에 설정한다.
본인확인 과정에서 저장한 회원 이름과 생년월일(YYMMDD)을 함께 보내 동물등록번호를 조회한다. 응답에 일치하는 동물등록번호가 있을 때만 등록하며, 소유자 성명이 포함되면 본인확인 이름과도 비교한다. 조회된 이름, 생년월일, 성별, 품종, 중성화 여부는 프로필에 자동 입력한다.
기존에 등록번호 없이 만든 수첩과 그 기록은 조회할 수 있다.

### 업체 찾기

`/places`에서 로그인 없이 업체를 지도와 목록으로 찾는다. 업종(병원·미용실·호텔·유치원)을 같은 `places` 테이블에 담고,
지금은 동물병원만 켜 두었다(프론트 `src/api/places.ts`의 `enabled`).

- 데이터: 행정안전부 동물병원 조회서비스(공공데이터포털). 인증키를 `PUBLIC_DATA_SERVICE_KEY`에 설정한다.
  비어 있으면 같은 계정 키인 `ANIMAL_REGISTRY_SERVICE_KEY`를 쓴다.
- 동기화: 서버 시작 시 마지막 동기화가 20시간 넘었으면, 그리고 매일 04:10(KST)에 전국 약 1만 건을 페이지마다(서버가 한 페이지 100건까지 준다) 받아
  관리번호로 덮어쓴다(약 108회 호출, 하루 한도 500회. 다 못 받으면 저장하지 않는다). 영업 상태가 아니면 검색에서 뺀다.
- 좌표: 원본은 EPSG:5174(중부원점, Bessel)라 `KoreanTmCoordinates`에서 WGS84 위경도로 바꾼다(PROJ와 10cm 이내).
- API: `GET /api/places?category=hospital` 에 아래 중 하나 이상을 붙인다. 최대 200건.
  - 지도 범위 `swLat&swLng&neLat&neLng`: 지도 가운데에서 가까운 순
  - 내 주변 `lat&lng&radius`(m, 100~20000): 반경을 감싸는 사각형으로 DB에서 줄이고, 하버사인 거리로 원 밖을 버린 뒤 거리순. 각 업체에 `distanceMeters`를 준다
  - 지역 `region1&region2`: 주소에서 뽑아 저장한 시·도/시·군·구(옛 도 이름은 새 이름으로 맞춤, "수원시 장안구"처럼 구까지)
  - 검색어 `q`: 이름·주소
- 지역 메뉴: `GET /api/places/regions?category=hospital` — 업체가 있는 시·도와 시·군·구, 건수.
- 화면은 마지막으로 본 지도 위치를 브라우저에 기억한다. 위치 권한은 https나 localhost에서만 동작한다.
- 지도: 카카오맵 JavaScript 키를 `frontend/.env.local`의 `VITE_KAKAO_JS_KEY`에 둔다. 없으면 목록 검색만 보인다.
- 업체 가입이 승인되고 `businesses.place_id`가 연결되면 "펫생 인증"으로 표시한다.
- 운영 정보: 공공데이터에 없는 운영시간·24시간·야간·응급 진료는 운영자가 `/operator/places`에서 확인해 넣는다
  (`place_details`, 요일별 `place_hours`). 출처(운영자 확인/업체 직접 입력)와 확인일을 같이 저장해 화면에 보여 준다.
  "지금 영업 중"은 한국 시간으로 계산하고, 자정을 넘기는 영업(18:00~02:00)과 휴게시간을 반영한다. 공휴일은 반영하지 않는다.
  찾기 화면에서 `openNow`, `open24Hours`, `nightCare`, `emergency` 필터로 거를 수 있다.
