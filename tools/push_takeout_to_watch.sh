#!/usr/bin/env bash
# Copy takeout_walks.json (from tools/takeout_import.py) into the PulseStride watch app and
# trigger the DEBUG-only import receiver. Requires a *debug* build of the feature/google-walk-import
# branch on the watch (run-as only works for debuggable apps).
#
#   tools/push_takeout_to_watch.sh takeout_walks.json [adb-serial]
set -euo pipefail
JSON="${1:?usage: $0 takeout_walks.json [adb-serial]}"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
PKG=com.harpaz.pulsestride
if [[ -n "${2:-}" ]]; then ADB="$ADB -s $2"; fi

$ADB exec-in run-as "$PKG" sh -c 'mkdir -p files && cat > files/takeout_walks.json' < "$JSON"
$ADB logcat -c || true
$ADB shell am broadcast -a com.harpaz.pulsestride.DEBUG_IMPORT_TAKEOUT \
    -n "$PKG/.debug.DebugTakeoutImportReceiver"
sleep 3
$ADB logcat -d -s PulseStrideImport:V | tail -n 5
