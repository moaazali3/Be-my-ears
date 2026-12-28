#!/bin/sh
# Download the TinyASR WASM runtime + models needed by the desktop PoC (tools/transcribe.mjs).
set -eu
cd "$(dirname "$0")"
mkdir -p models
curl -fL -o tinyasr.wasm https://raw.githubusercontent.com/dkaraush/tinyasr/main/web/tinyasr.wasm
curl -fL -o models/silero_vad.onnx.gz https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/silero_vad.onnx.gz
curl -fL -o models/ar.tzf.gz https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz
ls -lh tinyasr.wasm models/
