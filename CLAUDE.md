# shareSound
음원(트랙)을 올리고 공유하며, 노래 부른 영상(클립)도 올릴 수 있는 웹·앱 서비스. 트랙과 클립은 탭으로 분리해 보여준다.

## 명령어
- DB 실행: `docker compose up -d db` (호스트 포트 15432. 다른 프로젝트와 겹치지 않게 골랐다)
- 백엔드 실행(개발): `cd backend && SPRING_PROFILES_ACTIVE=dev ./gradlew bootRun` (dev 프로파일이 개발용 JWT 비밀키와 `/api/auth/dev` 로그인을 켠다)
- 백엔드 테스트: `cd backend && ./gradlew test`
- 백엔드 테스트(PostgreSQL): `docker exec sharesound-db-1 createdb -U sharesound sharesound_test` 한 번 뒤 `cd backend && TEST_DB_URL=jdbc:postgresql://localhost:15432/sharesound_test ./gradlew test`. 기본(H2)과 같은 테스트 전체를 돈다. CI는 둘 다 돈다. 개발 DB `sharesound`를 주지 않는다(시험 데이터가 쌓인다)
- 웹 실행: `cd web && npm run dev` (백엔드가 떠 있어야 한다. 주소는 `BACKEND_URL`, 기본 `http://localhost:8080`. 처음에는 `npm install`)
- 웹 타입 생성: `cd web && npm run gen:api` (`docs/openapi.json`이 바뀌면 다시 만들어 함께 커밋. `npm run gen:api:check`가 어긋남을 잡는다)
- 웹 테스트: `cd web && npm test`
- 앱 실행: `cd mobile && npm start` (Expo Go로 연다. iOS 시뮬레이터는 `npm run ios`. 백엔드 주소는 `EXPO_PUBLIC_API_ORIGIN`, 기본 `http://localhost:8080`. 처음에는 `npm install`)
- 앱 테스트: `cd mobile && npm test`. 번들 확인: `npm run export`
- 앱 타입 생성: `cd mobile && npm run gen:api` (웹과 같은 `docs/openapi.json`에서. `npm run gen:api:check`)
- 앱 토큰 생성: `cd mobile && npm run gen:tokens` (`web/src/styles/tokens.css`가 바뀌면 다시 만들어 함께 커밋. `npm run gen:tokens:check`)
- 훅 켜기(클론마다 한 번): `git config core.hooksPath .githooks`. 커밋 전에 비밀값, `.env`, 비밀키 파일, 업로드 저장소 파일을 막는다. 의도한 자리표시값은 줄 끝에 `secret-ok`. 훅을 고치면 `bash .githooks/pre-commit.test.sh`로 시험한다(CI도 돌린다).
- API 스펙 갱신(API 모양을 바꿨을 때): `cd backend && ./gradlew test -Popenapi.update --tests '*OpenApiSpecTest'` 후 `docs/openapi.json`을 함께 커밋한다.
- 프론트 린트/타입체크: `npm run lint && npm run typecheck` (web, mobile 각각)

## 구조
- `backend/`: Java 21 + Spring Boot API 서버. 기능별 패키지(`user/`, `auth/`, `track/`, `clip/`, `storage/`)와 공용 패키지(`media/` ffmpeg 실행, `worker/` 처리 큐, `common/`). 스키마는 Flyway(`db/migration`)로만 바꾼다.
- `web/`: 웹 프론트 (TypeScript, Next.js). 읽기 화면, 로그인, 업로드와 처리 상태, 프로필 수정까지 구현
- `mobile/`: 앱 프론트 (TypeScript, React Native Expo, expo-router). 뼈대와 트랙 목록까지 구현(3-0)
- 상세 아키텍처: @docs/architecture.md
- 웹과 앱이 공유하는 API 타입은 한 곳에서 관리하고 중복 정의하지 않는다. 원본은 `docs/openapi.json`(백엔드 코드에서 생성, 테스트가 일치를 확인)이고, 프론트 타입은 여기서 생성한다.

