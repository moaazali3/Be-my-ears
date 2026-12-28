# Be My Ears

**اقرا الكلام حواليك وفويس نوتس واتساب وفيديوهات تيك توك ويوتيوب بالعربي المصري — أوفلاين بالكامل.**

Free, open-source Android accessibility app for deaf and hard-of-hearing users in Egypt. It turns Egyptian Arabic (`ar-EG`) speech into clear, readable text **100% on-device** — no internet, no account, no servers, no ads.

---

## المميزات الرئيسية (Features)

- **استماع مباشر (Live Caption):**
  - يحوّل الكلام حواليك لنص بالعربي المصري لحظيًا عبر `AudioRecord` (`16 kHz`) و`ForegroundService`.
  - **مؤشر صوت بصري (Acoustic Meter)** بـ 32 عمود يوضح لحظيًا إن فيه صوت بيتلقط قبل ما الكلام يظهر.
  - تمييز بصري ناعم بين الكلام المؤكد (نهائي) والكلام اللي لسه بيتكتب (`partial`).

- **شريط عائم فوق التطبيقات (Floating Overlay):**
  - شريط ترجمة عائم قابل للسحب والتصغير والتحكم في شفافيته (`60%`–`100%`).
  - **صوت التطبيقات (`AudioPlaybackCapture` — Android 10+):** يترجم صوت **TikTok / YouTube / Reels** وأي فيديو شغّال على الموبايل من غير مايك.
  - **وضع المايك العائم:** يعرض كلام الناس حواليك فوق أي تطبيق تاني.
  - Rolling tail window + auto-scroll للأسفل ومسح تلقائي بعد الهدوء عند التنقل بين الفيديوهات.

- **فويس نوتس واتساب + السجل (Voice Notes & History):**
  - في واتساب: اضغط مطولًا على الفويس نوت ← مشاركة ← **Be My Ears**.
  - أو اختار أي ملف صوت من الموبايل (`ogg/opus/m4a/mp3/wav`).
  - سجل كامل محفوظ محليًا على الموبايل مع نسخ ومشاركة بضغطة واحدة.

- **تقسيم المتحدثين أوفلاين (Speaker Diarization):**
  - محرك Rust خفيف مدمج (`+17 KB` فقط بدون أي موديل إضافي) يفرّق بين المتحدثين (**المتحدث 1 / 2 / 3 / 4**) في الاستماع المباشر والفويس نوتس والشريط العائم.
  - يعمل بأفضل دقة في المحادثات التي يتبادل فيها المتحدثون الدور، مع زر تشغيل/إيقاف من الإعدادات.

- **قاموس الكلمات الخاصة (Context Hint):**
  - مربوط مباشرة بـ `set_context` في TinyASR لتحسين التقاط الأسماء والمصطلحات النادرة أو الأجنبية داخل الكلام المصري (مثل أسماء اللعيبة أو المصطلحات التقنية).

- **تصميم موجه للقراءة والوضوح (Braun Acoustic Instrument):**
  - مبني بـ **Jetpack Compose + Material 3** ودعم RTL كامل وخط **IBM Plex Sans Arabic** المدمج محليًا.
  - وضع فاتح وداكن (`تلقائي / فاتح / داكن`) وحجم خط قابل للتعديل (`18sp`–`36sp`).

---

## التقنية والهيكلة (Architecture)

