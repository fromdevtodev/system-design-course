#!/usr/bin/env bash
# Checks the package the way a player would: master -> media playlist -> every segment, over HTTP.
set -euo pipefail
BASE="${BASE:-http://127.0.0.1:8080}"

MASTER=$(curl -sf "$BASE/master.m3u8")
echo "$MASTER"
fail=0
while read -r line; do
  case "$line" in
    '#'*|'') continue ;;
  esac
  PL="$line"
  BODY=$(curl -sf "$BASE/$PL")
  DIR=$(dirname "$PL")
  TARGET=$(grep -o 'EXT-X-TARGETDURATION:[0-9]*' <<<"$BODY" | cut -d: -f2)
  N=0; BYTES=0
  while read -r seg; do
    case "$seg" in '#'*|'') continue ;; esac
    SZ=$(curl -sf -o /dev/null -w '%{size_download}' "$BASE/$DIR/$seg") || { echo "MISSING $DIR/$seg"; fail=1; continue; }
    N=$((N+1)); BYTES=$((BYTES+SZ))
  done <<<"$BODY"
  echo "$DIR: target duration ${TARGET}s, $N segments, $BYTES bytes"
done <<<"$MASTER"
exit $fail
