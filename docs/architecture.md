# 아키텍처

## 목표
음원(트랙)과 노래 영상(클립)을 올리고 공유한다. 웹과 앱이 같은 백엔드 API를 쓴다.

## 구성
```
web (Next.js, TS) ─┐
                   ├─ REST/JSON ─ backend (Spring Boot) ─ PostgreSQL
mobile (Expo, TS) ─┘                        └─ 파일 저장소 (개발: 로컬 디스크, 배포: S3 계열)
```

| 모듈 | 기술 | 역할 |
| --- | --- | --- |
| `backend/` | Java 21, Spring Boot, JPA, Flyway | API, 인증, 업로드 처리, 메타데이터 저장 |
| `web/` | TypeScript, Next.js | 웹 화면, 공유 링크 미리보기(서버 렌더링) |
| `mobile/` | TypeScript, React Native(Expo SDK 58), expo-router | 앱 화면 |
| DB | PostgreSQL 16 (compose, 호스트 포트 15432) | 사용자, 트랙, 클립 메타데이터 |

## 도메인
트랙과 클립은 별도 모델이다. 재생 방식, 길이 제한, 처리 방식이 달라서 한 테이블에 `type`으로 합치지 않는다.

- `users(id, name, email NULL, avatar_url, created_at, deleted_at NULL)`
- `social_accounts(id, user_id, provider, provider_user_id, active NULL)`
- `refresh_tokens(id, user_id, family, token_hash, expires_at, used_at NULL, revoked)`
- `tracks(id, user_id, title, audio_key, cover_key, duration_sec, waveform, plays, created_at, deleted_at NULL)`
- `clips(id, user_id, track_id NULL, caption, video_key, thumb_key NULL, duration_sec, views, status, attempts, processing_started_at, failure_reason, created_at, deleted_at NULL)`

`clips.track_id`는 비워 둘 수 있다(부른 곡을 고르지 않아도 올릴 수 있다). 곡을 지워도 그 곡을 부른 클립은 남고, 응답의 `trackId`만 `null`이 된다(DB의 연결은 그대로라 되살리면 돌아온다). `thumb_key`는 서버가 처리를 끝내야 생긴다.
파일은 URL이 아니라 저장소 키(`*_key`)로 저장한다. 저장소를 바꿔도 DB를 고치지 않기 위해서다.

### 삭제(소프트 딜리트)
트랙, 클립, 계정 삭제는 행도 파일도 지우지 않고 `deleted_at`(V7)만 적는다. 되살릴 수 있는 데이터를 남기려는 것이다. 되살리기 API와 화면, 보관 기간(30일) 뒤의 완전 삭제는 아직 없다(`roadmap.md`).

- **지운 것은 모든 API에서 없는 것과 같다.** 목록, 상세, 음원·영상·커버·썸네일·사진(404), 재생·조회 수(404), 프로필과 개수, `/api/me/*`, 부른 곡 선택(400). 두 번째 `DELETE`는 404다.
- **조회마다 조건을 적는다.** 전역 필터(`@SQLRestriction`)는 쓰지 않았다. 워커는 선점한 행을 지워진 뒤에도 끝까지 처리해야 하고, 클립의 `track`처럼 연관으로 읽는 곡은 지워졌어도 읽혀야 응답에서만 비울 수 있어서다. 대신 `findById`, `existsById`를 다시 선언해 지운 행을 거르고, 물려받은 다른 조회(`findAll`, `count`, `getReferenceById` 등)는 본 코드에서 쓰지 않는다. `SoftDeleteQueryTest`가 저장소의 모든 메서드에 조건이 있는지(없으면 이유가 적혀 있는지)와 본 코드의 기본 조회 사용을 검사하고, `DeletionTest`가 스펙의 모든 GET 경로에서 지운 항목이 보이지 않는지 실제 포트로 확인한다. 새 GET 경로를 만들면 그 테스트에 검사를 더해야 통과한다.
- **트랙을 지워도** `clips.track_id`는 그대로 둔다. 곡으로 거르는 클립 목록(`trackId=`)은 곡도 살아 있어야 나온다.
- **계정 삭제**(`DELETE /api/me`, `auth/AccountService`)는 한 트랜잭션에서 사용자 행을 잠그고, 사용자와 그 사용자의 살아 있는 트랙과 클립에 같은 시각을 적는다. 전에 따로 지운 것은 제 시각을 지켜 구분된다. 리프레시 토큰은 자격 증명이라 모두 폐기(`revoked`)하고, 소셜 연결은 `active`를 비운다.
- **같은 소셜 계정으로 다시 로그인하면 새 계정을 만든다.** 옛 연결은 남기고 `active = NULL`이다. 유일 제약은 `(provider, provider_user_id, active)`이고 NULL끼리는 서로 다른 값이라(PostgreSQL, H2) 살아 있는 연결만 하나로 묶인다. H2가 부분 인덱스(`WHERE active`)를 받지 않아 이 방식을 골랐다.
- **지운 사용자의 액세스 토큰은 읽기, 쓰기 모두 401이다**(`security/LiveUserValidator`). 토큰이 붙은 공개 GET도 401이다. 다른 잘못된 토큰과 같은 규칙이고, 웹은 401이면 갱신을 한 번 시도한 뒤 로그아웃 상태가 된다. 대가로 토큰이 붙은 요청마다 사용자 기본 키 조회가 한 번 는다. 이 조회가 DB에 닿지 못하면(연결 고갈, 장애) 401이 아니라 500이다. 401이면 웹이 로그아웃시키기 때문이다(`LiveUserDbFailureTest`가 실제 포트로 확인).
- **동시 실행.** 업로드는 검사(ffprobe)가 끝난 뒤 사용자 행을 잠근 짧은 트랜잭션에서 행을 넣는다. 토큰 갱신, 로그인, 계정 삭제도 같은 행을 잠근다(`lockLiveById`). 앞선 업로드는 커밋된 뒤라 계정 삭제가 함께 지우고, 뒤의 업로드와 갱신은 지운 사용자를 보고 401로 끝난다(업로드는 방금 쓴 파일을 지운다). 그래서 지운 사용자에게 살아 있는 행이나 토큰이 새로 생기지 않는다.
- **워커**는 지운 항목을 새로 선점하지 않는다. 선점한 뒤에 지워지면 끝까지 처리해 `READY`로 둔다(원본과 결과를 잃지 않고, 되살리면 바로 재생된다).

## 백엔드 패키지
`com.sharesound` 아래에 기능별로 나눈다.

```
user/      User, UserService, UserController, UserDtos(UserResponse, ProfileResponse). 프로필과 사진
auth/      소셜 로그인, 토큰 발급과 갱신, 제공자 검증기
security/  JWT 발급, 보안 설정, CORS
track/     Track, TrackService, TrackController, UploadFormat, UploadFiles(업로드 검사와 저장, 클립도 사용)
  processing/  AudioProcessor, FfmpegAudioProcessor, TrackProcessor, WaveformBuilder
clip/      Clip, ClipService, ClipController
  processing/  VideoProcessor, FfmpegVideoProcessor, ClipProcessor
media/     ToolRunner(ffmpeg 실행), ImageProcessor(프로필 사진), ProcessingQueue와 ProcessingJobs(처리 큐의 공통 흐름), ProcessingProperties, InvalidMediaException, MediaToolException
worker/    ProcessingWorker(트랙과 클립 처리 큐를 주기적으로 돌린다. 재생 수 기록 정리도 맡는다)
playcount/ PlayCounter(셀지 판정), PlayViewers(보는 사람과 익명 쿠키)
storage/   FileStorage (인터페이스), LocalFileStorage, 나중에 S3FileStorage
common/    예외 처리, PageResponse, Paging
```

`FileStorage` 인터페이스 하나로 로컬과 S3를 바꾼다. 서비스 코드는 구현을 알지 못한다.

## API (초안)
| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | `/api/tracks` | 트랙 목록(최신순) |
| POST | `/api/tracks` | 트랙 업로드 |
| GET | `/api/tracks/{id}` | 트랙 상세 |

### 트랙 API
| 메서드 | 경로 | 인증 | 설명 |
| --- | --- | --- | --- |
| POST | `/api/tracks` | 필요 | multipart 업로드. 201. 트랙은 `PROCESSING`으로 시작 |
| GET | `/api/tracks?page&size&userId` | 공개 | 완료(`READY`)된 트랙만 최신순. size는 기본 20, 최대 50. `userId`로 사용자별 |
| GET | `/api/me/tracks?page&size` | 필요 | 내 트랙 전부(처리 중, 실패 포함, 실패 사유 포함) |
| GET | `/api/tracks/{id}` | 공개 | 상세. 처리 중이어도 200이고 `status`로 알려 줌(공유 링크가 깨지지 않음) |
| GET | `/api/tracks/{id}/audio` | 공개 | 스트리밍. `Range` 요청 지원(206). `READY`가 아니면 409. 캐시 규칙은 "미디어 전송" |
| GET | `/api/tracks/{id}/cover` | 공개 | 커버 이미지 |
| POST | `/api/tracks/{id}/play` | 공개 | 재생 수 +1(중복 제거, "재생 수와 조회 수" 참고). 셌든 안 셌든 204. `READY`가 아니면 409 |
| DELETE | `/api/tracks/{id}` | 소유자 | 삭제(소프트 딜리트). 204. 남의 트랙은 403, 이미 지웠으면 404. 처리 중, 실패도 지울 수 있다 |