## 도메인 원칙
- 트랙과 클립은 별도 모델로 둔다. 재생기, 길이 제한, 처리 방식이 달라서 `type` 컬럼으로 합치지 않는다.
- 클립은 `trackId`(부른 곡)를 비워 둘 수 있다. 곡을 지워도 클립은 남는다.
- UI에서 음원은 청록 파형, 영상은 코랄 세로 포스터로 구분한다.

## MVP 범위
- 포함: 로그인, 트랙 업로드와 재생, 클립 업로드(최대 60초, 방향은 강제하지 않음), 트랙/클립 탭, 공유 링크
- 제외: 댓글, 좋아요, 팔로우, 검색, 알림, 추천

## 인증
- 소셜 로그인(Google, Kakao) 후 서버가 JWT를 발급한다. 자세한 흐름은 @docs/architecture.md.
- 운영 환경변수: `JWT_SECRET`, `GOOGLE_CLIENT_ID`, `KAKAO_APP_ID`. 값은 코드나 저장소에 넣지 않는다.
- `dev` 프로파일은 운영에서 켜지 않는다. 개발용 로그인(`/api/auth/dev`)은 인증 없이 사용자를 만든다.
- 웹 환경변수는 `web/src/lib/env.ts`에서만 읽고, 목록은 `docs/architecture.md`의 "환경변수(웹)" 표에 있다(`env.test.ts`가 둘을 맞춘다). 새 변수는 두 곳에 함께 추가한다. `NEXT_PUBLIC_`로 시작하는 변수만 브라우저에 들어가고 빌드 때 고정된다.
- 웹 `DEV_LOGIN=true`일 때만 개발용 로그인(`/login` 버튼, `/auth/dev` 중계)이 열린다. 기본 꺼짐, 운영에서는 켜지 않는다. 업로드 출처 `NEXT_PUBLIC_API_ORIGIN`은 백엔드 `CORS_ALLOWED_ORIGINS`와 맞춘다.

## 업로드
- 클립 영상은 mp4, mov, webm을 받아 항상 H.264 mp4(최대 720p)로 변환하고 썸네일을 서버가 만든다. 소리 없는 영상, 60초 초과, 4K 초과는 거절한다. 처리 방식은 트랙과 같다(`PROCESSING`으로 시작, 공개 목록은 `READY`만).
- 업로드한 음원은 `PROCESSING`으로 시작하고 워커가 변환과 파형 계산 뒤 `READY`로 바꾼다. wav는 m4a(AAC)로 바뀌고, m4a는 다시 인코딩 없이 moov만 앞으로 옮기며, 원본은 지워진다. 공개 목록은 `READY`만 보여준다. 길이와 파형은 서버가 정한다.
- 로컬에 `ffmpeg`와 `ffprobe`가 필요하다(`brew install ffmpeg`). 없으면 업로드가 503이고, 실제 ffmpeg 테스트(`FfmpegPipelineTest`, `FfmpegVideoPipelineTest`, `FfmpegClipEndToEndTest`)는 건너뛴다.
- 트랙과 클립의 상태를 바꾸는 DB 갱신은 모두 조건부(`status = PROCESSING`일 때만)로 쓴다. 워커는 재실행과 동시 실행에도 안전해야 한다.
- 재생 수와 조회 수는 `PlayCounter`를 거쳐서만 올린다(보는 사람 1시간 1번, IP 1시간 10번, 웹은 5초 재생 후). Next는 `X-Forwarded-For`를 붙이지 않으므로 운영에서는 웹 서버 앞 중계가 붙이고, `TRUSTED_PROXIES`는 백엔드에 직접 붙는 주소로 정한다.
- 변환 비교: `scripts/compare-audio.sh <wav>`.
- 트랙 음원은 mp3, wav, m4a. 커버는 jpg, png, webp. 형식은 확장자와 파일 앞부분을 모두 확인한다.
- 저장 키의 확장자는 사용자가 준 이름이 아니라 확인된 형식에서 정한다. 클라이언트의 Content-Type은 믿지 않는다.

