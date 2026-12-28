# Be My Ears — اقرا الفويس نوت بالمصري

تطبيق أندرويد مجاني ومفتوح المصدر لضعاف السمع والصم في مصر: شارك فويس نوت من واتساب للتطبيق، فيحوّلها لنص بالعربي المصري **على الموبايل نفسه، من غير إنترنت، من غير حساب، ومن غير إعلانات**.

Free, open-source Android app for deaf and hard-of-hearing users in Egypt. Share a WhatsApp voice note to it and read the Egyptian Arabic transcript — fully offline, no account, no ads.

## إزاي تستخدمه
1. في واتساب: اضغط مطولًا على الفويس نوت ← مشاركة ← **Be My Ears**.
2. أو افتح التطبيق واختار ملف صوت من الموبايل.
3. اقرا النص، وانسخه أو شاركه.

## التقنية
- الموديل: [TinyASR](https://github.com/dkaraush/tinyasr) بحزمة العربي وكود اللهجة `ar-EG` (حوالي 31 ميجا).
- النسخة الحالية (v0.2) بتشغّل نسخة WebAssembly الرسمية من TinyASR جوه WebView، وفك الصوت (Opus/‏m4a) بيتم بـMediaCodec في أندرويد وتحويله لـ16kHz mono.
- الموديل والـWASM بيتنزلوا وقت بناء الـAPK (شوف `models/fetch-models.sh`) وبيتضمّنوا جواه، فالتطبيق نفسه مش محتاج إنترنت خالص.
- TODO: النقل لـNative JNI (cargo-ndk فوق الـC API) لأداء أحسن على الموبايلات الضعيفة.

## البناء
```bash
./models/fetch-models.sh   # ينزّل الموديل والـWASM في assets
cd app && gradle assembleDebug
```
أو من GitHub Actions: كل push بيبني APK ويرفعه كـartifact.

## الترخيص
GPL-3.0-or-later — زي TinyASR والموديلات بتاعته. شوف `LICENSE` و`docs/PROVENANCE.md`.