업로드 요청의 부분: `meta`(JSON `{title}`), `audio`(파일), `cover`(선택). 길이와 파형은 서버가 파일에서 구하므로 클라이언트가 보내지 않는다(보내도 무시).
응답: `id, title, durationSec, waveform, plays, createdAt, user, status, audioUrl, coverUrl, failureReason`. `audioUrl`은 `READY`일 때만 있고(`?v=<버전>`이 붙는다), `waveform`은 `READY`가 되기 전에는 비어 있다. `failureReason`은 `/api/me/tracks`에서만 채운다. 저장소 키는 노출하지 않는다.

### 클립 API
| 메서드 | 경로 | 인증 | 설명 |
| --- | --- | --- | --- |
| POST | `/api/clips` | 필요 | multipart 업로드. 201. 클립은 `PROCESSING`으로 시작 |
| GET | `/api/clips?page&size&userId&trackId` | 공개 | 완료(`READY`)된 클립만 최신순. `userId`, `trackId`는 둘 다, 하나만, 없이 쓸 수 있음 |
| GET | `/api/me/clips?page&size` | 필요 | 내 클립 전부(처리 중, 실패 포함, 실패 사유 포함) |
| GET | `/api/clips/{id}` | 공개 | 상세. 처리 중이어도 200이고 `status`로 알려 줌 |
| GET | `/api/clips/{id}/video` | 공개 | 스트리밍. `Range` 지원(206). `READY`가 아니면 409. 캐시 규칙은 "미디어 전송" |
| GET | `/api/clips/{id}/thumbnail` | 공개 | 썸네일(JPEG). 아직 없으면 404 |
| POST | `/api/clips/{id}/view` | 공개 | 조회 수 +1(트랙 재생 수와 같은 규칙). 셌든 안 셌든 204. `READY`가 아니면 409 |
| DELETE | `/api/clips/{id}` | 소유자 | 삭제(소프트 딜리트). 204. 남의 클립은 403, 이미 지웠으면 404 |

업로드 요청의 부분: `video`(파일), `meta`(선택, JSON `{caption?, trackId?}`). 길이와 썸네일은 서버가 구한다.
`trackId`는 부른 곡이며 완료된 트랙이어야 한다(아니면 400).
응답: `id, caption, durationSec, views, createdAt, user, trackId, status, videoUrl, thumbnailUrl, failureReason`. `videoUrl`, `thumbnailUrl`은 `READY`일 때만 있고, `failureReason`은 `/api/me/clips`에서만 채운다.

### 사용자 API
| 메서드 | 경로 | 인증 | 설명 |
| --- | --- | --- | --- |
| GET | `/api/users/{id}` | 공개 | 프로필 `{id, name, avatarUrl, createdAt, trackCount, clipCount}`. 개수는 `READY`만 센다 |
| GET | `/api/users/{id}/avatar` | 공개 | 사진(JPEG). 없으면 404. `Cache-Control: immutable` 1년 |
| GET | `/api/me` | 필요 | 내 프로필(위와 같은 모양) |
| PATCH | `/api/me` | 필요 | `{name}` 변경. 1~50자, 앞뒤 공백 제거, 중복 허용 |
| PUT | `/api/me/avatar` | 필요 | multipart `avatar`(jpg, png, webp, 5MB). 사진 교체 |
| DELETE | `/api/me/avatar` | 필요 | 사진 삭제. 204 |
| DELETE | `/api/me` | 필요 | 계정 삭제(소프트 딜리트, 유예 기간 없음). 204. 이후 이 사용자의 토큰은 모두 401. "삭제(소프트 딜리트)" 참고 |

- 사용자별 트랙과 클립 목록은 `GET /api/tracks?userId=`, `GET /api/clips?userId=`를 쓴다. 이메일은 어디에도 내보내지 않는다.
- 다른 응답에 들어가는 작성자 정보는 `{id, name, avatarUrl}`이다. `avatarUrl`은 `/api/users/{id}/avatar?v=<버전>`이고 사진이 없으면 `null`이다. 사진이 바뀌면 `v`가 바뀐다.
- **저장소 키(`*_key`)는 응답에 내보내지 않는다.** 항상 URL로 바꾼다. `ApiContractTest`가 `*Dtos`의 모든 레코드에서 `Key`로 끝나는 필드를 찾아 실패시킨다.
- **사진은 서버가 다시 만든다.** 가운데 기준 정사각형으로 잘라 256px JPEG로 저장한다. 디코딩으로 진짜 이미지인지 확인되고, EXIF(GPS 포함)는 결과에 남지 않으며, EXIF 방향은 반영된다. 해상도 4천만 화소 초과는 디코딩 전에 거절한다. 새 파일을 먼저 쓰고 DB 키를 바꾼 뒤 옛 파일을 지우므로 중간에 죽어도 옛 사진이 남는다. 소셜 계정의 프로필 사진은 가져오지 않는다(주소를 서버가 내려받으면 내부 주소를 읽게 하는 공격 위험이 있다).
- **트랙 커버도 같은 처리기를 쓴다**(`ImageUploads`, `ImageProcessor.Kind.COVER`). 비율을 유지하고 긴 변이 1024px를 넘으면 줄이며, 작은 이미지는 키우지 않는다. 결과는 항상 JPEG이고 EXIF는 남지 않는다. 원본은 저장하지 않는다.
- **투명한 이미지는 어두운 배경색에 합성한다.** JPEG에는 투명도가 없어서, PNG와 webp의 알파를 크기를 바꾸기 전에 `#171b23`(웹 `--color-panel`, 아바타 자리 색) 위에 섞는다. 반투명은 비율대로 섞인다. 합성하지 않으면 투명한 부분에 숨은 색(대개 검정)이 그대로 드러났다. 흰색은 어두운 화면에서 밝은 사각형으로 튀어 고르지 않았다. 커버는 강조색 그라데이션 위에 놓여 한 색으로 맞출 수 없다.
- 알려진 한계: 애니메이션 webp가 첫 프레임으로 바뀌는지는 이 환경에 webp 인코더가 없어 확인하지 못했다.

### 인증 API
| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| POST | `/api/auth/social` | `{provider, token}` → `{accessToken, refreshToken, user}`. provider는 `google`, `kakao` |
| POST | `/api/auth/refresh` | `{refreshToken}` → 새 토큰. 쓸 때마다 교체 |
| POST | `/api/auth/logout` | `{refreshToken}` 폐기. 204 |
| GET 
| POST | `/api/auth/dev` | `{name}`으로 로그인. **dev 프로파일에서만 존재** |

접근 규칙: `GET /api/tracks/**`, `GET /api/clips/**`와 `/api/auth/**`는 공개, 나머지는 `Authorization: Bearer <accessToken>`이 필요하다. 인증 실패는 401, 잘못된 요청은 400이고 본문은 `{"message": "..."}`이다. 지운 사용자의 토큰은 공개 경로에서도 401이다.

**오류 응답은 어디서 나든 `{"message"}` 하나다.** `ErrorContractTest`가 실제 포트로 확인한다.
- 사용자에게 보일 문구는 `ApiException`으로만 낸다. 그 밖의 예외(`IllegalArgumentException` 포함)는 버그나 장애로 보고, 로그에 남긴 뒤 500과 일반 문구로 답한다. 내부 메시지는 내보내지 않는다.
- Spring이 만드는 오류(잘못된 JSON, 404, 405, 415)는 `ApiExceptionHandler`가, 컨트롤러에 닿기 전의 오류는 `ErrorPageController`(`/error`)가, 토큰 오류(401, 403)는 `JsonAuthErrors`가 같은 모양으로 맞춘다. 상태 코드와 `WWW-Authenticate`, `Allow` 헤더는 Spring 기본값을 지킨다.
- `SecurityConfig`는 오류 전달(`DispatcherType.ERROR`)을 연다. 막혀 있을 때는 로그인하지 않은 요청의 서버 오류가 모두 401로 나갔다. MockMvc는 이 경로를 거치지 않아 잡지 못했다.
- 미디어를 받던 재생기가 연결을 끊은 예외는 로그에 남기지 않는다.

## API 스펙(OpenAPI)
웹과 앱의 TypeScript 타입은 손으로 옮겨 적지 않고 `docs/openapi.json`에서 만든다. 이 파일이 API 모양의 기록이고, 원본은 백엔드 코드다.

