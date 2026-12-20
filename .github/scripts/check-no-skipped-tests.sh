#!/usr/bin/env bash
# 백엔드 테스트 결과에 건너뛴 테스트가 있으면 실패한다. 결과 파일이 없어도 실패한다.
# ffmpeg가 없으면 실제 변환 테스트가 조용히 건너뛰어져 통과처럼 보이기 때문이다.
# 사용: .github/scripts/check-no-skipped-tests.sh [결과 폴더, 기본 backend/build/test-results/test]
set -euo pipefail
dir="${1:-backend/build/test-results/test}"
shopt -s nullglob
files=("$dir"/*.xml)
if [ "${#files[@]}" -eq 0 ]; then
  echo "테스트 결과 파일이 없습니다: $dir" >&2
  exit 1
fi
skipped=$(grep -ho '<testsuite [^>]*' "${files[@]}" | grep -o ' skipped="[0-9]*"' | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}')
echo "결과 파일 ${#files[@]}개, 건너뛴 테스트 ${skipped}개"
if [ "$skipped" -ne 0 ]; then
  grep -l '<skipped' "${files[@]}" >&2
  exit 1
fi
