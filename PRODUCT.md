# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Jetpack Compose + Material 3 (Kotlin) over Native Rust JNI TinyASR (arm64-v8a)

## Users

Deaf and hard-of-hearing users in Egypt, plus anyone in Egypt who needs fast offline Egyptian Arabic speech-to-text. Used on the metro, in lectures, clinics, cafes, and at home.

## Product Purpose

Convert Egyptian Arabic (`ar-EG`) speech into clear, readable text — from WhatsApp voice notes, live surrounding speech (microphone), and media playback (TikTok/YouTube floating overlay).

## Positioning

100% offline on-device Egyptian Arabic (`ar-EG`) ASR powered by Native Rust TinyASR (~31 MB model). Zero internet, zero account, zero ads, open-source GPL-3.0.

## Operating Context

One-handed Android phone usage in both bright Cairo daylight and dark rooms at night; quick Share-to-app from WhatsApp; continuous real-time reading during live conversations and video playback.

## Capabilities and Constraints

- Shipped (v0.3): Native Rust JNI TinyASR (`Transcription` + `Session` + `set_context`), WhatsApp voice note / audio file decoding (`MediaCodec`), local transcript history.
- Planned: v0.4 Live Caption (mic `AudioRecord` + `ForegroundService`), v0.5 Floating Overlay (`SYSTEM_ALERT_WINDOW` + `AudioPlaybackCapture`), v0.6 Speaker Diarization.
- Constraints: Android `minSdk 26`, `targetSdk 36`, RTL Arabic primary (`ar-EG`), offline-only.

## Brand Commitments

- Keep the name **Be My Ears**.
- Create a fresh visual identity and logo from scratch (do not carry over the old v0.2 teal/amber palette or old circular ear icon).

## Product Principles

1. **Reading canvas first** — zero marketing banners or decorative chrome stealing screen space.
2. **Visual feedback for deaf users** — show sound presence and level visually before words land.
3. **One-thumb Android ergonomics** — Material 3 navigation bar, 48dp+ touch targets, edge-to-edge insets, system Back.
4. **Calm, high-contrast legibility** — effortless reading in both bright daylight and OLED dark rooms.

## Accessibility & Inclusion

Primary audience is deaf and hard-of-hearing users. WCAG AAA contrast targets, respects Android `font_scale` (`sp` units), visual sound-level indicator, clear visual distinction between live unstable `partial` text and finalized `commit` text, and zero emojis used as UI icons.