- springdoc(`springdoc-openapi-starter-webmvc-api` 3.2.1, Boot 4.2.1에서 확인)가 컨트롤러와 `*Dtos` 레코드에서 스펙을 만든다.
- **`OpenApiSpecTest`가 파일이 코드와 같은지 확인한다.** API 모양을 바꾸고 파일을 갱신하지 않으면 테스트가 실패한다. 갱신: `cd backend && ./gradlew test -Popenapi.update --tests '*OpenApiSpecTest'` 후 파일을 함께 커밋한다.
- 같은 테스트가 스펙에서 로그인이 필요하다고 한 경로만 토큰 없이 401인지(`SecurityConfig`와 일치), 스펙에 `*Key` 필드가 없는지, 오류 본문이 `ErrorResponse`와 같은 모양인지 확인한다.
- 스펙 규칙(`common/OpenApiConfig`): 로그인 필요 경로는 `@AuthenticationPrincipal Jwt` 파라미터가 있는 메서드로 판별해 bearer 인증을 단다. `operationId`는 `클래스+메서드`(`clipList`, `trackGet`)로 고정한다. 응답의 필드는 모두 필수이고(서버가 항상 내려보낸다), `@Schema(nullable = true)`를 단 필드는 "필수이면서 null 가능"이라 생성된 타입이 `string | null`이 된다. 요청의 필드는 null 가능 표시가 있으면 선택이다. 모든 경로에 `default` 오류 응답(`{"message"}`)을 단다. 파일 응답은 실제 미디어 형식(`video/mp4`, `audio/mpeg`, `image/jpeg` 등)을 적는다.
- **응답 필드는 null 가능 여부를 반드시 표시한다.** 원시 타입이 아닌 필드는 `@Schema(nullable = true)`나 `@NotNull` 중 하나를 단다. `ApiContractTest`가 이름이 `Response`로 끝나는 레코드를 모두 훑어 표시가 없거나 둘 다 있으면 레코드와 필드 이름을 대며 실패한다. 스펙의 모양 이름이 `Request`, `Meta`, `Response` 중 하나로 끝나는지도 확인해 다른 이름의 응답 레코드가 검사를 빠져나가지 못하게 한다. `@NotNull`은 스펙을 바꾸지 않는다. 이 검사는 표시를 강제할 뿐 표시가 맞는지는 확인하지 않는다. `@NotNull`을 단 필드가 실제로 null을 내보내는 실수는 잡지 못한다.
- 개발용 로그인(`/api/auth/dev`)은 `dev` 프로파일에만 있으므로 스펙 파일에 없다.
- **노출**: 스펙 주소 `/v3/api-docs`는 `dev`와 테스트에서만 열린다(`springdoc.api-docs.enabled`). 운영 기본값은 닫힘이다. 화면(Swagger UI)은 만들지 않는다.
- 알려진 한계: multipart의 `meta` 파트가 JSON이라는 인코딩 정보는 스펙에 없다. `Range` 응답(206)은 적지 않았다.
- 웹은 이 파일에서 `openapi-typescript`로 타입을 만든다(`web/`의 `npm run gen:api`). 실제로 생성해 확인했다.

## 인증 방식
클라이언트(웹, 앱)가 소셜 SDK로 로그인해 받은 토큰을 `/api/auth/social`로 보낸다. 서버는 제공자에게 검증하고 자체 JWT를 발급한다.

- 액세스 토큰: JWT(HS256), 15분. 비밀키는 환경변수 `JWT_SECRET`(32바이트 이상).
- 리프레시 토큰: 무작위 값, 30일. 서버에는 SHA-256 해시만 저장한다. 사용할 때마다 교체한다.
  - **묶음(`family`)**: 로그인 한 번(기기 하나)에서 이어진 토큰들이다. 묶음마다 지금 쓰는 토큰(`used_at`이 빈 것)은 항상 하나다. 갱신과 로그아웃은 사용자 행을 잠가 한 줄로 세운다.
  - **바꾼 토큰이 30초 안에 다시 오면 응답 유실로 본다.** 새로 발급하고, 그 사이 나간 토큰은 바꾼 것으로 돌린다. 이 유예가 없을 때는 갱신 중에 새로고침하면 로그아웃됐다(갱신 300ms에서 5번 중 5번).
  - **30초가 지나 다시 오면 도난으로 보고 그 묶음만 폐기한다.** 다른 기기의 로그인은 둔다. 훔친 토큰을 30초 안에 쓰면 그때는 통과하지만, 주인과 도둑 중 밀려난 쪽이 다음에 갱신할 때(최대 15분 뒤) 드러나 둘 다 끊긴다.
  - **정리**: 만료되거나 폐기된 토큰은 1시간마다 지운다. 교체된 토큰은 도난을 알아보는 데 쓰므로 만료까지 둔다.
  - 한계: 응답을 못 받은 채 30초 넘게 끊겼다가 돌아오면 그 기기는 다시 로그인해야 한다.
- 소셜 검증은 DB 트랜잭션 밖에서 한다(제공자를 기다리는 동안 DB 연결을 잡지 않는다). 카카오 호출은 연결 3초, 응답 5초로 제한한다. 토큰이 틀리면 401, 제공자에 닿지 못하면 503이다. 이름은 50자로 줄인다.
- Google: ID 토큰의 서명(JWKS), 발급자, 대상(`GOOGLE_CLIENT_ID`), 만료를 확인한다.
- Kakao: 액세스 토큰으로 카카오 서버를 조회하고 `app_id`가 `KAKAO_APP_ID`와 같은지 확인한다.
- 새 제공자는 `SocialVerifier` 구현 하나를 `auth/SocialConfig`에 등록해 추가한다.
- `users`와 `social_accounts`는 1:N이다. `(provider, provider_user_id)`는 유일하다.

## 재생 수와 조회 수
트랙 재생 수와 클립 조회 수를 같은 사람이나 봇이 부풀리지 못하게 한다. 두 종류가 같은 규칙과 코드(`playcount/`)를 쓴다.

- **보는 사람마다 1시간에 1번.** 로그인했으면 사용자 id, 아니면 익명 쿠키 `ss_viewer`(무작위 32바이트, httpOnly, SameSite=Lax, `Path=/api`, 1년, 운영에서 Secure)로 구분한다. 쿠키가 없거나 모양이 틀리면 백엔드가 새로 내려준다.
- **같은 IP는 항목마다 1시간에 10번까지.** 쿠키를 버리며 반복하는 봇 대비다. 보는 사람을 먼저 보므로 이미 센 사람의 재생은 IP 몫을 쓰지 않는다.
- **창은 마지막으로 센 때부터 1시간이다**(고정 시간 칸이 아니다). 고정 칸이면 10:59와 11:00의 재생을 둘 다 센다. 세지 않은 재생은 창을 늘리지 않는다.
- **응답은 항상 204**이고 셌는지 알려 주지 않는다. `READY`가 아니면 409, 없으면 404이며 이때 남긴 기록도 함께 취소된다.
- **잘못된 토큰은 401이다.** 다른 공개 경로와 같다(Spring의 bearer 필터). 웹은 401이면 한 번 갱신하고 다시 보낸다.
- **저장**(`V5`, `play_limits`): 행 하나가 (종류, 항목 id, 범위 VIEWER|IP, 대상 해시)의 창 시작 시각과 횟수다. 판정은 행마다 조건부 UPDATE 한 번(창이 지났으면 새 창, 창 안이면 한도 미만일 때만 +1)과 `INSERT ... ON CONFLICT DO NOTHING` 한 번이고, 숫자 +1과 같은 트랜잭션이다. 같은 행을 동시에 고치면 DB가 줄을 세우고 뒤 요청은 바뀐 행으로 조건을 다시 보므로 서버가 여러 대여도 두 번 세지 않는다. H2(테스트)와 PostgreSQL에서 확인했다. 창 시작은 JVM 시간대와 상관없이 UTC 기준이다.
- **해시**: 사용자 id, 쿠키, IP는 원문 대신 HMAC-SHA256을 저장한다. 키는 `JWT_SECRET`에서 용도 문자열로 따로 만든다(새 비밀값을 늘리지 않는다). IP는 경우의 수가 적어 솔트 없는 해시는 바로 역산되기 때문이다. `JWT_SECRET`을 바꾸면 기록이 리셋되는 효과뿐이고(최대 1시간), 기록은 1시간 남짓만 남는다.
- **정리**: `ProcessingWorker`가 10분마다(`sharesound.play-count.purge-interval`) 창이 끝난 행을 지운다. 다시 돌려도 결과가 같다.
- **원래 IP**: Tomcat `RemoteIpValve`(`server.request.header.forwarded.strategy: web-server`)가 신뢰하는 중계(`server.tomcat.remoteip.internal-proxies`, 환경변수 `TRUSTED_PROXIES`, 기본 `127.0.0.0/8, ::1/128`)에서 온 요청의 `X-Forwarded-For`만 오른쪽부터 읽어 신뢰 목록이 아닌 첫 주소를 쓴다. 신뢰하지 않는 곳에서 온 헤더는 무시한다.
- **Next는 `X-Forwarded-For`를 붙이지 않는다**(실행해 확인). rewrites는 브라우저가 보낸 헤더를 그대로 넘기고 자기 앞의 주소는 더하지 않는다. 그래서 웹 서버 앞에 클라이언트 주소를 `X-Forwarded-For` 끝에 붙이는 중계(nginx `$proxy_add_x_forwarded_for`, 로드 밸런서)가 꼭 있어야 한다. 그 중계가 없으면 백엔드는 모든 익명 사용자를 웹 서버 주소 하나로 보고(항목마다 1시간 10번을 모두가 나눠 씀), 브라우저가 지어낸 헤더를 그대로 믿는다.
- **웹**: `usePlayCount`가 실제로 5초 이상 재생했을 때 한 번만 보낸다. 재생 위치가 흐른 만큼만 더하므로 멈춘 시간과 탐색으로 건너뛴 구간은 들어가지 않는다. 로그인 상태면 토큰을 붙인다(`useAuth().api`).
- **운영에서 정할 것**: 웹 서버 앞에 `X-Forwarded-For`를 붙이는 중계를 둔다. `TRUSTED_PROXIES`는 백엔드에 직접 붙는 곳(웹 서버, 그 사이의 로드 밸런서)의 주소로 바꾼다. 기본값(로컬 주소)은 웹 서버와 백엔드가 같은 호스트일 때만 맞다. 신뢰 목록이 넓으면 그 대역의 클라이언트가 헤더를 지어내 상한을 피할 수 있다.
- 알려진 한계: IP를 여러 개 쓰는 봇(프록시 풀)은 막지 못한다. IP 상한에 막힌 재생도 보는 사람 기록은 남아, 그 사람은 1시간 동안 다시 세지 않는다. 같은 NAT 뒤의 여러 사람이 같은 항목을 들으면 1시간에 10번까지만 센다. 앱(모바일)은 아직 없어 5초 기준을 웹만 지킨다. API를 직접 부르면 5초를 기다리지 않아도 된다(서버가 재생 시간을 알 수 없다).

