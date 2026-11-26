# Importing Google walks into PulseStride

Branch: `feature/google-walk-import`. Two paths feed the same Room table (`walk_sessions`,
schema v2, `source` column):

| Path | id prefix | source | When |
|---|---|---|---|
| Recorded on the watch by PulseStride | `walk_` | `pulsestride` | always |
| Phone companion (`:phone`) reading Health Connect | `hc_<startMs>` | `health_connect` | ongoing, tap Sync |
| Google Takeout one-off (`tools/takeout_import.py`) | `tk_<startMs>` | `takeout` | once, history backfill |

De-duplication (watch side, `WalkImportMerger`): walks starting within 2 minutes of each other are
the same walk; priority `pulsestride` > `health_connect` > `takeout`. A `hc_` walk replaces a `tk_`
one; nothing ever replaces a PulseStride-recorded walk. Imported walks have no recovery value:
they show a "Google" tag in All walks, "n/a" for HR recovery, and are left out of the recovery rank
(and of the HR / cadence ranks when those are 0). The Compare tab compares the latest
PulseStride-recorded walk (falls back to the latest walk of any source).

## 1. Takeout one-off

1. takeout.google.com -> Deselect all -> Fitbit (may be listed as Google Health) -> .zip.
2. On the Mac mini (or any machine with the repo):
   ```
   python3 tools/takeout_import.py ~/Downloads/takeout-XXXX.zip -o takeout_walks.json
   ```
   Real export layout (verified Nov 2026): walks come from
   `Google Health/Health Fitness Data_GoogleData/UserExercises_*.csv` (Outdoor Walk, Stroller Walk);
   its metric columns were empty, so steps / distance / HR are summed from the Steps, Distance and
   Heart Rate time series (Pixel Watch source preferred, sources never added together).
   Older phone-era Google Fit walks (`Fit/All Sessions`, no HR) are opt-in: `--include-legacy-fit`.
   Options: `--all-day`, `--months-back N`, `--min-minutes 10`, `--morning-start 5 --morning-end 11`,
   `--input-tz UTC|Asia/Jerusalem`, `--existing-db pulse_stride.db`.
   Morning = local start hour from each walk's own `utc_offset`. `--input-tz` only matters for the
   older Fitbit `exercise-*.json` format, whose zone is unconfirmed.
3. Install the debug build of this branch on the watch, then:
   ```
   tools/push_takeout_to_watch.sh takeout_walks.json
   ```
   It streams the file into the app's private `files/` with `adb exec-in run-as`, fires the
   debug-only `DebugTakeoutImportReceiver`, and prints the `PulseStrideImport` log line
   (parsed / inserted / replaced / skipped).

## 2. Phone companion (ongoing)

`phone/` is a small Compose app with the same applicationId (`com.harpaz.pulsestride`) so the
Wearable Data Layer pairs it with the watch app; both must be signed with the same key.

1. In the Google Health app on the phone: Connections -> Partner apps -> Health Connect, allow
   Exercise, Steps, Distance, Heart rate, and past data.
2. Open PulseStride Sync -> Grant Health Connect access (Exercise, Steps, Distance, Heart rate,
   past data).
3. Pick months back, keep "Morning walks only" (05:00-11:00 Asia/Jerusalem, 10+ min) or turn it off,
   tap Sync walks to watch. Walks go as DataItems under `/pulsestride/walks/<syncId>/<batch>`;
   the watch's `WalkDataLayerListenerService` upserts them and deletes the items.
