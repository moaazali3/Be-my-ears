# Desktop PoC (`tools/`)

Runs the TinyASR WebAssembly runtime from Node.js on a local audio file (requires `node` and `ffmpeg`).

## Setup from a fresh clone
```bash
sh tools/fetch-poc.sh
```
This downloads `tools/tinyasr.wasm`, `tools/models/silero_vad.onnx.gz`, and `tools/models/ar.tzf.gz` (all gitignored).

## Run
```bash
node tools/transcribe.mjs path/to/voice-note.ogg
```
Or with the shell helper:
```bash
sh tools/transcribe.sh path/to/voice-note.ogg
```
