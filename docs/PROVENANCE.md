# Provenance / المصادر

| File | Source | Licence |
|---|---|---|
| `tinyasr` (Rust crate, sparse-checkout) | github.com/dkaraush/tinyasr (`src/`, `include/`) | GPL-3.0-or-later |
| `silero_vad.onnx.gz` | github.com/snakers4/silero-vad (bundled via dkaraush/tinyasr `models/`) | MIT |
| `ar.tzf.gz` | huggingface.co/TelegramMessenger/TinyASR `models/ar.tzf.gz` | GPL-3.0 |
| `IBM Plex Sans Arabic` (`.ttf`) | github.com/google/fonts `ofl/ibmplexsansarabic` | SIL Open Font License 1.1 |

Large binaries and upstream vendor checkouts are not committed to git;
`models/fetch-models.sh` downloads the model assets at build time and CI builds
`libbemyears_jni.so` via `cargo-ndk` (`arm64-v8a`). We build/use upstream
releases — nothing is extracted from Telegram's app.

## Route History
- **v0.1–v0.2:** Official TinyASR WASM build in a WebView (`ar-EG`, `beam=4`).
- **v0.3–v0.6:** Native Rust JNI via `cargo-ndk` (`arm64-v8a`) with multi-threaded
  SIMD, live streaming `Session` API, `set_context` biasing, and lightweight
  offline acoustic speaker diarization (`native/src/diarize.rs`).
