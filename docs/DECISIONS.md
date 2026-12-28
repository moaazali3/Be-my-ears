# قرارات
- الاسم: **Be My Ears** ووصف عربي «اقرا الفويس نوت بالمصري» (اختاره معاذ 2026-12-28).
- اللهجة: `ar-EG` افتراضيًا.
- أوفلاين بالكامل: الموديل جوه الـAPK، مفيش سيرفر ولا حساب ولا إعلانات.
- GPL-3.0 لأن TinyASR والموديل GPL.
- v0.2 (2026-12-28): engine singleton (model stays loaded across reopen/rotation), state-machine UI, history, dark/light, icon. Accuracy: beam 1 (greedy) -> beam 4 full-context second pass; loudness normalisation; windowed-sinc anti-aliased 48k->16k resample; PCM-float decode; 0.3s silence padding; binary PCM transfer instead of base64. Bench on samples/WhatsApp notes/meeting: beam4 cleaner, similar word count; remaining dropped words on fast/noisy speech are mostly the ~60M model's limit, not pipeline.