| Layer | Technology | Purpose |
|---|---|---|
| **ASR Engine** | [TinyASR](https://github.com/dkaraush/tinyasr) (`ar.tzf`, `ar-EG`) + Silero VAD | On-device INT4 speech recognition & VAD (~32 MB bundled) |
| **Native Bridge** | Rust (`cargo-ndk`, `arm64-v8a`) — [`native/`](native/) | Multi-threaded ARM SIMD inference, `Transcription` + `Session` + `set_context` |
| **Speaker Diarizer** | Pure Rust (`native/src/diarize.rs`) | Zero-MB-overhead 30-dim MFCC + `log(F0)` + centroid online clustering |
| **Android App** | Kotlin + Jetpack Compose + Material 3 — [`app/`](app/) | Edge-to-edge RTL UI, `ForegroundService` (mic & `MediaProjection`), `WindowManager` overlay |
| **Audio Pipeline** | `MediaCodec` + windowed-sinc resampler + `AudioRecord` | Decodes WhatsApp voice notes to 16 kHz mono float32 PCM |

```text
Be-my-ears/
├── app/                     # Android project (Kotlin, Jetpack Compose, Material 3)
│   └── app/src/main/java/eg/bemyears/
│       ├── audio/           # AudioDecoder (MediaCodec -> 16kHz float32 PCM)
│       ├── data/            # AppPrefs, HistoryStore
│       ├── engine/          # NativeTinyAsr (JNI), AsrEngine (singleton + live session)
│       ├── service/         # LiveCaptionService, OverlayCaptionService, OverlayViewHolder
│       └── ui/              # Braun Acoustic Instrument theme, components, screens
├── native/                  # Rust JNI crate (libbemyears_jni.so + diarize.rs)
├── models/                  # Build-time model fetcher (fetch-models.sh)
├── docs/                    # DECISIONS.md, PROVENANCE.md
├── DESIGN.md                # Locked visual design system
├── PRODUCT.md               # Product context & accessibility principles
└── .github/workflows/       # GitHub Actions Android CI
```

---

## التحميل (Download)

حمّل أحدث نسخة APK جاهزة من صفحة **[Releases](https://github.com/moaazali3/Be-my-ears/releases)** وثبّتها على موبايل أندرويد (`arm64-v8a`, Android 8.0+ / API 26+).

> **ملاحظات أندرويد:**
> - **صوت التطبيقات (TikTok / YouTube)** يحتاج Android 10+ وموافقة النظام (`MediaProjection`) في كل جلسة.
> - التطبيقات المحمية بـ DRM (مثل Netflix) ومكالمات الهاتف/واتساب يمنع أندرويد التقاط صوتها لأسباب أمان وخصوصية.

---

## البناء من المصدر (Build from Source)

### المتطلبات
- **Rust** + `cargo-ndk` + `aarch64-linux-android` target
- **Android SDK** (`platforms;android-36`, `build-tools;36.0.0`, `ndk;28.2.13676358`)
- **JDK 17**

### الخطوات
```bash
# 1. تنزيل مصدر TinyASR (sparse checkout لتجنب ملفات الموديلات الضخمة في git)
git clone --depth 1 --filter=blob:none --sparse https://github.com/dkaraush/tinyasr.git native/vendor/tinyasr
git -C native/vendor/tinyasr sparse-checkout set src include

# 2. بناء المكتبة Native (arm64-v8a)
rustup target add aarch64-linux-android
cargo install cargo-ndk
cargo ndk -t arm64-v8a -o app/app/src/main/jniLibs --manifest-path native/Cargo.toml build --release

# 3. تنزيل الموديل و Silero VAD في assets
./models/fetch-models.sh

# 4. بناء الـ APK
cd app && ./gradlew assembleDebug
```

---

## الخصوصية والترخيص (Privacy & License)

- **خصوصية كاملة:** كل المعالجة بتتم داخل الموبايل نفسه. التطبيق مش بيطلب إذن `INTERNET` ومفيش أي سيرفرات أو تحليلات أو إعلانات.
- **الترخيص:** [GPL-3.0-or-later](LICENSE) — متوافق مع [TinyASR](https://github.com/dkaraush/tinyasr). تفاصيل المصادر في [docs/PROVENANCE.md](docs/PROVENANCE.md).
- **الخطوط:** [IBM Plex Sans Arabic](https://fonts.google.com/specimen/IBM+Plex+Sans+Arabic) بترخيص SIL OFL 1.1.
