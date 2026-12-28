#!/bin/bash
# usage: ./transcribe.sh <audio.ogg|m4a|wav|mp3> [lang=ar-EG]
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
TMP="$(mktemp /tmp/tinyasr-XXXXXX.f32)"
trap 'rm -f "$TMP"' EXIT
ffmpeg -v error -i "$1" -ar 16000 -ac 1 -f f32le "$TMP" -y
node "$DIR/transcribe.mjs" "$TMP" "${2:-ar-EG}"
