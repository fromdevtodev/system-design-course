#!/usr/bin/env bash
# Builds a tiny video-on-demand package: 3 qualities, 4-second segments,
# one media playlist per quality and a master playlist.
# Needs ffmpeg and ffprobe. Output goes to ./out (override with OUT=...).
set -euo pipefail

OUT="${OUT:-out}"
SECONDS_LONG="${SECONDS_LONG:-24}"   # length of the generated test video
SEG="${SEG:-4}"                      # segment length in seconds

command -v ffmpeg >/dev/null || { echo "ffmpeg not found"; exit 1; }

rm -rf "$OUT"; mkdir -p "$OUT"

# 1. Ingest: here a generated test pattern with a tone, instead of a real master file.
ffmpeg -v error -y \
  -f lavfi -i "testsrc2=size=1280x720:rate=25,format=yuv420p" \
  -f lavfi -i "sine=frequency=440:sample_rate=48000" \
  -t "$SECONDS_LONG" -c:v libx264 -preset veryfast -crf 18 -c:a aac "$OUT/source.mp4"

# 2. Quality ladder: name, height, video bitrate, audio bitrate (illustrative values).
LADDER=(
  "240p 240  400k  64k"
  "480p 480  1000k 96k"
  "720p 720  2500k 128k"
)

MASTER="$OUT/master.m3u8"
printf '#EXTM3U\n#EXT-X-VERSION:3\n' > "$MASTER"

for rung in "${LADDER[@]}"; do
  read -r NAME H VB AB <<<"$rung"
  mkdir -p "$OUT/$NAME"
  # 3. Encode + segment. Keyframes every segment so the player can switch at any boundary.
  ffmpeg -v error -y -i "$OUT/source.mp4" \
    -vf "scale=-2:$H" -c:v libx264 -preset veryfast -b:v "$VB" -maxrate "$VB" -bufsize "$VB" \
    -g $((SEG * 25)) -keyint_min $((SEG * 25)) -sc_threshold 0 \
    -c:a aac -b:a "$AB" -ar 48000 \
    -f hls -hls_time "$SEG" -hls_playlist_type vod \
    -hls_segment_filename "$OUT/$NAME/seg-%03d.ts" "$OUT/$NAME/index.m3u8"

  # 4. Master playlist entry. BANDWIDTH is in bits per second, video + audio.
  BW=$(( ${VB%k} * 1000 + ${AB%k} * 1000 ))
  W=$(ffprobe -v error -select_streams v:0 -show_entries stream=width -of csv=p=0 "$OUT/$NAME/seg-000.ts" | head -n 1)
  printf '#EXT-X-STREAM-INF:BANDWIDTH=%s,RESOLUTION=%sx%s\n%s/index.m3u8\n' "$BW" "$W" "$H" "$NAME" >> "$MASTER"
done

echo "Done. Package in $OUT/"
cat "$MASTER"