## 업로드 규칙
- 트랙 음원: mp3, wav, m4a(AAC). 최대 100MB(`sharesound.upload.max-audio`). 길이 1초~60분.
- 커버: jpg, png, webp. 최대 5MB. 서버가 JPEG(긴 변 1024px 이하)로 다시 만들어 저장한다. HEIC는 받지 않는다. 앱이 JPEG로 변환해 올린다.
- 검증 순서: 크기(413), 확장자, 파일 앞부분 시그니처(400). 모두 통과한 뒤에만 저장소에 쓴다. 저장 파일의 확장자는 확인된 형식에서 정한다.
- 길이와 파형은 서버가 구한다. 업로드 때 ffprobe로 길이를 읽고, 파형은 처리 단계에서 만든다(0~100 정수 100개). `READY` 전에는 화면이 평평한 막대를 그린다.
- 업로드 때 ffprobe로 동기 검증한다. 깨진 파일, 영상이 든 파일, 코덱이 확장자와 다른 파일, 길이가 범위 밖인 파일은 바로 400이다(커버 그림이 든 mp3, m4a는 통과). ffprobe를 쓸 수 없으면 503이다.
- 클립 영상: mp4, mov(아이폰), webm(웹 녹화). 최대 200MB(`sharesound.upload.max-video`), 1~60초. 가로 세로 방향은 따지지 않는다(화면에서 9:16 포스터에 맞춰 보여 준다).
- 클립 검증(ffprobe, 실패하면 바로 400): 영상 코덱은 h264, hevc, vp8, vp9만, 오디오는 aac, mp3, opus, vorbis만 받는다. 소리가 없는 영상, 영상 스트림이 없는 파일, 가로x세로가 4K(3840x2160)를 넘는 영상은 거절한다. 썸네일은 서버가 만든다.

## 웹(`web/`)
Next.js(App Router), TypeScript strict, `any` 금지(ESLint). 패키지는 정확한 버전으로 고정한다.

- **API 타입**: `docs/openapi.json`에서 `src/api/schema.d.ts`를 생성해 커밋한다(`npm run gen:api`). `npm run gen:api:check`는 커밋된 파일이 스펙과 다르면 실패한다. 호출은 `openapi-fetch`로 하고 응답 타입은 직접 정의하지 않는다(`src/api/types.ts`는 생성 타입에 별칭만 단다).
- **API 연결**: `next.config.ts`의 `rewrites`가 같은 출처의 `/api/*`를 `BACKEND_URL`로 넘긴다. API가 상대 주소(`/api/tracks/1/audio`)를 돌려주므로 `<audio>`, `<video>`, `<img>`가 그대로 쓰고 CORS가 필요 없다. 서버 컴포넌트는 백엔드를 직접 부르고, 브라우저는 `/api/*`를 부른다. Range 요청(206), 캐시 헤더, 조건부 요청(304)이 중계를 그대로 통과하는 것을 확인했다.
- **화면**: `/`(트랙 | 클립 탭), `/tracks/[id]`, `/clips/[id]`, `/users/[id]`, `/upload`(트랙 | 클립), `/me/uploads`(내 트랙 | 내 클립), `/me/profile`(프로필 수정). 탭은 링크(`?tab=`)라 서버가 그리고 공유와 뒤로 가기가 그대로 된다. 목록은 첫 쪽을 서버가 그리고 "더 보기"로 이어 붙인다.
- **공유 미리보기**: 상세 페이지를 서버에서 그려 `og:`와 `twitter:` 태그를 넣는다. 이미지와 `og:audio`, `og:video`는 절대 주소여야 해서 `SITE_URL`을 기준으로 바꾼다. 처리 중인 항목은 제목만 있고 미디어 주소는 없다.
- **스타일**: CSS Modules와 **디자인 토큰(CSS 변수)**. 색, 간격, 글자 크기, 모양은 `src/styles/tokens.css`에서만 정하고 컴포넌트 CSS는 변수만 쓴다. 종류별 강조색은 `data-kind="audio|video"`가 `--accent`를 정하는 방식이라 컴포넌트가 색을 모른다. 재사용 컴포넌트는 `src/components/ui/`(Chip, Tabs, Button, ButtonLink, Cover, Avatar, Waveform, Notice, LoadMoreButton, TextField, SelectField, FileField, ProgressBar).
- **폰 크기 대응**: `viewport-fit=cover`와 `env(safe-area-inset-*)`, `100dvh`, 최소 터치 크기 44px, 글자 크기 `clamp()`, 포스터 격자 `auto-fill`. 파형은 너비에 맞춰 막대 수를 줄인다(최대값 기준으로 묶음).
- **로그인(BFF 쿠키)**: 웹 서버의 `/auth/dev`, `/auth/refresh`, `/auth/logout`(라우트 핸들러)이 백엔드 `/api/auth/*`를 중계한다. 리프레시 토큰은 본문에서 빼 `ss_refresh` 쿠키(httpOnly, SameSite=Lax, 운영에서 Secure, 30일)로만 내리고, 브라우저에는 `{accessToken, user}`만 준다. 액세스 토큰은 메모리에만 두며 localStorage, sessionStorage에 쓰지 않는다. 서버는 쿠키 유무로 첫 화면의 헤더(로그인 또는 사진 자리)를 정하고, 브라우저는 페이지를 열 때 `/auth/refresh`를 한 번 불러 토큰을 되살린다. rewrites는 `/api/auth/*`를 넘기지 않는다(404). 브라우저가 백엔드 인증 API에 직접 닿지 않는다.
- **갱신 단일화**(`src/api/session.ts`): 백엔드는 묶음마다 토큰을 하나만 살려 두므로, 같은 쿠키로 갱신이 동시에 두 번 나가면 늦게 저장된 쿠키가 이미 밀려난 것일 수 있다. 한 탭 안에서는 진행 중인 갱신을 함께 기다리고, 탭 사이에서는 Web Locks API로 줄을 세워 뒤의 탭이 새 쿠키를 쓴다. 인증이 필요한 호출은 `useAuth().api`(openapi-fetch의 `fetch` 자리에 토큰 첨부, 401이면 한 번 갱신 후 재시도, 실패하면 로그아웃 상태)로 한다.
- **`DEV_LOGIN`**: 웹 서버 환경변수가 `true`일 때만 `/login`에 개발용 로그인이 보이고 `/auth/dev`가 열린다. 기본은 꺼짐이고 꺼지면 404다. 요청 때 읽으므로 같은 빌드에서 켜고 끌 수 있다. Google, 카카오 버튼은 자리만 있고 SDK 연동 전이라 비활성이다(`GOOGLE_CLIENT_ID`, `KAKAO_JS_KEY`가 없으면 "설정 없음").
- **업로드**(`src/api/upload.ts`): 본문(최대 200MB)은 Next 프록시를 거치지 않고 브라우저가 백엔드로 바로 보낸다. 백엔드 출처는 `NEXT_PUBLIC_API_ORIGIN`(기본 `http://localhost:8080`, 빌드 때 정해진다)이고 백엔드 CORS가 웹 출처를 허용해야 한다. 업로드 외의 호출은 같은 출처 `/api`를 쓴다. fetch는 보내는 쪽 진행률을 주지 않아 XMLHttpRequest의 `upload.onprogress`로 진행률을 보이고 취소(abort)를 둔다. 토큰은 session의 메모리에서 읽고(`session.token()`), 만료가 1분 안이면 먼저 갱신하며, 401이면 갱신 단일화를 거쳐 한 번만 다시 보낸다. 서버 오류 본문의 `message`를 그대로 보여 준다.
- **보내기 전 확인**(`src/lib/uploadRules.ts`): 형식(확장자)과 크기, 제목 100자, 캡션 300자를 브라우저에서 먼저 본다. 백엔드(`application.yml`, `UploadFormat`, `*Dtos`)와 중복이므로 값을 바꾸면 함께 바꾼다. 최종 검사는 서버가 한다.
- **로그인 요구**: `/upload`, `/me/uploads`, `/me/profile`은 로그아웃 상태면 `/login?next=<지금 주소>`로 보낸다. `next`는 같은 출처의 상대 경로만 받는다(`safeNext`, 오픈 리다이렉트 방지).
- **이 곡 부르기**: 완료된 트랙 상세에 `/upload?tab=clips&trackId=ID` 링크가 있다. 클립 폼은 그 곡을 미리 골라 둔다. 부른 곡 후보는 검색이 없어 최근 완료된 트랙 50개와 그 곡이다.
- **트랙과 클립 삭제**(`/me/uploads`): 줄마다 "삭제" 버튼이 있다. 줄 전체가 링크라 버튼은 링크 밖(오른쪽)에 둔다. 한 번 확인("되돌릴 수 없습니다")한 뒤 `DELETE /api/tracks/{id}`, `/api/clips/{id}`를 보내고, 성공하면 다음 목록을 기다리지 않고 바로 뺀다. 처리 중과 실패한 항목도 지울 수 있다. 404는 이미 지워진 것이라 성공으로 본다. 실패하면 서버 문구를 그 줄 아래에 보인다.
- **처리 상태**: 업로드가 끝나면 `/me/uploads`로 간다. `/api/me/tracks`, `/api/me/clips`(최근 50개, 실패 사유 포함)를 보여 주고, `PROCESSING`이 있으면 3초마다 다시 가져오며 모두 끝나면 멈춘다. 탭이 숨겨진 동안에는 가져오지 않는다.
- **프로필 수정**(`/me/profile`): 헤더의 사진을 누르면 내 프로필(`/users/[id]`)로 가고, 로그인한 본인에게만 보이는 "프로필 수정" 링크로 들어간다. 헤더에 글자 링크를 따로 두지 않아 폰에서도 헤더가 한 줄이다. 이름(`PATCH /api/me`, 앞뒤 공백을 뺀 1~50자. Java와 JS 모두 UTF-16 단위로 센다)과 사진(`PUT`, `DELETE /api/me/avatar`, jpg, png, webp 5MB)을 바꾼다. 셋 다 같은 출처 `/api`를 거쳐 `useAuth().api`로 보낸다. 4.4MB PNG가 rewrites 중계를 통과하는 것을 확인했다. 고른 사진은 `URL.createObjectURL`로 미리 보이고, 지우기는 한 번 확인한다. 성공하면 응답의 사용자를 `session.setUser`로 넣어 헤더를 바로 바꾸고 `router.refresh()`로 서버 화면을 다시 받는다. 사진 주소의 `?v=`가 바뀌어 캐시된 옛 사진이 남지 않는다.
- **계정 삭제**(`/me/profile` 맨 아래): 무엇이 보이지 않게 되는지와 되돌릴 수 없다는 것(사용자가 되돌릴 방법이 없다는 뜻. 데이터가 완전히 지워진다고 적지 않는다)을 알리고, 이름을 그대로 입력해야 버튼이 켜진다. `DELETE /api/me`가 성공하면 `session.discard()`로 리프레시 쿠키를 지우고(`/auth/logout`) 메모리의 토큰을 버린 뒤 홈을 새로 연다(`lib/navigation`의 `reloadTo`). 상태를 먼저 로그아웃으로 바꾸면 `RequireAuth`가 로그인 화면으로 먼저 보내서, 페이지를 새로 열어 화면 전체를 로그아웃 상태로 그린다.
- 알려진 한계: 개발용 로그인만 실제로 동작한다. 업로드는 이어 올리기를 하지 않아 끊기면 처음부터 다시 보낸다. 401 뒤 재시도도 파일 전체를 다시 보낸다. 영상 길이(60초)와 소리 유무는 서버만 확인한다. 브라우저 확인은 헤드리스 Chrome으로 했고 실제 기기에서는 해 보지 않았다.

