#!/bin/sh
# Download TinyASR runtime + Arabic model into Android assets (build-time only;
# the shipped APK works fully offline). Sources: docs/PROVENANCE.md
set -eu
cd "$(dirname "$0")/.."
A=app/src/main/assets; mkdir -p "$A"
curl -fL -o "$A/tinyasr.wasm" https://raw.githubusercontent.com/dkaraush/tinyasr/main/web/tinyasr.wasm
curl -fL https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/silero_vad.onnx.gz | gzip -dc > "$A/silero_vad.onnx"
curl -fL https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz | gzip -dc > "$A/ar.tzf"
ls -lh "$A"
