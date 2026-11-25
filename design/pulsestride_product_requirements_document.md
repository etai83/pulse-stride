# PulseStride — Product Requirements Document (PRD)

**Target Device:** Google Pixel Watch 4 (Wear OS 5+, circular OLED display)  
**Design System:** PulseStride (`DESIGN.md`, `tailwind.config.js`, `components/*.html`)  
**Scope:** Daily walking workout logger, post-walk heart rate recovery timer (to 75 bpm resting target), workout summary, and historical walk comparison.

---

## 1. Product Overview

PulseStride is a glanceable, dark-first Wear OS walking tracker built for the circular OLED screen of the Pixel Watch 4. During a walk, it logs **distance**, **elapsed time**, **average heart rate**, and **average cadence (steps per minute)**. Immediately upon ending a walk—or manually on demand—it measures how long it takes the user's heart rate to return to their resting target (**75 bpm** default, adjustable on the watch). After saving, the user can review past walks and see how the latest walk ranks across every category compared to all previous walks.

---

## 2. Screen & Card Architecture

All four screens share a circular `320×320` OLED safe area (`20px` circular inset) with tonal dark surfaces (`#0F150E` base, `#171D16`–`#262C24` containers) and `tabular-nums` monospaced telemetry.

### 2.1 Active Walking Workout
- **Top Status Row:** Current time (`HH:MM`) + `Walking` / `Paused` pill badge.
- **Hero Metric:** Elapsed workout time (`MM:SS`, `display-lg-mobile`).
- **3-Column Telemetry Card Grid (`card-elevated`):**
  - **Dist:** Live cumulative distance in miles (`0.00 mi`).
  - **Avg HR:** Running session average heart rate (`bpm`).
  - **Cadence:** Running session average steps per minute (`spm`).
- **Bottom Controls:**
  - `Pause / Resume` circular icon button (`button-icon`).
  - `End walk` pill button (`button-with-icon`) — stops the workout and automatically transitions to the **Heart Rate Recovery Timer**.

### 2.2 Heart Rate Recovery Timer
- **Outer Radial Progress Ring:** SVG arc hugging the watch bezel, filling as live heart rate approaches the resting target (`targetRestBpm`).
- **Top Status Row:** Current time + `Auto recovery` mode indicator.
- **Center Telemetry:**
  - Elapsed recovery timer (`MM:SS`, `display-lg-mobile`).
  - Live heart rate readout (`bpm` in `mono-lg`).
  - **Interactive Target Chip (`chip-with-icon`):** Displays `Target: 75 bpm`. Tapping opens an inline full-circle stepper overlay (`50–110 bpm`, `-` / `+` 1 bpm increments, `Set target` confirmation).
- **Bottom Controls:**
  - `Replay` circular icon button (`button-icon`) — resets and manually starts/restarts the recovery timer.
  - `Pause / Start` primary pill button (`button-primary`) — pauses or manually starts the timer.

### 2.3 Completed Walk Summary
- **Header:** `Walk logged` + timestamp (`Nov 25 • 2:40 PM`).
- **HR Recovery Outcome Card (`card-action`):** Full-width pill displaying `Recovery to 75 bpm`, final recovery duration (`MM:SS`), and a `Met` status badge once target BPM is reached.
- **2×2 Telemetry Card Grid (`card-elevated`):**
  - **Distance** (`mi`)
  - **Time** (`MM:SS`)
  - **Avg HR** (`bpm`)
  - **Avg Cadence** (`spm`)
- **Bottom Action:** `Save walk` primary pill button (`button-primary`) commits the session to local watch storage.

### 2.4 Walk History & Comparison
- **Segmented Tab Switcher:** `Compare` (default active) and `All walks (N)`. Only the active panel is rendered visible; the inactive panel is hidden.
- **Compare Tab (2-Column Grid of `card-elevated`):**
  - **HR Recovery Card (Full-width, `col-span-2`):** Shows today's recovery time (`02:18`), delta vs. personal average (`-18s`), and overall rank badge (`#2 / 15`).
  - **Dist Card:** Today's distance (`2.41 mi`) + rank badge (`#3`).
  - **Time Card:** Today's duration (`34:18`) + rank badge (`#4`).
  - **Avg HR Card:** Today's average heart rate (`128 bpm`) + rank badge (`#6`).
  - **Cadence Card:** Today's average steps/min (`118 spm`) + rank badge (`#2`).
- **All Walks Tab:** Scrollable vertical list of chronological walk cards, each showing date, `Rec MM:SS`, `Distance • Duration`, and `Avg HR • Avg Cadence`.

---

## 3. Data Model & Ranking Logic

### 3.1 `WalkSession` Record
```json
{
  "id": "walk_20261125_1403",
  "startedAt": "2026-11-25T14:03:00-08:00",
  "durationSec": 2058,
  "distanceMi": 2.41,
  "avgHrBpm": 128,
  "avgCadenceSpm": 118,
  "targetRestBpm": 75,
  "recoverySec": 138,
  "recoveryMet": true
}
```

### 3.2 Category Ranking Rules (`Compare` Tab)
For `N` total logged walks:
- **Lower is better (ascending sort):** `HR Recovery` (`recoverySec`), `Avg HR` (`avgHrBpm`).
- **Higher is better (descending sort):** `Distance` (`distanceMi`), `Duration` (`durationSec`), `Avg Cadence` (`avgCadenceSpm`).
- **Delta Calculation:** `currentValue - mean(allWalks)` formatted with `+` or `-` sign.

---

## 4. Wear OS Sensor & Functional Requirements

1. **Telemetry Sampling:** Use Wear OS **Health Services** (`ExerciseClient` for `WALKING`) to stream distance, step count/cadence, and heart rate at 1 Hz.
2. **Average Calculations:**
   - `avgHrBpm` = arithmetic mean of valid HR samples while workout state is `ACTIVE` (exclude `PAUSED` intervals).
   - `avgCadenceSpm` = `totalActiveSteps / (activeDurationSec / 60)`.
3. **Recovery Detection:**
   - Triggered automatically when the user taps `End walk`, or manually via `Start` / `Replay` on the Recovery screen.
   - Stops and marks `recoveryMet = true` when live HR remains `<= targetRestBpm` for 3 consecutive seconds (prevents single-beat sensor noise from prematurely ending recovery).
   - Persist `targetRestBpm` in local preferences (`DataStore` / `SharedPreferences`) so user adjustments carry forward to future walks.
4. **Offline Persistence:** Store all `WalkSession` records locally on the watch (Room / SQLite) so History & Comparison work without a phone connection.

---

## 5. Acceptance Criteria

- [ ] All 4 screens respect the `20px` circular safe inset with zero text clipping at the round bezel edge.
- [ ] All numeric readouts (timers, distance, BPM, SPM, ranks) use `tabular-nums` to prevent horizontal jitter during live updates.
- [ ] On **Walk History & Comparison**, all 5 comparison categories (including **Cadence**) are visible simultaneously on the `Compare` tab without requiring vertical scroll.
- [ ] Adjusting the resting BPM target on the watch updates the active recovery threshold and persists for subsequent walks.
