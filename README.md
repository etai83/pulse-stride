# PulseStride

PulseStride is a Wear OS app for walking workouts. It tracks walking **cadence** (steps per minute, SPM) and **heart rate** (BPM) live on the watch, shows which cadence zone you are in, and records walk history with heart-rate recovery and comparisons between walks.

It has two modules:

- **`:app`**: the Wear OS watch app (`com.harpaz.pulsestride`), with the cadence screen and the "PulseStride Cadence" tile.
- **`:phone`**: an optional Android phone companion that reads past walks from Health Connect and sends them to the watch over the Wearable Data Layer. See [docs/google-walk-import.md](docs/google-walk-import.md).

## Features

### "PulseStride Cadence" tile
- A **4-zone arc gauge** (Warm-up, Optimal, Fast, Peak) with a needle that points to your current cadence.
- A large **SPM** readout, a **zone pill** (for example "OPTIMAL ZONE" with its SPM range) and **BPM** with a heart icon.
- A footer with **Avg SPM** and **In Zone %** (the share of counted walking time spent in the Optimal range).
- States:
  - **Idle**: shows "TAP TO START".
  - **Acquiring**: waiting for the first cadence reading ("--").
  - **Live**: SPM, zone and BPM.
  - **Paused**: auto-paused when no steps are detected.
  - **Recovery**: after the walk ends, during the heart-rate recovery timer.
  - **HR lost**: a broken-heart icon when heart rate was seen and then lost.
- **Tap the tile** to open the app. When no walk is running, the tap also **starts a walk**.

### In-app cadence screen
- A 4-zone arc gauge with a **spring-animated needle** (no bounce).
- A **pulsing heart** icon that scales on each new BPM reading.
- An **always-on (ambient) view**: a low-power outline style that freezes values and refreshes them on the once-a-minute ambient update.
- **Haptics**: a click when you enter the Optimal zone, and a double pulse when you stay under target for more than 10 seconds.

### Cadence engine
A pure-Kotlin sliding-window engine that follows the product requirements:
- SPM comes from step timestamps in the last 10 seconds, smoothed with an exponential rolling average (`0.7 × current + 0.3 × previous`), recomputed every second.
- Readings above 220 SPM are discarded. After 3 seconds without steps the value drops to 0, and after more than 5 seconds the walk is auto-paused. Paused seconds don't count toward In Zone %.
- Zones: Warm-up (below Optimal), Optimal (default **100–120 SPM**), Fast (up to 135 SPM or Optimal max + 10) and Peak (above that). The Optimal range can be set between 90 and 135 SPM.

### Tests
- **16 cadence unit tests** in `app/src/test/java/com/harpaz/pulsestride/cadence/CadenceEngineTest.kt`.
- More unit tests cover walk data, history ranking, recovery and the import logic.

### Other
- Walk history with ranking and a Compare tab, a post-walk summary, and a heart-rate recovery timer.
- Importing Google walks from the phone companion (Health Connect) or a one-off Google Takeout export, with de-duplication.

## Add the tile on the watch
1. On the watch face, swipe left or right to the tiles.
2. Press and hold a tile, then tap **Edit** / **+** (Add tile).
3. Scroll to **PulseStride Cadence** and select it.
4. Swipe to the new tile. Tap it to open PulseStride (and start a walk if none is running).

## Build and install

Requirements: Android Studio or a JDK supported by Android Gradle Plugin 8.7 (JDK 17 or 21), plus the Android SDK. The watch app needs Wear OS (minSdk 34). The phone companion needs minSdk 28.

Create `local.properties` in the repo root with your SDK path (it is git-ignored):
```
sdk.dir=/path/to/Android/sdk
```

Build the debug APKs:
```bash
./gradlew :app:assembleDebug      # watch app  -> app/build/outputs/apk/debug/app-debug.apk
./gradlew :phone:assembleDebug    # phone app  -> phone/build/outputs/apk/debug/phone-debug.apk
```

### Wireless debugging with the watch
1. On the watch, turn on **Settings → Developer options → Wireless debugging**.
2. Tap **Pair new device** to get a pairing IP:port and a 6-digit code, then run:
   ```bash
   adb pair <watch-ip>:<pairing-port>
   ```
   and enter the code.
3. Connect using the IP:port shown on the Wireless debugging screen (this is different from the pairing port):
   ```bash
   adb connect <watch-ip>:<debug-port>
   adb devices
   ```

### Install
```bash
adb -s <watch-ip>:<debug-port> install -r app/build/outputs/apk/debug/app-debug.apk
# optional phone companion:
adb -s <phone-serial> install -r phone/build/outputs/apk/debug/phone-debug.apk
```

If you use both apps, install them with the same signing key, because the Wearable Data Layer only pairs apps that share a key and application ID.

## Tests
```bash
./gradlew :app:testDebugUnitTest                  # all watch unit tests
./gradlew :app:testDebugUnitTest --tests '*CadenceEngineTest'   # the 16 cadence tests
./gradlew :phone:testDebugUnitTest                # phone companion tests
```
Use JDK 17 or 21 to run the tests. See the known gaps below.

## Known gaps
- There is no settings UI for the Optimal cadence range. It is fixed at the default 100–120 SPM.
- The workout timer is not paused during auto-pause (only the In Zone % calculation skips paused seconds).
- How background step data behaves on a real watch has not been verified.
- 3 older Robolectric tests fail when run on Java 25.

## Project layout
```
app/      Wear OS watch app (cadence engine, cadence screen, tile, history, recovery)
phone/    Android phone companion (Health Connect walk import)
tools/    Google Takeout import scripts (takeout_import.py, push_takeout_to_watch.sh)
docs/     Google walk import notes
design/   Product requirements and design references
```