### 환경변수(웹)
웹은 환경변수를 `web/src/lib/env.ts`에서만 읽는다. 이 표는 그 파일의 `ENV_VARS`와 같아야 하고, `env.test.ts`가 이름, 범위, 기본값을 비교한다. 다른 파일에서 `process.env`를 읽으면 테스트가 실패한다.
값은 실행 환경에서 넣는다. `.env` 관련 파일은 커밋하지 않는다.

- `server`: 웹 서버에서만 읽고 요청 때 읽는다. 같은 빌드를 값만 바꿔 띄울 수 있다.
- `public`: 브라우저 코드에 빌드 때 박힌다(`NEXT_PUBLIC_`). 바꾸면 다시 빌드한다. 비밀값을 두지 않는다.

| 이름 | 범위 | 기본값 | 설명 |
| --- | --- | --- | --- |
| `BACKEND_URL` | server | `http://localhost:8080` | 웹 서버가 부르는 백엔드 주소. `/api/*` 중계와 서버 렌더링에 쓴다 |
| `SITE_URL` | server | `http://localhost:3000` | 공유 미리보기(`og:`)의 절대 주소 기준 |
| `DEV_LOGIN` | server | `false` | `true`일 때만 개발용 로그인을 보이고 중계한다. 운영에서는 켜지 않는다 |
| `GOOGLE_CLIENT_ID` | server | `(비어 있음)` | 있으면 Google 로그인 버튼을 준비 중으로 표시한다(SDK 미연동) |
| `KAKAO_JS_KEY` | server | `(비어 있음)` | 있으면 카카오 로그인 버튼을 준비 중으로 표시한다(SDK 미연동) |
| `NODE_ENV` | server | `(Next가 정함)` | `production`이면 리프레시 쿠키에 Secure를 붙인다 |
| `NEXT_PUBLIC_API_ORIGIN` | public | `http://localhost:8080` | 브라우저가 업로드를 직접 보내는 백엔드 출처. 백엔드 `CORS_ALLOWED_ORIGINS`와 맞춘다 |

## 앱(`mobile/`)
Expo SDK 58(React Native 0.88.2, React 19.3.0), expo-router(`src/app`), TypeScript strict(`noUncheckedIndexedAccess`), `any` 금지(ESLint). 패키지는 정확한 버전으로 고정하고 SDK가 권장하는 짝 버전을 쓴다(`expo install --check`로 확인). 네이티브 폴더(`ios/`, `android/`)는 만들지 않고 Expo Go로 띄운다. 지금은 트랙 목록 한 화면(3-0)이다.

- **API 타입**: 웹과 같은 `docs/openapi.json`에서 `src/api/schema.d.ts`를 생성해 커밋한다(`npm run gen:api`, 확인은 `gen:api:check`). 호출은 `openapi-fetch`이고 `src/api/types.ts`는 생성 타입에 별칭만 단다. 생성 파일이 두 벌이지만 원본이 하나이고 CI가 둘 다 원본과 비교한다.
- **백엔드 주소**: `EXPO_PUBLIC_API_ORIGIN`(기본 `http://localhost:8080`)을 `src/lib/env.ts`에서만 읽는다(`env.test.ts`가 막는다). Expo가 번들 때 글자로 박으므로 바꾸면 Metro를 다시 띄운다. 앱은 같은 출처가 없어 API가 돌려주는 상대 주소(`/api/tracks/1/cover?v=`)를 `absoluteUrl`(`src/lib/url.ts`)로 바꿔 쓴다. 절대 http(s) 주소는 그대로 두고, `//`로 시작하는 주소와 다른 스킴은 버린다. iOS 시뮬레이터는 Mac의 localhost에 닿지만 실기기는 Mac의 LAN 주소, 안드로이드 에뮬레이터는 `10.0.2.2`가 필요하다.
- **디자인 토큰**: 원본은 웹의 `web/src/styles/tokens.css` 하나다. `npm run gen:tokens`(`scripts/gen-tokens.mjs`)가 `src/theme/tokens.generated.ts`를 만들고, `gen:tokens:check`가 어긋나면 실패한다(CI). 1rem은 16dp, `rgb()`는 `rgba()`, `9 / 16`은 숫자, 테두리 축약형은 `{width, style, color}`, `var()`는 풀어서 넣는다. `[data-kind]`의 강조색과 `prefers-reduced-motion`의 값도 따로 옮긴다. 옮기는 방법을 정하지 않은 블록(새 `@media` 등)이 생기면 생성이 실패한다.
- **앱에서 그대로 쓸 수 없는 값**: `clamp()`(`--text-md`, `--text-lg`, `--text-xl`, `--cover-lg`)는 최소, 식, 최대로 나눠 두고 앱이 창 너비로 계산한다(vw = 창 너비의 1%). 나머지는 `appDefinedTokens`로 모이고 `src/theme/theme.ts`가 정한다. 새 값이 생기면 앱이 정할 때까지 typecheck가 실패한다.
  - `--font-body`, `--font-display`: 웹 글꼴(Noto Sans KR, Bricolage Grotesque)을 앱에 넣지 않아 시스템 글꼴이다.
  - `--gutter`(`max(..., env(safe-area-inset-*))`), `--safe-top`, `--safe-bottom`: `react-native-safe-area-context`의 값으로 계산한다.
  - `color-scheme: dark`는 토큰이 아니라 `app.json`의 `userInterfaceStyle: dark`가 맡는다.
