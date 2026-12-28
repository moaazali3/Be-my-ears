# Design System — Braun Acoustic Instrument

Locked visual identity for **Be My Ears** (Android, Jetpack Compose + Material 3, RTL Arabic).
Reference comp: `.impeccable/mocks/decision/dir-c-instrument.jpg` (seed `a8065764`).

## Aesthetic Philosophy

A calm, precision acoustic instrument inspired by Braun industrial design. Zero marketing banners, zero emojis as UI icons, zero neon glow, zero decorative gradients. Every pixel serves legibility for deaf and hard-of-hearing users in Egypt.

## Color Tokens

### Light (Daylight default)
- `ground`: `#ECEBE6` (matte warm stone)
- `surface`: `#F5F4F0` (elevated sheets, nav bar, inputs)
- `ink`: `#1A1A18` (finalized text, primary buttons, active nav icons)
- `mutedInk`: `#6E6D68` (live unstable `partial` text, secondary labels)
- `hairline`: `#D2D0C8` (1dp structural dividers)
- `idleBar`: `#D4D2CA` (inactive acoustic meter segments)
- `signalOrange`: `#E65100` (STRICTLY reserved for active mic/live indicator, active meter bars, progress bar, slider thumb)
- `navIndicator`: `#E2DFD7`

### Dark (OLED / Night)
- `ground`: `#161614`
- `surface`: `#20201D`
- `ink`: `#ECEBE6`
- `mutedInk`: `#9B9A93`
- `hairline`: `#2F2F2A`
- `idleBar`: `#32322D`
- `signalOrange`: `#FF6D1A`
- `navIndicator`: `#2B2B26`

## Typography

- Primary face: **IBM Plex Sans Arabic** (`Regular`, `Medium`, `SemiBold`, `Bold`), bundled locally in `res/font/`.
- Reading canvas size: user-adjustable `18sp`–`36sp` (default `26sp`), `1.55x` line height, `sp` units to honor system `font_scale`.
- Finalized words use `ink`; live streaming `partial` words use `mutedInk` so users immediately distinguish stable vs in-progress text.

## Logo / App Icon

- Background: matte charcoal `#1A1A18`.
- Foreground mark (`ic_launcher_foreground.xml`): 3 concentric white quarter-circle acoustic arcs flowing into 4 rounded horizontal reading lines, paired with 1 precision signal-orange (`#E65100`) dot. No cartoon ear, no text inside the icon.

## Structure & Ergonomics

- Edge-to-edge Material 3 with full RTL (`LayoutDirection.Rtl`).
- 3-tab bottom `NavigationBar` in thumb zone using thin outlined Material vector icons only:
  1. `مباشر` (Live Caption + `AcousticMeter` + single Start/Stop pill button + contextual Save/Clear + Overlay entry)
  2. `فويس نوتس` (Voice Note reader + contextual Copy/Share + full scrollable History + single Pick pill button)
  3. `الإعدادات` (Font size slider with live preview, Theme mode, Custom Context Hint vocabulary wired to TinyASR `set_context`)
- Minimum touch target: `48dp × 48dp` for all icon buttons and interactive controls.
