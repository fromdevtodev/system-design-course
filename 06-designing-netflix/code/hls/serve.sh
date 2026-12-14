#!/usr/bin/env bash
# Serves the package as plain static files (JDK 18+ ships `jwebserver`).
# Open http://localhost:8080/master.m3u8 in a player that understands HLS.
set -euo pipefail
exec jwebserver -b 127.0.0.1 -p "${PORT:-8080}" -d "$(cd "${OUT:-out}" && pwd)"
