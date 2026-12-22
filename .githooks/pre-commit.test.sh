#!/usr/bin/env bash
# pre-commit 훅의 시험. 임시 저장소마다 파일 하나를 올리고 훅이 막는지(block) 통과시키는지(pass) 본다.
#   bash .githooks/pre-commit.test.sh
# 가짜 비밀값이 든 줄은 이 파일을 커밋할 수 있게 줄 끝에 secret-ok 주석을 단다(훅은 그 줄을 검사하지 않는다).
set -u
HOOK="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/pre-commit"
S=$(mktemp -d) || exit 1
trap 'rm -rf "$S"' EXIT
n=0; fails=0
case_() { n=$((n+1)); d="$S/r$n"; mkdir -p "$d" && git -C "$d" init -q; mkdir -p "$d/$(dirname "$3")"; printf '%b\n' "$4" > "$d/$3"; git -C "$d" add -f . >/dev/null 2>&1
  if (cd "$d" && bash "$HOOK" >/dev/null 2>&1); then got=pass; else got=block; fi
  if [ "$got" != "$2" ]; then fails=$((fails+1)); echo "FAIL $1 기대=$2 결과=$got"; fi; }
case_ "정상 파일" pass a.txt 'hello world'
case_ "secret 리터럴(yml)" block a.yml 'jwt:\n  secret: abcdefghijklmnop1234'  # secret-ok
case_ "password(properties)" block b.properties 'db.password = hunter2hunter2hunter2'  # secret-ok
case_ "java 따옴표 리터럴" block B.java 'String apiKey = "abcdefghijklmnop1234";'  # secret-ok
case_ "환경변수 참조" pass c.yml 'secret: ${JWT_SECRET}'
case_ "기본값 있는 참조" pass c2.yml 'secret: ${JWT_SECRET:}'
case_ "secret-ok 표시" pass d.yml 'secret: dev-only-value-123456789 # secret-ok'
case_ "AWS 키 형식" block e.txt 'k=AKIAIOSFODNN7EXAMPLE'  # secret-ok
case_ "GitHub 토큰 형식" block e2.txt 'x ghp_abcdefghijklmnopqrstuvwxyz0123456789'  # secret-ok
case_ "비밀키 블록" block f.txt '-----BEGIN RSA PRIVATE KEY-----\nxx'  # secret-ok
case_ ".env 파일" block .env 'A=1'
case_ ".env.example(허용)" pass .env.example 'BACKEND_URL=http://localhost:8080'
case_ "backend/storage 업로드 파일" block backend/storage/tracks/a.mp3 'x'
case_ "루트 storage 파일" block storage/a.mp3 'x'
case_ "storage 소스 패키지" pass backend/src/main/java/com/sharesound/storage/FileStorage.java 'public interface FileStorage {}'
case_ "짧은 값" pass g.ts 'const tokenCount = 3'
case_ "코드의 token 변수" pass h.java 'String token = request.getToken();'
case_ "토큰 해시 계산 코드" pass h2.java 'String hash = hash(rawToken);'
case_ "빈 secret 설정" pass i.yml 'secret:'
case_ "sk- 키 형식" block j.txt 'key sk-abcdefghijklmnopqrstuvwxyz0123456789ab'  # secret-ok
case_ "잠금 파일의 해시" pass package-lock.json '"integrity": "sha512-Ab12sk-CdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefghijklmnopqrstuv=="'
case_ "이름에 token이 든 파일의 평범한 줄" pass src/tokens.generated.ts '  "colorSurface": "#10141b",\n  "colorOverlay": "rgba(0, 0, 0, 0.55)",\n"averyordinaryvalue1"'
case_ "이름에 token이 든 파일의 진짜 값" block src/tokens.ts 'const apiKey = "abcdefghijklmnop1234";'  # secret-ok
case_ "<로 시작하는 줄의 값(XML)" block a.xml '<add password="abcdefghijklmnop1234"/>'  # secret-ok
case_ "<로 시작하는 줄의 AWS 키" block a.html '<b>AKIAIOSFODNN7EXAMPLE</b>'  # secret-ok
case_ "XML 자리표시값" pass b.xml '  <password>${DB_PASSWORD}</password>'
case_ "이름에 secret이 든 설정 파일의 평범한 줄" pass secret-notes.yml 'averyordinaryline123456: 1'
case_ "yaml 확장자의 따옴표 없는 값" block c.yaml 'token: abcdefghijklmnop1234'  # secret-ok
echo "케이스 ${n}개, 실패 ${fails}개"
[ "$fails" -eq 0 ]
