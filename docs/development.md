# 개발 문서

실행 설정, 코드 구조, 인증, DB 마이그레이션을 정리한다. 소개는 [README](../README.md)에 있다.

## 로컬 주소

- 회원 화면: `http://localhost:5173`, 운영자 콘솔: `/operator/login`
- Vite는 개발 중 `/api` 요청을 포트 8080의 Spring Boot에 전달한다. 서버 상태는 `GET /api/health`로 확인한다.

## 환경 변수

백엔드는 실행 환경 변수나 프로젝트 맨 위 `.env.nts.properties`(Git에 올리지 않음)에서 읽는다.
프런트엔드 키는 `frontend/.env.local`(Git에 올리지 않음, 예시는 `frontend/.env.example`)에 둔다.

| 변수 | 쓰는 곳 |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL 접속(로컬 기본값은 `compose.yaml`과 같다) |
| `SUPER_ADMIN_LOGIN`, `SUPER_ADMIN_PASSWORD`, `SUPER_ADMIN_NAME` | 최고 관리자 계정을 처음 한 번 만든다 |
| `PORTONE_STORE_ID`, `PORTONE_CHANNEL_KEY`, `PORTONE_API_SECRET` | 회원가입·휴대폰 번호 변경·아이디 찾기·비밀번호 재설정·탈퇴한 계정 복구 본인확인 |
| `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET` | 카카오 로그인([등록 방법](#카카오네이버구글-로그인)) |
| `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET` | 네이버 로그인([등록 방법](#카카오네이버구글-로그인)) |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | 구글 로그인([등록 방법](#카카오네이버구글-로그인)) |
| `NTS_SERVICE_KEY` | 업체 가입 사업자등록 확인(국세청) |
| `ANIMAL_REGISTRY_SERVICE_KEY` | 반려동물 등록번호 조회 |
| `PUBLIC_DATA_SERVICE_KEY` | 동물병원 목록 동기화(없으면 위 키를 쓴다) |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | 기록에 물어보기(AI). 모델 기본값 `gemini-3.5-flash-lite`(늦거나 붐비면 `gemini-3.5-flash`). 무료 등급은 입력이 Google 서비스 개선에 쓰일 수 있어 질문 창과 개인정보처리방침에 알린다 |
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
├── member/     회원 로그인, 카카오·네이버·구글 로그인, 회원가입, 포트원 본인확인, 아이디 찾기·비밀번호 재설정, 탈퇴·복구, /api/me
├── operator/   운영자 로그인·비밀번호 변경, 운영자 계정 관리, 최고 관리자 생성
├── business/   사업자 확인, 업체 신청 조회·취소, 운영자 심사, 업체 홈(내 업체·연락처 수정)
├── place/      업체 찾기, 공공데이터 동물병원 동기화, 운영 정보(운영시간·응급), 펫생 직접 등록 업체·합치기
├── reservation/ 예약 요청·변경·취소, 업체 예약 관리, 업체 화면 실시간 알림(SSE)
├── ai/         생성형 AI 호출(AiClient, Gemini 구현)
├── pet/        반려동물 등록·수첩(기록·일정 수정·삭제)·가족 공유·프로필 사진·기록에 물어보기
├── trial/      가입 없이 둘러보는 체험 계정(가상 데이터, 체험 로그인, 할 수 있는 일 제한)
├── dev/        로컬 bootRun에서만 켜지는 데모 데이터(데모 동물병원 두 곳과 예약)
└── common/     헬스 체크, 정기 작업 설정, 공용 유틸
backend/src/main/resources/db/migration/   Flyway 마이그레이션(DB 공통)
backend/src/main/resources/db/vendor/      DB마다 문법이 다른 마이그레이션(postgresql, 테스트용 h2)

frontend/src/
├── api/          서버 호출. http.ts의 apiFetch가 CSRF 토큰을 붙이고, ApiError가 서버의 오류 문구를 전한다
├── components/   공용 Modal(기본 dialog + Motion), Select(Radix UI), 업체 카드, 운영 정보·예약 폼, 계정 설정
├── lib/          카카오맵 불러오기·주소 좌표 찾기
├── styles/       _colors.scss(모든 색 변수), global.scss
└── pages/        login(로그인·가입), home(보호자: 수첩·내 예약·설정), business(업체 콘솔),
                  places(업체 찾기), operator(운영자 콘솔), privacy(개인정보처리방침)
```

## 인증과 보안

- Spring Security가 세션 기반으로 인증한다. 회원은 `POST /api/login`(이메일), 운영자는 `POST /api/operator/login`(아이디)으로 로그인하고, 성공하면 기존 세션을 버리고 새 세션을 만든다.
- 로그인 없이 쓰는 API: `/api/health`, `/api/csrf`, `/api/login`, `/api/signup`, `/api/identity-verifications/**`, `/api/account-recovery/**`, `/api/social-login/**`,
  `/api/businesses/**`, `/api/operator/login`, 업체 찾기 조회(`GET /api/places`, `GET /api/places/regions`). 나머지는 로그인이 필요하다(없으면 401).
- `/api/operator/**`는 운영자만, 그 외 `/api/**`는 회원만 쓸 수 있다(아니면 403). 운영자 메뉴는 권한별로 다시 나뉜다([기능 상세의 운영자 콘솔](features.md#운영자-콘솔) 참고).
- 상태를 바꾸는 요청에는 CSRF 토큰이 필요하다. 토큰은 세션에 저장되고, 프런트엔드의 `apiFetch`가 `GET /api/csrf`에서 받아 `X-CSRF-TOKEN` 헤더로 보낸다. 로그인·로그아웃으로 세션이 바뀌어 토큰이 거절되면(응답 헤더 `X-CSRF-Rejected`) 새 토큰으로 한 번 다시 보낸다. 새 API 호출도 `fetch` 대신 `apiFetch`를 쓴다.

## 개인정보처리방침

`/privacy`에서 로그인 없이 열린다(`pages/privacy/PrivacyPage.tsx`). 구글 로그인 동의 화면에도 이 주소를 등록한다.

- 보호책임자, 이메일, 서버와 데이터베이스가 있는 나라, 시행일은 `privacyInfo.ts`에 적는다. 비어 있으면 화면에 `입력 필요`로 보이므로 배포 전에 모두 채운다.
- 모으는 정보, 보내는 곳(외부 API 포함), 보관 기간, 쿠키가 바뀌면 글도 함께 고친다.

## 데이터베이스 마이그레이션

스키마는 Flyway가 관리한다. 스키마를 바꿀 때는 이미 적용된 파일을 고치거나 지우지 말고 다음 번호로 새 파일을 추가한다.
DB마다 문법이 다른 변경은 `db/vendor/postgresql`과 `db/vendor/h2`에 같은 번호로 하나씩 둔다.
Flyway 도입 전부터 쓰던 로컬 DB는 처음 실행할 때 자동으로 기준을 잡고 V1을 적용한다. V1은 `IF NOT EXISTS`로 작성되어 기존 데이터에 영향이 없다.

## KG이니시스 본인확인 테스트

포트원 관리자 콘솔에서 만든 KG이니시스 통합인증 테스트 채널을 사용한다.
`PORTONE_*` 환경 변수 세 개(위 표)를 설정한 뒤 백엔드를 다시 실행한다.

- `PORTONE_STORE_ID`: 포트원 Store ID
- `PORTONE_CHANNEL_KEY`: KG이니시스 통합인증 테스트 채널의 전체 채널 키
- `PORTONE_API_SECRET`: 포트원 V2 API Secret

채널 설정 화면의 KG이니시스 `apikey`는 Spring Boot에 입력하는 V2 API Secret과 별개다.
API Secret은 로컬 실행 환경에만 설정하고 공유 실행 구성이나 Git에 저장하지 않는다.
개발 화면은 프런트엔드 주소의 `/signup`에서 확인한다.
이메일 가입에서는 본인확인 뒤 가입하기를 누르면 회원 계정이 PostgreSQL에 저장된다. 서버는 세션에 보관된 인증 요청 ID로 포트원 결과를 다시 조회하고, CI 해시의 고유 제약으로 중복 가입을 차단한다. 이메일 로그인은 저장된 비밀번호 해시와 대조한다.

## 아이디 찾기와 비밀번호 재설정

로그인하지 않고 `/find-account`, `/reset-password`에서 한다. 회원가입과 같은 본인확인을 쓰고, 가입할 때 저장한 CI 해시로 회원을 찾는다(휴대폰 번호가 바뀌어도 찾는다).

1. 본인확인(`/api/identity-verifications/start`, `complete`)
2. `POST /api/account-recovery/account`: 가입 이메일을 돌려주고, 세션에 재설정 권한을 10분 동안 둔다. 가입한 계정이 없으면 404
3. `POST /api/account-recovery/password`: 새 비밀번호를 저장한다. 권한은 한 번만 쓸 수 있고, 없거나 지났으면 428

재설정하면 `members.session_version`이 올라간다. `MemberSessionFilter`가 회원 요청마다 세션에 담긴 값과 비교해, 전에 로그인한 세션을 모두 끊는다.
소셜로 가입해 비밀번호가 없는 회원은 같은 화면에서 비밀번호를 처음 만든다. 만들어도 소셜 로그인은 그대로 쓴다.

## 회원 탈퇴와 복구

내 정보(업체는 업체 정보)의 `회원 탈퇴`에서 `/withdraw`로 간다. 규칙은 `MemberWithdrawal` 한곳에 있다([기능 상세](features.md#회원-탈퇴) 참고).

1. `GET /api/me/withdrawal`: 화면에 보일 내용(내 반려동물과 가족, 취소될 예약 수, 업체 여부)
2. `POST /api/me/withdrawal/verify`: 비밀번호나 휴대폰 본인확인으로 다시 확인한다. 10분 동안 탈퇴할 수 있다.
3. `POST /api/me/withdrawal`: 탈퇴하고 로그아웃한다. 확인한 지 10분이 지났으면 428, 승인된 업체가 있으면 409

- 탈퇴하면 `members.delete_after`에 30일 뒤를 적고 `session_version`을 올려 모든 기기에서 로그아웃시킨다. 이 값이 있는 회원은 어떤 방법으로도 로그인할 수 없다(`MemberSignIn`이 410).
- 서버가 켜지고 1분 뒤, 그리고 한 시간마다 기한이 지난 회원을 지운다. 무료 서버가 잠들어 있으면 다음에 켜질 때 지운다.
- `/restore-account`에서 본인확인하고 `POST /api/account-recovery/restore`를 부르면 되살리고 로그인시킨다.
- **`members`를 가리키는 표를 새로 만들면 `MemberWithdrawal.delete`에도 더한다.** 빠뜨리면 외래 키 때문에 삭제가 실패하고 서버 로그에 남는다.

## 카카오·네이버·구글 로그인

가입할 때 본인확인은 소셜 가입에서도 꼭 한다. 실명·생년월일·휴대폰 번호는 본인확인에서, 회원번호와 이메일은 소셜 업체에서 받는다. 아래는 카카오 기준이고 네이버와 구글도 같다(주소만 `/login/naver`, `/login/google`).

1. `POST /api/social-login/start`: 카카오 로그인 주소를 받아 이동한다. 서버는 `state`를 세션에 둔다.
2. 카카오가 화면의 `/login/kakao`로 돌려보내면 `POST /api/social-login/complete`를 부른다. 서버가 코드로 회원번호를 확인하고, `member_social_accounts`에 연결된 회원이면 바로 로그인한다.
3. 처음이면 `/signup/social`에서 본인확인하고 `POST /api/social-login/finish`를 부른다. 같은 사람(CI 해시)이 이미 회원이면 그 계정에 연결하고, 아니면 비밀번호 없는 회원(`password_hash`가 NULL)으로 가입시킨다. 카카오에서 이메일을 못 받았거나 다른 회원이 쓰는 이메일이면 직접 입력받는다.

- 이메일이 같다는 이유만으로는 기존 계정에 연결하지 않는다.
- 회원마다 카카오, 네이버, 구글 계정을 하나씩 연결할 수 있다. 다른 카카오 계정으로 다시 본인확인하면 그 계정으로 바뀐다.
- 받은 토큰은 저장하지 않는다. 업체가 거절하면 서버 로그에 이유를 남긴다(카카오는 `KOE...` 코드).
- 키가 없는 업체의 버튼은 누르면 준비 중이라고 나온다.
- 다른 업체를 더할 때는 `SocialProvider`를 구현한 컴포넌트, 화면의 `SocialProviderId`와 `socialProviders`, `/login/{업체}` 경로를 추가한다.

카카오디벨로퍼스 설정(지도에 쓰는 앱을 같이 쓴다):

- [카카오 로그인] > [사용 설정]을 ON으로 바꾼다.
- [앱] > [플랫폼 키] > [REST API 키]의 카카오 로그인 리다이렉트 URI에 `http://localhost:5173/login/kakao`와 `https://petsaeng.vercel.app/login/kakao`를 등록한다.
- 같은 곳의 REST API 키와 클라이언트 시크릿을 `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET`에 넣는다. 지도에 쓰는 JavaScript 키와 다르다.
- 이메일은 개인 개발자 비즈 앱으로 바꾼 뒤 [카카오 로그인] > [동의항목]에서 켠다. 켜지 않아도 동작하며, 가입할 때 이메일을 직접 입력받는다.

네이버 개발자센터 설정:

- [애플리케이션 등록]에서 네이버 로그인을 고르고, 제공 정보는 연락처 이메일 주소만 필수로 한다.
- PC 웹 환경에 서비스 URL `https://petsaeng.vercel.app`과 Callback URL `http://localhost:5173/login/naver`, `https://petsaeng.vercel.app/login/naver`를 등록한다.
- Client ID와 Client Secret을 `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`에 넣는다.
- 검수를 통과하기 전에는 등록한 사람과 테스터 아이디만 로그인할 수 있다. 그래서 Render에는 검수를 통과한 뒤에 키를 넣는다.

구글 클라우드 콘솔 설정:

- OAuth 클라이언트를 웹 애플리케이션으로 만들고, 승인된 리디렉션 URI에 `http://localhost:5173/login/google`과 `https://petsaeng.vercel.app/login/google`을 등록한다.
- 클라이언트 ID와 클라이언트 보안 비밀번호를 `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`에 넣는다.
- 요청하는 범위는 `openid`와 `email`뿐이다. 게시 상태가 테스트면 등록한 테스트 사용자만 로그인할 수 있어, 배포할 때는 프로덕션으로 바꾼다.

## 배포

화면은 Vercel(`frontend`), 백엔드는 Render(`backend/Dockerfile`), 데이터베이스는 Neon(PostgreSQL)에 둔다.

- 백엔드는 `prod` 프로필로 켜지고 설정은 `application-prod.properties`에 있다. `DB_URL`은 `jdbc:postgresql://`로 시작하는 주소를 쓴다.
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`가 없으면 서버가 켜지지 않는다. 데모 데이터는 로컬 `bootRun`에서만 들어간다.
- 화면과 API가 같은 주소를 쓰도록 `frontend/vercel.json`에서 `/api` 요청을 백엔드로 넘긴다. 세션 쿠키와 CSRF 토큰이 로컬과 똑같이 동작한다.
- 무료 서버는 접속이 없으면 잠든다. 화면이 열리면 `/api/health`로 깨우고, 오래 걸리면 안내를 띄운다(`ServerWakeNotice`).

## 체험 계정

로그인 화면에서 비밀번호 없이 보호자·병원·운영자로 들어간다(`POST /api/trial/login`). `petsaeng.trial.enabled=false`면 끈다.

- 데이터는 `TrialData`가 오늘 날짜를 기준으로 만든다. 서버가 켜질 때, 그리고 되돌린 지 1시간이 지난 뒤 누가 체험을 시작할 때 처음 상태로 되돌린다(20분 안에 다른 사람이 썼으면 미룬다).
- `TrialGuardFilter`가 할 수 있는 변경만 허용한다. **새 기능에 변경 API(POST·PUT·DELETE)를 더하면 `MEMBER_CHANGES`에도 더해야 체험에서 쓸 수 있다.** 조회는 따로 더하지 않아도 된다.
- 운영자 체험은 보기만 하고, 가입 심사에서는 체험용 업체만, 운영자 관리에서는 가상 운영자만 보인다.
- 기록 넘겨주기는 체험 회원끼리만 된다. 보호자 체험 화면에는 가상의 다른 보호자가 보낸 알림이 있어 넘겨받는 것도 해 볼 수 있다.
- AI 질문은 체험 계정 전체를 합쳐 하루 50번까지다.
- 새 기능을 보여 줄 가상 데이터는 `TrialData`에 더한다.
