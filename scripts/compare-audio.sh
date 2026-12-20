#!/usr/bin/env bash
# wav 한 곡을 AAC(m4a) 128/192/256kbps로 바꿔 크기, 길이 오차, 음량 차이, 변환 시간을 비교한다.
# 같은 폴더에 결과 파일을 남기므로 직접 들어 보고 비트레이트를 고를 수 있다.
# 사용: scripts/compare-audio.sh <입력.wav> [출력폴더]
set -euo pipefail

in="${1:?사용: $0 <입력.wav> [출력폴더]}"
out="${2:-$(mktemp -d)}"
mkdir -p "$out"
command -v ffmpeg >/dev/null || { echo "ffmpeg가 필요합니다." >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3가 필요합니다." >&2; exit 1; }
calc() { python3 -c "print($1)"; }

duration() { ffprobe -v error -show_entries format=duration -of csv=p=0 "$1"; }
loudness() { ffmpeg -nostats -i "$1" -af ebur128=framelog=quiet -f null - 2>&1 | awk '/^ *I:/ {print $2}' | tail -1; }
size() { stat -f%z "$1" 2>/dev/null || stat -c%s "$1"; }

src_size=$(size "$in"); src_dur=$(duration "$in"); src_lufs=$(loudness "$in")
channels=$(ffprobe -v error -select_streams a:0 -show_entries stream=channels -of csv=p=0 "$in")
printf '원본  %s  %.1f초  %d채널  %.2fMB  %s LUFS\n\n' "$(basename "$in")" "$src_dur" "$channels" \
  "$(calc "$src_size/1048576")" "$src_lufs"
printf '%-8s %9s %7s %12s %12s %9s\n' 비트레이트 크기MB 압축비 길이오차ms 음량차LU 변환초

for kbps in 128 192 256; do
  file="$out/$(basename "${in%.*}")-${kbps}k.m4a"
  start=$(python3 -c 'import time;print(time.time())')
  ffmpeg -nostdin -v error -y -i "$in" -vn -c:a aac -b:a "${kbps}k" -movflags +faststart "$file"
  end=$(python3 -c 'import time;print(time.time())')
  s=$(size "$file"); d=$(duration "$file"); l=$(loudness "$file")
  printf '%-8s %9.2f %6.1fx %12.0f %12.2f %9.2f\n' "${kbps}k" \
    "$(calc "$s/1048576")" "$(calc "$src_size/$s")" \
    "$(calc "($d-($src_dur))*1000")" \
    "$(calc "($l)-($src_lufs)")" "$(calc "$end-$start")"
done
echo; echo "결과 파일: $out"