## 규칙 및 금지 사항
- `.env` 및 비밀키 파일은 직접 수정하지 않는다. `.env` 관련 파일(`.env.example` 포함)은 커밋하지 않는다.
- 요청 범위를 벗어난 파일은 수정하지 않는다.
- API 계약(요청/응답 모양)을 바꾸면 백엔드와 웹, 앱을 같은 작업에서 함께 맞추고 `docs/openapi.json`도 갱신한다.
- DB 스키마를 바꿀 때는 기존 마이그레이션을 고치지 않고 새 `V<번호>__*.sql`을 추가한다.
- 프론트는 TypeScript만 쓰고 `any`를 쓰지 않는다. 스타일의 색, 간격, 크기는 `web/src/styles/tokens.css`의 CSS 변수로만 정하고 컴포넌트 CSS에 직접 쓰지 않는다. 앱은 같은 파일에서 만든 토큰을 `useTheme()`로만 쓴다(ESLint가 화면과 컴포넌트의 색, 크기 숫자를 막는다).
- 저장소 키(`*_key`)는 API 응답에 내보내지 않고 URL로 바꾼다. 엔티티 getter를 응답 필드에 그대로 복사하지 않는다(`avatarKey` 노출 이력, `ApiContractTest`가 막는다).
- 응답 레코드(이름이 `Response`로 끝난다)의 원시 타입이 아닌 필드에는 null이 될 수 있으면 `@Schema(nullable = true)`, 아니면 `@NotNull`을 단다. 둘 다 없거나 둘 다 있으면 `ApiContractTest`가 실패한다.
- `.gitignore`에 `storage/`처럼 앞 `/` 없이 적으면 같은 이름의 소스 패키지(`backend/src/.../storage/`)까지 무시된다. 업로드 폴더는 `backend/.gitignore`에 `/storage/`처럼 앞에 `/`를 붙여 고정한다(main이 컴파일되지 않았던 이력).
- 시각을 DB에 넣고 다시 비교하는 코드는 DB 정밀도(PostgreSQL 마이크로초)로 자른 값을 쓴다. Linux 시계는 나노초라 CI에서만 실패했다(macOS는 마이크로초).
- 테스트에서 시각 열을 JDBC로 직접 넣지 않는다(`java.sql.Timestamp`). JVM 시간대의 벽시계가 들어가는데 Hibernate는 PostgreSQL에 UTC 벽시계로 쓰고 읽어, 한국 시간대에서 9시간 어긋나 PostgreSQL에서만 실패했다. JPQL이나 저장소 메서드로 넣는다. 운영 코드가 JDBC로 시각을 쓸 때는 UTC `LocalDateTime`으로 넘긴다(`PlayCounter`).
- 테스트 설정은 `src/test/resources/config/application.yml`에 다른 값만 둔다. `src/test/resources/application.yml`을 만들면 운영 설정을 통째로 가린다(가린 채로 설정이 어긋나도 몰랐던 이력).
- 미디어 응답은 `MediaDelivery`로 보낸다(캐시, ETag, 버전 주소). 응답에 캐시 정보를 직접 붙이지 않으면 Spring Security가 `no-store`를 채워 매번 파일 전체를 다시 받았고, 운영체제 스레드에서는 받기를 멈춘 재생기가 요청 스레드를 모두 붙잡았다.
- 사용자에게 보일 오류는 `ApiException`으로만 던진다. 다른 예외는 500이 되고 문구가 감춰진다. 오류 응답은 MockMvc가 아니라 실제 포트로 시험한다(`ErrorContractTest`. 서버 오류가 401로 나가던 것을 MockMvc가 놓친 이력).
- 삭제는 소프트 딜리트다. 사용자, 트랙, 클립을 읽는 조회에는 `deleted_at is null` 조건을 적는다(전역 필터 없음). `SoftDeleteQueryTest`가 지키고, 새 GET 경로는 `DeletionTest`에 검사를 더한다.
- 커밋 훅은 파일 이름과 내용을 구분해 검사한다. `:`로 이어 붙였을 때 `tokens.*.ts`의 평범한 줄을 비밀값으로 막았고, `<`로 시작하는 줄(HTML, XML)은 통째로 검사에서 빠져 실제 비밀값을 놓쳤다(`.githooks/pre-commit.test.sh`).
- 실수 이력이 생기면 이 항목에 한두 줄로 추가한다.

## 완료 기준
- 관련 테스트/검증을 실행하고, 수정한 파일과 결과를 한국어로 요약한다.
