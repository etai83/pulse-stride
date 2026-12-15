# PulseStride Agent Verification Guide

> [!CAUTION]
> **HARD SAFETY RULES — READ BEFORE RUNNING ANY `adb` COMMAND:**
> 1. **NEVER install on the physical watch** (`127.0.0.1:6006` or any physical serial) without explicit owner approval **and** a verified backup of `pulse_stride.db` first. Target `emulator-5554` only.
> 2. **NEVER uninstall (`adb uninstall`) or run `adb shell pm clear com.harpaz.pulsestride`**. Walk history is stored only on-device in `pulse_stride.db`. Always upgrade in place with `adb -s emulator-5554 install -r ...`.
> 3. **NEVER restart the `adb` server** (`adb kill-server` and `adb start-server` are forbidden). The physical watch connects through the S26 phone relay (`R5GL30S5MCH` -> `127.0.0.1:6006`).
> 4. **NEVER touch Splash** (`com.itai.splash`, ports `8090`/`8096`).

---

## 1. Build Debug APK & Run Unit / Replay Tests

Run all unit tests (including `CadenceEngineTest`, `CadenceTileSyncTest`, and `ReplayModeEndToEndTest`) and build the debug APK:

```sh
./gradlew testDebugUnitTest assembleDebug
```

Run only the end-to-end replay tests:

```sh
./gradlew :app:testDebugUnitTest --tests '*ReplayModeEndToEndTest'
```

Output debug APK: `app/build/outputs/apk/debug/app-debug.apk`.

---

## 2. Install & Launch on `emulator-5554`

Check that `emulator-5554` is attached (do **not** run `adb kill-server` if it is not):

```sh
adb devices -l
```

Install in place (`-r`) and launch `MainActivity`:

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell am start -n com.harpaz.pulsestride/.MainActivity
```

---

## 3. DEBUG Replay Mode (Fake-Sensor Playback)

DEBUG builds include `DebugReplayReceiver` (`com.harpaz.pulsestride/.debug.DebugReplayReceiver`, action `com.harpaz.pulsestride.DEBUG_REPLAY`) and `MainActivity` debug extras. Release builds exclude `app/src/debug/` completely.

### Available Deterministic Fixtures (Fixed Random Seeds)
- `steady_optimal` (default seed `42`): 40s steady ~112 SPM optimal-zone walk + HR 117–124 BPM + recovery.
- `pause_resume` (default seed `1337`): 10s optimal walking -> 7s zero-step auto-pause -> resumed walking -> manual pause -> manual resume -> recovery.
- `warmup_transition` (default seed `2026`): 14s warm-up (~80 SPM, triggers under-pace warning) -> 12s optimal (~112 SPM) -> 10s fast (~132 SPM) -> recovery.

### Trigger Replay via Broadcast (`DebugReplayReceiver`)

Start a replay at 4x speed (optional `--el seed <long>`, `--ei speed <1..20>`, `--ez stop_before_recovery true|false`):

```sh
adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY \
  -n com.harpaz.pulsestride/.debug.DebugReplayReceiver \
  --es action start --es fixture steady_optimal --ei speed 4
```

Or launch `MainActivity` directly into a replay:

```sh
adb -s emulator-5554 shell am start -n com.harpaz.pulsestride/.MainActivity \
  --es debug_replay pause_resume --ei speed 4
```

Inspect replay logs:

```sh
adb -s emulator-5554 logcat -d -s PulseStrideReplay
```

---

## 4. Reaching Every Main Screen on `emulator-5554`

| Screen / State | Exact `adb -s emulator-5554` Command |
| :--- | :--- |
| **Idle / Ready** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action reset` |
| **Active Walk** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action start --es fixture steady_optimal --ei speed 10 --ez stop_before_recovery true` |
| **Pause (Manual)** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action pause` |
| **Auto-Pause** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action auto_pause` |
| **Resume** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action resume` |
| **Recovery** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action end` |
| **Summary** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action complete_recovery` (or `--es route Summary`) |
| **History / Compare** | `adb -s emulator-5554 shell am broadcast -a com.harpaz.pulsestride.DEBUG_REPLAY -n com.harpaz.pulsestride/.debug.DebugReplayReceiver --es action save` (or `--es route History`) |
| **Wear OS Cadence Tile** | Swipe to the **PulseStride Cadence** tile on the emulator watch carousel (or add it via long-press -> Edit/+ -> PulseStride Cadence). Tile transitions automatically through `IDLE` -> `LIVE` -> `PAUSED` -> `RECOVERY` -> `IDLE` as replay runs. |

You can also jump directly to any route (`ActiveWalk`, `Recovery`, `Summary`, `History`) via `MainActivity`:

```sh
adb -s emulator-5554 shell am start -n com.harpaz.pulsestride/.MainActivity --es debug_route History
```

---

## 5. Verify Idle Battery Safety (PR #3 Guardrails)

After resetting to Idle (`--es action reset`) or on a cold idle state, verify that PulseStride holds **0** active workout services, **0** active sensors, and **0** wake locks:

```sh
adb -s emulator-5554 shell "dumpsys activity services com.harpaz.pulsestride | grep -E 'ServiceRecord|WorkoutForegroundService' || echo '0 services'"
adb -s emulator-5554 shell "dumpsys sensorservice | grep -i pulsestride || echo '0 sensors'"
adb -s emulator-5554 shell "dumpsys power | grep -i pulsestride || echo '0 wakelocks'"
```

Expected:
- `WorkoutForegroundService` is **not** running (`CadenceTileService` may be bound by Wear SysUI).
- `0 sensors`
- `0 wakelocks`
