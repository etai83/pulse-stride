---
name: "PulseStride"
description: "Wear OS dark-first OLED design system for a Pixel Watch 4 daily walking workout and heart-rate recovery tracker."
---

## Overview

PulseStride is a glanceable, dark-first Wear OS design system crafted for the circular OLED display of the Google Pixel Watch 4. Designed for outdoor daily walks and post-walk heart rate recovery tracking, it pairs high-luminance electric-mint accents with deep forest-charcoal surfaces to maximize legibility in bright daylight while preserving battery life and preventing OLED halation.

The visual language follows Material 3 Expressive for Wear OS: generous pill-shaped tap targets, curved edge-hugging radial arcs, bold geometric numerals with `tabular-nums`, and zero visual clutter. Every screen centers on one primary metric or state so the wearer can read pace, heart rate, and recovery progress at a single wrist-raise.

## Colors

All colors are calibrated for an OLED dark-only watch interface (`#0F150E` primary canvas, `#171D16` to `#262C24` tonal elevation containers). **Primary** (`#94F990`) signals active walking state, target completion, and primary actions. **Secondary** (`#A8D1A1`) supports cadence and distance telemetry. **Tertiary** (`#FFB49E`) highlights heart rate zones and the 75 bpm resting recovery target.

```yaml
colors:
  primary: "#94F990"
  on-primary: "#00390A"
  primary-container: "#78DC77"
  on-primary-container: "#006018"
  secondary: "#A8D1A1"
  on-secondary: "#143815"
  secondary-container: "#2B4F2A"
  on-secondary-container: "#C3EEBC"
  tertiary: "#FFB49E"
  on-tertiary: "#512314"
  tertiary-container: "#7A4333"
  on-tertiary-container: "#FFDBD1"
  error: "#FFB4AB"
  on-error: "#690005"
  error-container: "#93000A"
  on-error-container: "#FFDAD6"
  background: "#0A1009"
  on-background: "#DEE4D9"
  surface: "#0F150E"
  surface-container-low: "#171D16"
  surface-container: "#1B211A"
  surface-container-high: "#262C24"
  surface-container-highest: "#30362E"
  on-surface: "#DEE4D9"
  on-surface-variant: "#BECAB9"
  outline: "#899484"
  outline-variant: "#3F4A3C"
  watch-bezel: "#141615"
```

## Typography

**Space Grotesk** drives large glanceable metrics and workout titles with crisp geometric clarity. **Geist** handles compact labels and action buttons, while **Geist Mono** anchors timers, BPM readouts, and tabular telemetry so numbers never jitter as they tick.

```yaml
typography:
  display-lg:
    fontFamily: "Space Grotesk"
    fontSize: 44px
    fontWeight: 700
    lineHeight: 48px
    letterSpacing: -1px
  display-lg-mobile:
    fontFamily: "Space Grotesk"
    fontSize: 32px
    fontWeight: 700
    lineHeight: 36px
    letterSpacing: -0.5px
  headline-lg:
    fontFamily: "Space Grotesk"
    fontSize: 24px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: -0.25px
  headline-md:
    fontFamily: "Space Grotesk"
    fontSize: 20px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: 0px
  title-md:
    fontFamily: "Geist"
    fontSize: 15px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  body-md:
    fontFamily: "Geist"
    fontSize: 13px
    fontWeight: 400
    lineHeight: 18px
    letterSpacing: 0px
  label-lg:
    fontFamily: "Geist"
    fontSize: 13px
    fontWeight: 600
    lineHeight: 16px
    letterSpacing: 0.25px
  label-sm:
    fontFamily: "Geist"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 14px
    letterSpacing: 0.4px
  mono-lg:
    fontFamily: "Geist Mono"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 32px
    letterSpacing: -0.5px
  mono-md:
    fontFamily: "Geist Mono"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  mono-sm:
    fontFamily: "Geist Mono"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Designed around a circular 348px Pixel Watch 4 viewport centered within a 390px mobile preview frame. Content respects a 20px circular safe inset so no text or button clips at the curved glass edge. A strict 4px base grid governs all padding and gaps.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 24px
  watch-inset: 20px
```

## Elevation & Depth

Tonal layering replaces drop shadows on the OLED display. Hierarchy steps outward from the `surface` (`#0F150E`) watch canvas to `surface-container-low` (`#171D16`) metric tiles and `surface-container-high` (`#262C24`) interactive pills. Subtle 1px `outline-variant` rings are reserved for the physical watch bezel and active target chips.

## Shapes

Every interactive control and metric tile uses full pill (`9999px`) or generous circular-friendly radii (`20px`–`24px`) that echo the round Pixel Watch 4 silhouette.

```yaml
rounded:
  sm: 8px
  DEFAULT: 16px
  md: 20px
  lg: 24px
  full: 9999px
```

## Motion & Micro-interaction

Interactions feel immediate and tactile, matching Wear OS wrist-raise responsiveness. Button presses settle in 100ms; state transitions between active walk, recovery timer, and summary decelerate smoothly over 220ms. Heart-rate pulse indicators and radial progress arcs animate `transform`, `opacity`, and `stroke-dashoffset` only.

```yaml
motion:
  state-change:
    duration: 100ms
    delay: 0ms
    timingFunction: ease-out
  surface-enter:
    duration: 220ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  pulse-beat:
    duration: 800ms
    delay: 0ms
    timingFunction: ease-in-out
```

## Voice & Content Strategy

- **Tone:** Direct, encouraging, and telemetry-first—never chatty.
- **Capitalisation:** Sentence case for labels and actions (`End walk`, `Start recovery`, `Target 75 bpm`); uppercase only for ultra-short micro-units (`BPM`, `SPM`, `MI`, `MIN`).
- **Numbers & Units:** Always use `tabular-nums` (`Geist Mono` or `Space Grotesk` with `tabular-nums`). Distance in miles (`2.41 mi`), elapsed time in `MM:SS` (`34:18`), heart rate in `bpm`, cadence in `spm` (steps/min).
- **Action Labels:** Short verb-first labels sized for round watch buttons (`Pause`, `End walk`, `Start recovery`, `Save walk`).

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Chip** → `@components/chip.html` — `chip-action`, `chip-input`, `chip-with-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
