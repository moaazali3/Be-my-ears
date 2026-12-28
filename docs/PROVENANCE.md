# Provenance / المصادر

| File | Source | Licence |
|---|---|---|
| `tinyasr.wasm` | github.com/dkaraush/tinyasr `web/tinyasr.wasm` | GPL-3.0-or-later |
| `silero_vad.onnx.gz` | github.com/dkaraush/tinyasr `models/` | GPL-3.0-or-later (repo) |
| `ar.tzf.gz` | huggingface.co/TelegramMessenger/TinyASR `models/ar.tzf.gz` | GPL-3.0 |

Binaries are not committed to git; `models/fetch-models.sh` downloads them at
build time and CI bundles them into the APK. We build/use upstream releases —
nothing is extracted from Telegram's app.

## Route decision (v1)
Native JNI via cargo-ndk over TinyASR's C API is the target (best low-end
performance), but needs a Rust toolchain + NDK build of upstream. v1 ships the
official WASM build in a WebView — same library, same `ar-EG` dialect code,
proven in the desktop PoC (`tools/`) on real WhatsApp voice notes.
TODO(v2): native JNI, arm64-v8a first.
