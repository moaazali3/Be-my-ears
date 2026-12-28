#!/bin/sh
# Download TinyASR Arabic model + Silero VAD into Android assets (build-time only;
# the shipped APK works fully offline). Sources: docs/PROVENANCE.md
set -eu
cd "$(dirname "$0")/.."
A=app/app/src/main/assets
mkdir -p "$A"
curl -fL https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/silero_vad.onnx.gz | gzip -dc > "$A/silero_vad.onnx"
curl -fL https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz | gzip -dc > "$A/ar.tzf"
ls -lh "$A"