- **스타일 규칙**: 화면과 컴포넌트는 `useTheme()`, `useStyles()`(`src/theme`)의 값만 쓴다. ESLint가 `src/app`, `src/components`에서 색 글자(`#hex`, `rgb()`), 크기 속성의 0이 아닌 숫자, `tokens.generated` 직접 import를 막는다(테스트 파일 제외).
- **화면 크기**: 기종이 아니라 창 너비와 안전 영역으로 배치한다. 본문 폭은 `min(너비 - 좌우 여백 * 2, --content-max)`이고 가운데에 둔다. 좌우 여백은 16과 좌우 안전 영역 중 큰 값(가로 화면의 노치)이다. 포스터 열 수(`posterColumns`)는 웹 `auto-fill`과 같은 식이라 360~511은 2열, 512부터 3열이다(테스트가 고정한다). 파형은 실제 너비에 들어가는 만큼 막대를 묶는다(웹과 같은 `resample`). 누르는 곳은 최소 44(`--tap-min`)다. 화면 방향은 고정하지 않는다.
- **트랙 목록**(`/`): `GET /api/tracks?size=20` 첫 쪽. 커버, 제목, 올린 사람과 재생 수, 파형, 길이(웹 `TrackRow`와 같은 배치). 불러오는 중, 비어 있음, 실패(다시 시도 버튼), 당겨서 새로고침이 있다. 더 보기, 상세, 재생, 클립 탭은 다음 단계다.
- **테스트**: jest-expo와 `@testing-library/react-native` 14(`render`와 `fireEvent`가 비동기다). 목록 화면은 전역 `fetch`를 바꿔 실제 `openapi-fetch` 호출을 거쳐 시험한다. 토큰 생성기는 실제로 실행해 결과 파일을 본다.
- **CI**: `mobile` 작업이 `npm ci`, lint, typecheck, test, `gen:api:check`, `gen:tokens:check`, `expo export`(번들 생성)를 돌린다.
- **확인**: iOS 시뮬레이터(iPhone 16e, iPhone 16 Pro Max, iOS 18.4)에서 Expo Go 58.0.9로 실제 백엔드 목록을 띄워 확인했다. 안드로이드는 에뮬레이터가 없어 번들 생성까지만 확인했다.
- 알려진 한계: 웹의 커버 그라데이션 대신 강조색을 흐리게 깐 면이다(그라데이션 패키지 없음). `formatDuration`, `formatCount`, `resample`은 웹과 같은 코드를 앱에 따로 둔다. 실기기와 개발 빌드(http 허용 등 iOS ATS 설정)는 아직 해 보지 않았다. React Native 0.88은 Node 22.13 이상, 24.3 이상, 26 이상을 요구한다(25는 경고).

### 환경변수(앱)
| 이름 | 기본값 | 설명 |
| --- | --- | --- |
| `EXPO_PUBLIC_API_ORIGIN` | `http://localhost:8080` | 앱이 부르는 백엔드 출처. 번들에 박히므로 비밀값을 두지 않는다. `http(s)://호스트[:포트]`가 아니면 앱이 시작하자마자 실패한다 |

## 화면 구조
트랙/클립 탭으로 나눈다(A안). 음원은 청록 파형, 영상은 코랄 세로 포스터로 구분한다.

## 음원 저장 형식 분석
공통 형식으로 저장해 용량을 줄일 수 있는지 분석했다. 아래 표는 비트레이트로 계산한 값이고, 실제 측정은 "음원 처리" 절의 측정값에 있다.

| 입력 | 1분 크기 | 비고 |
| --- | --- | --- |
| wav(스테레오 44.1kHz 16비트) | 약 10.6MB | 모노면 약 5.3MB |
| AAC 256kbps | 약 1.9MB | wav의 약 1/5.5 |
| AAC 192kbps | 약 1.4MB | wav의 약 1/7.3 |
| AAC 128kbps | 약 0.96MB | wav의 약 1/11 |

4분짜리 wav 1000곡은 약 42GB이고, AAC 256kbps면 약 7.7GB, 192kbps면 약 5.8GB다.

**권고**
- **wav만 변환한다.** mp3와 m4a는 이미 손실 압축이라 다시 인코딩하면 화질이 더 떨어진다(세대 손실). 그대로 둔다.
- **변환 대상은 m4a(AAC-LC) 256kbps.** 웹, iOS, 안드로이드가 모두 재생한다. 저장되는 형식은 mp3와 m4a 둘뿐이 된다. AAC 256kbps가 원음과 구분하기 어렵다는 것은 일반적인 오디오 업계 통념이며 이 프로젝트에서 직접 청취로 확인한 것은 아니다. 출시 전 실제 곡으로 들어 보고 192kbps까지 낮출지 정한다.
- **FLAC은 맞지 않는다.** 무손실이라 크기가 wav의 대략 절반 수준에 그친다.
- **Opus는 미룬다.** 같은 품질에서 더 작지만 Safari 쪽 재생 지원이 버전마다 달라 위험하다.
- **서버에서 ffmpeg로 비동기 변환한다.** 브라우저용 ffmpeg.wasm은 용량이 크고 앱에서는 쓸 수 없다. 배포 이미지에 ffmpeg를 넣어야 한다. 이때 `ffprobe`로 길이도 검증하고 파형을 서버에서 만들 수 있어 클라이언트 값에 의존하는 한계가 사라진다.
- **필요한 설계**: `tracks.status`(PROCESSING, READY, FAILED) 컬럼과 새 마이그레이션. 목록은 READY만 보여준다. 변환에 성공하면 원본 wav를 지우고, 실패하면 원본을 남긴다.
- **트레이드오프**: 원본 wav를 지우면 무손실 다운로드를 제공할 수 없다. 이 서비스의 MVP 범위에는 다운로드가 없다.

## 음원 처리 (구현됨)
업로드 직후 트랙은 `PROCESSING`이고, 워커가 변환과 파형 계산을 끝내면 `READY`가 된다.

```
업로드 → 크기, 형식 검사 → ffprobe 동기 검증(실패 시 400) → 원본 저장, 행 생성(PROCESSING) → 201
워커(5초마다) → 선점 → 원본을 임시 폴더로 복사 → wav면 m4a로 변환, m4a면 moov를 앞으로 → 파형 계산 → READY(원본 wav, m4a 삭제)
```

- **큐는 DB다.** `status`, `attempts`, `processing_started_at`, `failure_reason` 컬럼(`V3`). 워커는 `PROCESSING` 행을 최대 2개씩 집는다.
- **선점은 조건부 UPDATE 한 번이다.** 아직 `PROCESSING`이고 선점 시각이 비었거나 30분보다 오래된 행만 잡힌다. 서버가 여러 대여도 같은 행을 둘이 잡지 못한다. 서버가 죽으면 30분 뒤 다시 집힌다.
- **재실행해도 결과가 같다.** 변환 결과 키는 `tracks/audio/derived/{id}.m4a`로 고정이고 덮어쓴다. 완료, 실패, 해제는 모두 `status = PROCESSING`일 때만 갱신한다.
- **트랙과 클립은 줄이 따로다**(`ProcessingWorker.Lane`). 주기 작업은 빈 자리만큼 맡기고 바로 끝난다. 끝나기를 기다리던 때는 6초짜리 클립 변환이 새 트랙을 5.9초 막았다. 가상 스레드에서는 `fixedDelay` 작업이 스케줄러 스레드 하나를 나눠 쓰므로 주기 작업 안에서 오래 기다리지 않는다.
- **종료할 때 돌려놓는다.** 돌던 ffmpeg를 끊고, 잡은 행의 선점과 시도 횟수를 되돌린다. 다시 켜지면 바로 이어서 처리한다. 강제 종료(`kill -9`, 전원)면 30분 뒤 다시 집힌다.
- **처리할 때마다 서버가 죽는 파일**은 시도 횟수를 다 쓰면 `FAILED`로 둔다(`failExhausted`).
- **실패 사유는 정해진 문구만 보인다.** 도구의 오류 원문에는 서버 경로가 있어 로그에만 남긴다.
- **공통 흐름은 한 곳이다.** 선점, 재시도, 종료 처리는 `media/ProcessingJobs`와 `ProcessingQueue`가 맡고, `TrackProcessor`와 `ClipProcessor`는 변환만 한다.
- **재시도는 3회까지다.** 실패하면 선점을 풀어 다음 주기에 다시 집고, 3회째도 실패하면 `FAILED`로 두며 원본은 보존한다. 재시도 버튼은 없다. 사용자는 삭제 후 다시 올린다.
- **지운 항목은 선점하지 않고, 선점한 뒤에 지워지면 끝까지 처리한다**(소프트 딜리트라 행이 남는다). 완료 갱신이 0행이면 다른 워커가 먼저 끝낸 것이고 결과 키가 같아 그 행이 파일을 가리키므로 지우지 않는다. 하드 딜리트 때의 "행이 없으면 결과 파일을 지운다"는 없앴다. 지운 행을 "없음"으로 보는 조회로 그 규칙을 남겼다면 지운 항목의 결과 파일을 지웠을 것이다.
- **wav만 다시 인코딩한다.** AAC-LC, 스테레오 256kbps(모노는 128kbps), 48kHz 초과는 48kHz로 낮춘다. `+faststart`로 Range 재생이 바로 시작되게 한다.
- **m4a는 다시 인코딩하지 않고 재생 정보(moov)만 앞으로 옮긴다**(`-c copy -movflags +faststart`, 오디오 스트림만, 커버 그림 스트림은 버림). 휴대폰과 ffmpeg 기본값은 moov를 파일 끝에 두어 브라우저가 재생 전에 파일 끝을 한 번 더 요청했다. 결과 키는 wav와 같은 `tracks/audio/derived/{id}.m4a`이고 원본은 지운다. 오디오 패킷 해시가 원본과 같다(`FfmpegPipelineTest`). mp3는 그대로 두고 파형만 만든다.
- **파형**은 8kHz 모노로 디코딩해 10ms 블록의 최대 진폭을 모으고, 100개 구간으로 묶어 가장 큰 값이 100이 되게 맞춘다.
- **ffmpeg 보안.** 쉘 없이 인자 배열로 실행하고, 입력 형식을 확인된 값으로 고정하며(`-f wav` 등), 파일 외 프로토콜을 막고(`-protocol_whitelist file`), 실행 시간을 10분으로 제한한다. 파일 안에 심은 재생목록이나 URL을 따라가지 않게 하려는 것이다. 운영에서는 비루트 사용자와 자원 제한이 있는 컨테이너에서 돌린다.
- **환경.** `ffmpeg`와 `ffprobe`가 PATH에 있어야 한다(`sharesound.processing.ffmpeg-path`, `ffprobe-path`로 바꿀 수 있다). 없으면 업로드가 503이다. 배포 이미지에 넣어야 한다.
- **설정**: `sharesound.processing.enabled`(워커 켜기, 기본 켬), `max-attempts`, `stale-after`, `concurrency`, `tool-timeout`, `ffmpeg-threads`(영상 변환의 스레드 수, 기본은 코어의 절반. 나머지는 API가 쓴다. CPU 상한은 아니다. 1로 둬도 약 1.6코어를 썼다. 정확한 상한은 컨테이너 자원 제한으로 건다).

