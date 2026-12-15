# PulseStride — Architecture & Engineering Notes

Durable decisions and operational guardrails for `etai83/pulse-stride` (`com.harpaz.pulsestride`), derived from the codebase, `git log`, and PRs #1–#4.

---

## 1. On-Watch Data & Install Safety

- **Never uninstall PulseStride or run `pm clear` on the watch.** All recorded walks live exclusively in the on-device Room database (`pulse_stride.db`). Uninstalling or clearing app data permanently destroys walk history.
- **Always upgrade in place with `adb install -r`** and back up `pulse_stride.db` before installing on a physical watch.
- **Google Walk Import de-duplication (`WalkSource`):** `PULSESTRIDE` (priority 3) > `HEALTH_CONNECT` (priority 2) > `TAKEOUT` (priority 1). Imported walks have no PulseStride recovery measurement, so `recoverySec` is treated as `"n/a"` in UI and comparisons.

## 2. Physical Watch Relay & ADB Guardrails

- **Physical watch ADB path:** The Pixel Watch is reached over `adb` via the S26 phone relay (`R5GL30S5MCH` -> `127.0.0.1:6006`).
- **Never restart the `adb` server** (`adb kill-server` / `adb start-server`) and never touch the relay; restarting `adb` breaks the forwarded phone-to-watch bridge.
- **Leave Splash alone:** `com.itai.splash` (ports `8090`/`8096`) is a separate service running on the host/relay — do not kill, reconfigure, or bind to those ports.

## 3. Wear OS Tile: Display-Only & Idle Battery Safety (PR #1, PR #3)

- **Display-only tile (`CadenceTileService`):** Commit `8cbb038` / PR #1 made the "PulseStride Cadence" tile display-only (tapping it opens the app to start/control walks rather than running workout logic inside the tile).
- **Zero idle sensors, services, or wakelocks (PR #3, `43e9309`):** ProtoLayout `PlatformHealthSources.heartRateBpm()` binds a live HR sensor whenever included in a tile layout. Including it in the `IDLE` tile caused continuous background battery drain. `CadenceTileLayout` now binds `PlatformHealthSources.heartRateBpm()` **only** when a walk is active/paused/recovering (`CadenceTileSyncTest` enforces this). When idle, `CadenceTileUpdater` stays quiet and `WorkoutForegroundService` is not running.
- **No phantom walks after process death (`309b709`):** `AppContainer.resumeOrphanedWalk()` checks `HealthServicesWorkoutTracker.reattachIfInProgress()` on foreground/tile creation rather than assuming a stale walk is still running.

## 4. Live Tile SPM & Batch-Safe Cadence (PR #4, `4f5fb9f`, `b1f705e`)

- **Why WHS `DataType.STEPS_PER_MINUTE`:** ProtoLayout `PlatformHealthSources` has no dynamic SPM/cadence binding (only HR, daily steps, floors, calories, distance). Therefore live tile SPM is sourced from Wear Health Services `ExerciseClient` `DataType.STEPS_PER_MINUTE` (with `DataType.STEPS` interval fallback and `STEPS_TOTAL` delta fallback).
- **Batch-safe `CadenceEngine`:** When the watch screen turns off, WHS batches step deliveries. Without batch awareness, the 10-second sliding window zero-clamped after 3s (`ZERO_CLAMP_MS`) and auto-paused after 5s (`AUTO_PAUSE_MS`), resetting live SPM to `0` on the tile. `CadenceEngine` now tracks `batchIntervalMs` and backfills continuous walking batches, and `WorkoutSessionAccumulator.onStepBaselineObserved` advances `lastStepBatchMs` on 0-step cumulative updates so idle gaps don't stretch into artificially low SPM.
- **Active-only `onTileEnterEvent` refresh & flush:** When the user swipes back to the tile during an active walk, `CadenceTileService.onTileEnterEvent` immediately requests a tile update and calls `AppContainer.flushActiveWalk()` (`ExerciseClient.flush()`). This is a strict no-op when `IDLE` or `COMPLETED` to preserve PR #3 battery safety.

## 5. Cadence Zones, Recovery & Foreground Service

- **Default optimal cadence range:** `100–120` SPM (`CadenceZones.DEFAULT_OPTIMAL_MIN = 100`, `DEFAULT_OPTIMAL_MAX = 120`, configurable bounds `90–135`, `DEFAULT_FAST_MAX = 135`).
- **Cadence smoothing & auto-pause:** `0.7 * instantaneous + 0.3 * previous` rolling average over a 10s window; readings > 220 SPM are discarded; 0-clamp after 3s without steps; auto-pause after > 5s without steps (auto-paused seconds are excluded from `In Zone %`).
- **Recovery detection (`RecoveryStateMachine`):** Recovery is met only when live HR stays `<= targetRestBpm` (default `80` BPM) for at least `3.0` consecutive seconds (`REQUIRED_CONSECUTIVE_MS = 3_000L`) on the monotonic clock.
- **Cumulative metric baseline (`cc6f4b8`):** `computeCumulativeDelta` treats the first cumulative `DISTANCE_TOTAL` / `STEPS_TOTAL` sample as the baseline with `0` delta so pre-walk daily totals are never credited to the walk.
- **Permission guard (`3146d15`):** `BODY_SENSORS` and `ACTIVITY_RECOGNITION` must be granted before starting `WorkoutForegroundService` (`foregroundServiceType="health|location"`).

## 6. Agent Testability & DEBUG Replay Isolation

- **Strict `src/debug` vs `src/release` separation:** `ReplayWorkoutTracker`, `ReplayFixtures`, `DebugSwitchableWorkoutTracker`, and `DebugReplayReceiver` live exclusively in `app/src/debug/`. `app/src/release/` provides a compile-time no-op `DebugReplayHooks`, guaranteeing zero replay code, zero receivers, and zero idle overhead in release builds.
- **Deterministic fixtures:** Built-in replay fixtures (`steady_optimal`, `pause_resume`, `warmup_transition`) use fixed `Random(seed)` seeds so unit tests and `emulator-5554` runs produce reproducible cadence, HR, and tile states.