### 측정값
`scripts/compare-audio.sh <wav>`로 같은 비교를 다시 할 수 있다. 아래는 4분짜리 합성 스테레오 신호(40.4MB wav)로 잰 값이다. 합성 신호는 실제 음악보다 압축이 잘 되므로 실제 곡에서는 압축비가 더 낮게 나올 수 있다. 음질은 도구로 증명할 수 없어 사람이 직접 들어 보고 정해야 한다.

| 비트레이트 | 크기 | 압축비 | 길이 오차 | 음량 차이 | 변환 시간 |
| --- | --- | --- | --- | --- | --- |
| 128k | 3.70MB | 10.9배 | 0ms | -0.10 LU | 약 2.7초 |
| 192k | 5.54MB | 7.3배 | 0ms | -0.10 LU | 약 3.1초 |
| 256k | 6.29MB | 6.4배 | 0ms | -0.10 LU | 약 4.9초 |

실제 서버에서 40MB wav를 올리면 약 10초 안에 `READY`가 됐고(워커 주기 대기 포함), 저장된 파일은 6.29MB였다.

## 영상(클립) 처리
음원과 같은 구조다. 업로드 직후 `PROCESSING`이고 워커가 변환과 썸네일 생성을 끝내면 `READY`가 된다. 선점, 재시도, 멱등성 규칙은 "음원 처리"와 같다.

```
업로드 → 크기, 형식 검사 → ffprobe 동기 검증(실패 시 400) → 원본 저장, 행 생성(PROCESSING) → 201
워커 → 선점 → 원본을 임시 폴더로 복사 → H.264 mp4로 변환 → 썸네일 생성 → READY(원본 삭제)
```

- **영상은 반드시 변환한다.** 아이폰이 녹화하는 HEVC는 브라우저별 재생 지원이 갈리고 원본이 크기 때문이다(60초 영상이 원본 86.9MB, 변환본 10.4MB로 측정). 음원과 달리 변환 없이 두는 경우가 없다.
- **변환 설정**: H.264(libx264, `veryfast`, `crf 23`, high), 8비트 `yuv420p`, 짧은 변이 720px을 넘으면 720px로 줄이고 짝수로 맞춘다. 30fps를 넘으면 30fps로 낮추고 그 이하는 그대로 둔다. 오디오는 AAC 128kbps 스테레오. 회전 메타데이터는 ffmpeg가 먼저 적용한다. `+faststart`로 Range 재생이 바로 시작되게 한다.
- **썸네일**: 변환본의 1초 지점(영상이 짧으면 중간)에서 JPEG 한 장(`-q:v 4`). 짧은 변이 540px을 넘으면 540px로 줄이고, 작은 영상은 키우지 않는다. 세로 영상은 540x960, 가로 영상은 960x540이다.
  - 가로 폭이 아니라 짧은 변을 기준으로 하는 이유: 포스터는 9:16에 `cover`로 가운데를 잘라 채운다. 세로 영상은 폭이 포스터 폭을 채우지만, 가로 영상은 높이가 포스터 높이(폭의 16/9배)를 채운다. 예전처럼 가로 360px로 맞추면 가로 영상의 높이는 202px뿐이었다.
  - 540의 근거(웹 격자 계산): 포스터 칸의 최소 폭은 `--poster-min`(152px), 칸 사이는 12px, 좌우 여백은 16px씩이다. 폰(360~430px)에서는 2열이고 칸 폭은 158~193px이다. 3열이 되기 직전(화면 폭 511px)의 2열 칸 폭이 가장 큰 경우로 약 234px이고, 데스크톱(본문 최대 736px)에서는 4열에 약 167px이다. 2배율은 어디서나 최대 468px이면 된다. 3배율 폰은 474~579px이 필요하다. 540px이면 360~393px 폭의 3배율 폰까지 다 채우고, 414~430px 폭 폰에서는 필요한 폭의 93~96%라 차이를 알아보기 어렵다.
  - 가로 영상은 540px도 3배율 폰의 포스터 높이(최대 약 1029px)에 못 미친다. 그런데 변환본의 짧은 변 자체가 720px까지라서 썸네일로 이 높이를 채울 방법이 없다. 720px로 올려도 70%까지만 채운다.
  - 한계: 크기를 바꾸기 전에 만든 썸네일은 다시 만들지 않는다. 새로 올리는 클립부터 적용된다.
- **저장 키**: `clips/video/derived/{id}.mp4`, `clips/thumb/{id}.jpg`로 고정하고 덮어쓴다.
- **동시 처리**: 영상은 CPU를 많이 써서 `sharesound.processing.clip-concurrency`(기본 1)로 트랙과 따로 제한한다.
- **ffmpeg 보안**: 음원과 같다. 쉘 없이 실행, 입력 형식 고정, 파일 외 프로토콜 차단, 실행 시간 10분 제한. 영상은 허용 코덱 목록으로 디코더도 제한한다.
- **한계**: HDR(HLG, 돌비 비전)로 녹화한 영상을 8비트 SDR로 단순 변환하므로 색이 바랠 수 있다. 톤 매핑은 아직 하지 않는다. 실제 아이폰 영상으로 확인이 필요하다.

### 측정값
60초 영상, 1080x1920 30fps(합성 영상, 이 PC). 합성 영상이라 실제 촬영물과 다를 수 있다.

| 입력 | 입력 크기 | 변환본 | 변환 시간 |
| --- | --- | --- | --- |
| H.264 mp4 | 86.9MB | 10.4MB | 3.7초 |
| HEVC mov | 58.2MB | 9.1~9.4MB | 3.8초 |

실제 서버에서 58.2MB HEVC mov를 올리면 약 9초 안에 `READY`가 됐다(워커 주기 대기 포함). 변환본은 h264, 720x1280, yuv420p, aac였다.

썸네일 크기. 측정에 쓴 영상은 3초짜리 합성 영상(`testsrc2`, 이 PC, ffmpeg 9.0.2)이다. 운영과 같은 설정으로 변환한 뒤 1초 지점을 `-q:v 4`로 뽑았다. "잡음"은 촬영물의 센서 잡음을 흉내 내려고 `noise=alls=25`를 더한 경우이고 위쪽 한계로 본다. JPEG 크기를 정하는 것은 화소 수와 화면의 세부 정도다. 매끈한 합성 화면은 화소 수에 거의 비례하고, 잡음은 축소할 때 평균이 되어 사라지므로 크게 줄일수록 더 작아진다.

| 입력 | 이전(가로 360) | 지금(짧은 변 540) | 참고: 짧은 변 720 |
| --- | --- | --- | --- |
| 세로 1080x1920 | 360x640, 15.8KB | 540x960, 29.0KB | 720x1280, 39.5KB |
| 세로, 잡음 | 360x640, 24.3KB | 540x960, 65.2KB | 720x1280, 141.8KB |
| 가로 1920x1080 | 360x202, 6.5KB | 960x540, 24.0KB | 1280x720, 39.8KB |
| 가로, 잡음 | 360x202, 7.3KB | 960x540, 58.0KB | 1280x720, 141.6KB |

목록 한 쪽(20개)의 썸네일은 약 0.3~0.5MB에서 약 0.5~1.3MB로 늘어난다. 720을 쓰면 잡음이 있을 때 약 2.8MB가 되는데, 세로 영상에서 더 채우는 것은 430px 폭 3배율 폰의 4~7%뿐이라 540을 골랐다. 실제 촬영물로는 재지 않았다.

## 미디어 전송
음원, 영상, 커버, 썸네일, 사진(`/api/*/audio|video|cover|thumbnail|avatar`)은 같은 규칙으로 보낸다(`common/MediaDelivery`).

- **Range.** 파일을 `Resource`로 돌려주면 Spring이 `Range`에 206을, `If-Range`가 맞지 않으면(파일이 바뀌었다고 보면) 전체 200을 준다.
- **캐시와 버전.** 성공 응답은 `Cache-Control: max-age=31536000, public, immutable`이다. 응답의 주소에는 `?v=<저장 키와 생성 시각의 SHA-256 앞 16자>`가 붙는다(키 자체는 내보내지 않는다). 같은 주소의 내용이 바뀌지 않기 때문에 안전하다. 음원과 영상은 `READY`일 때만 주소가 생기고, 같은 키에 덮어쓰는 파일(`derived/{id}`, `clips/thumb/{id}.jpg`)은 `READY` 전에만 쓰인다. 커버는 업로드 때 한 번 쓴다. 나중에 파일을 바꾸는 기능(재처리, 커버 교체)은 키를 바꿔 `v`가 바뀌게 한다. 생성 시각을 섞는 이유는 DB를 비워 id가 다시 1부터 시작해도 고정 키의 주소가 옛 캐시와 겹치지 않게 하려는 것이다. 사진은 기존대로 `?v=<파일 이름>`이다. 서버는 `v`를 확인하지 않는다.
- **재검증.** `ETag`(파일 수정 시각과 크기)와 `Last-Modified`를 붙인다. `If-None-Match`, `If-Modified-Since`에 304를 준다(Spring `checkNotModified`).
- **캐시하지 않는 응답.** 처리 중(409), 없음(404) 같은 오류와 JSON 응답은 Spring Security 기본값 `no-cache, no-store`를 그대로 쓴다.
- **HEAD.** 공개 GET 경로는 HEAD도 토큰 없이 받는다. `OpenApiSpecTest`가 GET이 있는 모든 경로의 HEAD 인증 규칙이 GET과 같은지 확인한다.
- **가상 스레드**(`spring.threads.virtual.enabled`). 브라우저 재생기는 미리 받기를 멈추면 읽기를 멈추고, 서버의 쓰기는 그동안(Tomcat 쓰기 제한 시간 약 20초) 멈춘다. 운영체제 스레드(Tomcat 기본 200개)를 쓰면 이런 연결이 쌓여 API 전체가 응답하지 못했다(스레드 3개 서버에 재생기 3개로 재현). `SlowClientTest`가 실제 포트로 고정한다.
- **가상 스레드의 한계(Java 21).** Tomcat 11의 막힌 쓰기는 `Object.wait`로 기다려서 Java 21에서는 가상 스레드가 운반 스레드를 붙잡는다. JDK가 운반 스레드를 늘려 보충하지만 최대 256개(`jdk.virtualThreadScheduler.maxPoolSize`)다. 측정: Java 21에서 멈춘 연결 240개는 응답, 300개는 새 요청이 처리되지 않았다. Java 24 이상(JEP 491)에서는 이 고정이 없어 300개에서도 응답했다. JFR `jdk.VirtualThreadPinned`와 `-Djdk.tracePinnedThreads`는 이 경우를 잡지 못한다(스레드 덤프로 확인했다). 근본 해결은 Java 25(LTS)로 올리거나 미디어를 저장소(S3, CDN)에서 직접 받게 하는 것이다.
- **알려진 한계.** 이미 저장된 m4a는 다시 처리하지 않아 moov가 뒤에 남는다. 삭제한 항목도 브라우저 캐시에는 남는다. 60분 음원처럼 큰 파일은 헤드리스 Chrome에서 다시 재생할 때 캐시를 쓰지 않았다(작은 파일은 디스크 캐시를 썼다).

## 테스트 DB
테스트는 같은 코드를 인메모리 H2와 PostgreSQL 16 두 곳에서 돈다. 로컬 기본은 H2(준비가 필요 없다)이고, CI는 둘 다 돈다.

- **바꾸는 법**: 환경변수 `TEST_DB_URL` 하나. 비어 있으면 H2(`MODE=PostgreSQL`), PostgreSQL 주소를 주면 그 DB로 같은 테스트 전체를 돈다. 사용자와 비밀번호는 운영 설정의 기본값(`DB_USER`, `DB_PASSWORD`, `sharesound`)을 쓴다. `build.gradle`이 이 값을 테스트 작업의 입력으로 적어, DB만 바꿔 다시 돌릴 때 Gradle이 "변경 없음"으로 건너뛰지 않는다. Testcontainers는 쓰지 않는다(로컬은 compose의 DB, CI는 GitHub Actions의 `services`).
- **설정**: 테스트 설정은 `src/test/resources/config/application.yml`에 운영과 다른 값만 둔다. Spring Boot가 `classpath:/application.yml`(운영) 뒤에 `classpath:/config/application.yml`을 읽어 덮어쓴다. 예전에는 테스트 쪽 `application.yml`이 같은 경로라 운영 파일을 통째로 가렸고, 운영 값(가상 스레드 등)과 같은지 테스트가 파일을 따로 읽어 확인했다.
- **연결 수**: 설정이 다른 컨텍스트를 여럿 캐시해 두고 컨텍스트마다 연결 풀이 따로라, 쉬는 연결을 남기지 않는다(`minimum-idle: 0`, 10초). 기본값이면 PostgreSQL 상한(100)을 넘었다.
- **데이터가 남는다.** H2는 실행마다 비지만 PostgreSQL은 지난 실행의 행이 남고 id도 이어진다. 테스트는 남은 행이 있어도 통과해야 한다. 개수를 세는 시험은 자기만 쓰는 사용자(이름에 무작위 값)를 만든다. 업로드 파일(`build/test-storage`)은 실행마다 지우므로 남은 행의 파일은 없다.
- **DB 전체를 훑는 시험**(워커)은 따로 둔 DB를 쓴다(`OwnDatabase`). H2는 다른 이름의 인메모리 DB, PostgreSQL은 같은 DB의 `worker` 스키마이고, 컨텍스트를 만들 때마다 Flyway로 비운 뒤 마이그레이션한다.
- **시간대**: Hibernate는 `Instant`를 PostgreSQL의 `TIMESTAMP`에 UTC 벽시계로 쓰고 읽는다. JDBC로 `java.sql.Timestamp`를 넣으면 JVM 시간대의 벽시계가 들어가 시간대만큼 어긋난다(H2는 두 방식이 같은 값이라 드러나지 않는다). 테스트는 시각을 JPQL로 넣는다. CI의 PostgreSQL 실행은 `TZ=Asia/Seoul`로 돌려 이 어긋남이 드러나게 한다(러너 기본값 UTC에서는 숨는다). `PlayCounter`는 JDBC로 쓰므로 `play_limits.window_start`에 UTC 벽시계(`LocalDateTime`)를 넘긴다. 예전에는 `Timestamp`로 넘겨 JVM 시간대가 바뀌면(서울에서 쓰고 로스앤젤레스에서 읽으면 17시간) 창이 밀렸다. `PlayCountTest`가 JVM 시간대를 바꿔 가며 확인한다.
- **확인한 것**: H2에서는 통과하고 PostgreSQL에서는 실패하는 임시 코드(`PlayCounter`의 정수 매개변수를 문자열로 넘김)를 넣으면 H2 28개 통과, PostgreSQL 28개 중 24개 실패(`operator does not exist: integer < character varying`)였다.
- 알려진 한계: CI는 PostgreSQL을 UTC 시간대로는 돌리지 않는다(H2 실행이 UTC다). 로컬에서 `TZ=UTC`로 PostgreSQL 전체를 돌려 통과를 확인했다. 로컬에서 PostgreSQL 데이터는 계속 쌓이므로 가끔 DB를 지우고 다시 만든다.

## 결정 기록
- 트랙과 클립 테이블 분리.
- 트랙, 클립, 계정 삭제는 소프트 딜리트(`deleted_at`)다. 전역 필터 대신 조회마다 조건을 적고 테스트로 지킨다. 지운 계정의 소셜 연결은 남기되 다시 로그인하면 새 계정을 만든다.
- 영상은 서버에서 H.264 mp4로 변환한다. 처음에는 서버 변환 없이 클라이언트가 썸네일을 뽑는 안이었으나, 아이폰 HEVC가 브라우저에서 재생되지 않을 수 있고 원본이 커서 뒤집었다.
- 웹 타입은 `docs/openapi.json`에서 생성하고 `gen:api:check`로 일치를 지킨다. 스타일은 CSS 변수(디자인 토큰)로만 정한다.
- 앱의 API 타입도 같은 `docs/openapi.json`에서 따로 생성한다. 앱의 디자인 토큰은 웹 `tokens.css`에서 생성하고 `gen:tokens:check`로 일치를 지킨다(원본은 CSS 하나).
- 프로필 사진과 트랙 커버는 서버가 JPEG로 다시 만든다(형식 검증, EXIF 제거). 사진은 정사각 256px, 커버는 긴 변 1024px 이하. 응답에는 저장소 키 대신 URL을 낸다.
- 클립의 길이와 썸네일도 서버가 정한다(트랙의 길이와 파형과 같은 이유).
- 세로 영상을 강제하지 않는다. 방향은 화면이 처리한다.
- 소리가 없는 영상은 거절한다. 노래 영상이 목적이라서다.
- 클립은 부른 곡(`trackId`)을 선택으로 받는다.
- wav는 AAC(m4a)로 변환해 저장하고 원본은 지운다. m4a는 다시 인코딩하지 않고 moov만 앞으로 옮긴다. mp3는 그대로 둔다.
- 미디어 주소에 버전(`?v=`)을 붙이고 1년 immutable로 캐시한다. 요청 처리는 가상 스레드로 한다.
- 길이와 파형은 클라이언트가 아니라 서버가 정한다.
- 큐는 DB와 조건부 UPDATE로 구현한다(별도 메시지 큐 없음).
- 테스트는 H2(로컬 기본)와 PostgreSQL 16(CI) 둘 다에서 돈다. 테스트 설정은 운영 설정 위에 다른 값만 덮어쓴다.
- 파일 저장소는 인터페이스로 추상화.
- API 스펙은 코드에서 만들고 `docs/openapi.json`에 저장해 테스트로 일치를 지킨다. 웹과 앱의 타입은 이 파일에서 만든다.
- 로그인은 소셜(Google, Kakao)만 둔다. 이메일 비밀번호는 MVP에서 제외. Apple은 iOS 출시 전에 추가한다.
- 세션 없이 JWT만 쓴다(stateless).
- 재생 수와 조회 수는 보는 사람마다 1시간에 1번, IP마다 1시간에 10번까지 센다. 창은 마지막으로 센 때부터 잰다. 기록은 해시로 DB에 두고 워커가 지운다.
