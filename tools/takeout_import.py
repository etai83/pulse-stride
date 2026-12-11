#!/usr/bin/env python3
"""Convert a Google Takeout health export into PulseStride walks.

Usage:
    python3 tools/takeout_import.py "<Takeout folder or .zip>" -o takeout_walks.json
    python3 tools/takeout_import.py <takeout> --all-day --months-back 12 -o out.json
    python3 tools/takeout_import.py <takeout> --include-legacy-fit -o out.json
    python3 tools/takeout_import.py <takeout> --existing-db pulse_stride.db -o out.json

Output (read by the watch's debug import, see tools/push_takeout_to_watch.sh):
    {"format": "pulsestride-walks", "version": 1, "walks": [{"id": "tk_<startMs>", ...}]}

Supported inputs (all found by file name, so a zip or an extracted folder both work):

1. Google Health (Pixel Watch / Fitbit, 2025+). VERIFIED against a real export (Nov 2026):
   Google Health/Health Fitness Data_GoogleData/UserExercises_<date>.csv
     exercise_start / exercise_end (UTC, ISO "Z"), utc_offset ("+03:00"), activity_name
     ("Outdoor Walk", "Stroller Walk", "Hike", ...), log_type (AUTO_DETECTED/TRACKER/MANUAL).
   In that export the per-exercise metric columns (tracker_*, summary_*) were all empty, so
   steps, distance and heart rate are computed from the time series in the same export:
   Google Health/Physical Activity_GoogleData/Steps/steps_<month>.csv       timestamp,steps,data source
   Google Health/Physical Activity_GoogleData/Distance/distance_<month>.csv timestamp,distance(m),data source
   Google Health/Physical Activity_GoogleData/Heart Rate/heart_rate_<day>.csv timestamp,beats per minute,data source
   Per walk the "Pixel Watch*" source is used; if it has nothing in the window, the single
   source with the most data in the window (e.g. MobileTrack) is used, never a sum of sources.
   Filled exercise metric columns are preferred if a future export has them.

2. Legacy Google Fit sessions (phone era), opt-in with --include-legacy-fit. VERIFIED format:
   Fit/All Sessions/<start>_WALKING.json  fitnessActivity, startTime/endTime (UTC), duration
   ("1338.8s", active time), aggregate[] com.google.step_count.delta / com.google.distance.delta.
   No heart rate.

3. Fitbit "Global Export Data/exercise-<n>.json" (older Fitbit-account exports). UNVERIFIED,
   based on public parsers; startTime has no zone, see --input-tz.

Morning filter: local start hour from the record's own UTC offset when it has one
(Google Health utc_offset, Fit file-name offset), otherwise --zone.
"""

from __future__ import annotations

import argparse
import csv
import io
import json
import re
import sqlite3
import sys
import zipfile
from bisect import bisect_left
from collections import Counter
from dataclasses import asdict, dataclass
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Dict, Iterable, Iterator, List, Optional, Tuple

try:
    from zoneinfo import ZoneInfo
except ImportError:  # pragma: no cover
    sys.exit("Python 3.9+ is required (zoneinfo)")

METERS_PER_MILE = 1609.344
DEDUP_WINDOW_MS = 2 * 60 * 1000
FITBIT_WALK_TYPE_IDS = {90013}  # Fitbit activityTypeId for "Walk"
UNIT_TO_METERS = {
    "kilometer": 1000.0, "kilometers": 1000.0, "km": 1000.0,
    "mile": METERS_PER_MILE, "miles": METERS_PER_MILE, "mi": METERS_PER_MILE,
    "meter": 1.0, "meters": 1.0, "m": 1.0,
}


@dataclass
class Walk:
    id: str
    startedAtMs: int
    endedAtMs: int
    activeDurationSec: int
    distanceMiles: float
    avgHrBpm: int
    avgCadenceSpm: int
    source: str = "takeout"
    activityName: str = ""
    logType: str = ""
    utcOffsetSec: Optional[int] = None
    origin: str = ""


# --------------------------------------------------------------------------- input files

class Inputs:
    """Lazy index of every file in a zip, a folder, or a single file (by relative name)."""

    def __init__(self, path: Path):
        self.path = path
        self._zip = None
        if path.is_dir():
            self.names = [str(p.relative_to(path)) for p in path.rglob("*") if p.is_file()]
        elif zipfile.is_zipfile(path):
            self._zip = zipfile.ZipFile(path)
            self.names = [i.filename for i in self._zip.infolist() if not i.is_dir()]
        else:
            self.names = [path.name]

    def read_bytes(self, name: str) -> bytes:
        if self._zip is not None:
            return self._zip.read(name)
        if self.path.is_dir():
            return (self.path / name).read_bytes()
        return self.path.read_bytes()

    def read_text(self, name: str) -> str:
        return self.read_bytes(name).decode("utf-8-sig", errors="replace")

    def matching(self, regex: str) -> List[str]:
        rx = re.compile(regex, re.IGNORECASE)
        return sorted(n for n in self.names if rx.search(n.replace("\\", "/")))


# --------------------------------------------------------------------------- parsing helpers

def parse_start(value: str, input_tz) -> Optional[datetime]:
    value = (value or "").strip()
    if not value:
        return None
    for fmt in ("%m/%d/%y %H:%M:%S", "%m/%d/%Y %H:%M:%S", "%Y-%m-%d %H:%M:%S"):
        try:
            return datetime.strptime(value, fmt).replace(tzinfo=input_tz)
        except ValueError:
            pass
    try:  # ISO 8601, possibly with its own offset (then that offset wins)
        v = value.replace("Z", "+00:00")
        v = re.sub(r"(\.\d{6})\d+", r"\1", v)  # Python 3.9 accepts at most 6 fraction digits
        dt = datetime.fromisoformat(v)
        return dt if dt.tzinfo else dt.replace(tzinfo=input_tz)
    except ValueError:
        return None


def parse_offset(value: str) -> Optional[int]:
    m = re.fullmatch(r"\s*([+-])(\d{2}):?(\d{2})\s*", value or "")
    if not m:
        return None
    sec = int(m.group(2)) * 3600 + int(m.group(3)) * 60
    return sec if m.group(1) == "+" else -sec


def to_float(v) -> Optional[float]:
    try:
        return None if v in (None, "") else float(v)
    except (TypeError, ValueError):
        return None


def to_ms(dt: datetime) -> int:
    return int(dt.timestamp() * 1000)


def is_walk(name: str, type_id) -> bool:
    try:
        if int(type_id) in FITBIT_WALK_TYPE_IDS:
            return True
    except (TypeError, ValueError):
        pass
    n = (name or "").strip().lower()
    return "walk" in n and "hike" not in n


def make_walk(start_ms: int, end_ms: int, active_sec: int, distance_m: float, steps: float,
              avg_hr: float, name: str, log_type: str, offset: Optional[int], origin: str) -> Walk:
    cadence = int(round(steps * 60.0 / active_sec)) if steps and active_sec > 0 else 0
    return Walk(
        id=f"tk_{start_ms}",
        startedAtMs=start_ms,
        endedAtMs=end_ms,
        activeDurationSec=active_sec,
        distanceMiles=round((distance_m or 0.0) / METERS_PER_MILE, 4),
        avgHrBpm=int(round(avg_hr or 0)),
        avgCadenceSpm=cadence,
        activityName=name,
        logType=log_type,
        utcOffsetSec=offset,
        origin=origin,
    )


# --------------------------------------------------------------------------- time series

class Series:
    """Sorted (epoch_ms, value) samples per data source."""

    def __init__(self):
        self.by_source: Dict[str, List[Tuple[int, float]]] = {}

    def add(self, source: str, t_ms: int, value: float):
        self.by_source.setdefault(source, []).append((t_ms, value))

    def finish(self):
        for v in self.by_source.values():
            v.sort()

    def window(self, start_ms: int, end_ms: int) -> Dict[str, List[float]]:
        out = {}
        for src, samples in self.by_source.items():
            lo = bisect_left(samples, (start_ms, float("-inf")))
            hi = bisect_left(samples, (end_ms, float("-inf")))
            if hi > lo:
                out[src] = [v for _, v in samples[lo:hi]]
        return out


def pick_source(win: Dict[str, List[float]]) -> Optional[List[float]]:
    """Prefer the watch; otherwise the single source with the most data. Never sum sources."""
    if not win:
        return None
    watch = [s for s in win if s.lower().startswith("pixel watch")]
    if watch:
        return max((win[s] for s in watch), key=lambda v: (len(v), sum(v)))
    return max(win.values(), key=lambda v: (sum(v), len(v)))


def load_series(inputs: Inputs, regex: str, value_col: str, days: Optional[set] = None) -> Series:
    series = Series()
    for name in inputs.matching(regex):
        if days is not None:
            m = re.search(r"(\d{4}-\d{2}-\d{2})\.csv$", name)
            if m and m.group(1) not in days:
                continue
        for row in csv.DictReader(io.StringIO(inputs.read_text(name))):
            v = to_float(row.get(value_col))
            dt = parse_start(row.get("timestamp", ""), timezone.utc)
            if v is None or dt is None:
                continue
            series.add(row.get("data source", "") or "unknown", to_ms(dt), v)
    series.finish()
    return series


# --------------------------------------------------------------------------- Google Health (verified)

GH_EXERCISES = r"Health Fitness Data_GoogleData/UserExercises[^/]*\.csv$"
GH_STEPS = r"Physical Activity_GoogleData/Steps/steps_[^/]*\.csv$"
GH_DISTANCE = r"Physical Activity_GoogleData/Distance/distance_[^/]*\.csv$"
GH_HR = r"Physical Activity_GoogleData/Heart Rate/heart_rate_[^/]*\.csv$"


def parse_google_health(inputs: Inputs, notes: List[str], stats: Counter) -> List[Walk]:
    rows = []
    for name in inputs.matching(GH_EXERCISES):
        rows += list(csv.DictReader(io.StringIO(inputs.read_text(name))))
    if not rows:
        return []
    stats["gh_exercises"] = len(rows)
    walk_rows = []
    for r in rows:
        if (r.get("deletion_reason") or "UNSPECIFIED") not in ("", "UNSPECIFIED"):
            stats["gh_deleted_skipped"] += 1
            continue
        if not is_walk(r.get("activity_name", ""), None):
            continue
        start = parse_start(r.get("exercise_start", ""), timezone.utc)
        end = parse_start(r.get("exercise_end", ""), timezone.utc)
        if start is None or end is None or end <= start:
            stats["gh_bad_times"] += 1
            continue
        walk_rows.append((r, start, end))
    stats["gh_walk_sessions"] = len(walk_rows)
    if not walk_rows:
        return []

    days = set()
    for _, start, end in walk_rows:
        d = start.date()
        while d <= end.date():
            days.add(d.isoformat())
            d += timedelta(days=1)
    steps = load_series(inputs, GH_STEPS, "steps")
    dist = load_series(inputs, GH_DISTANCE, "distance")
    hr = load_series(inputs, GH_HR, "beats per minute", days=days)

    walks = []
    for r, start, end in walk_rows:
        s_ms, e_ms = to_ms(start), to_ms(end)
        active_sec = int(round((e_ms - s_ms) / 1000))
        n_steps = to_float(r.get("summary_steps")) or to_float(r.get("tracker_total_steps")) \
            or to_float(r.get("manually_logged_total_steps"))
        if not n_steps:
            picked = pick_source(steps.window(s_ms, e_ms))
            n_steps = sum(picked) if picked else 0.0
        mm = to_float(r.get("summary_distance_mm")) or to_float(r.get("tracker_total_distance_mm")) \
            or to_float(r.get("manually_logged_total_distance_mm"))
        if mm:
            meters = mm / 1000.0
        else:
            picked = pick_source(dist.window(s_ms, e_ms))
            meters = sum(picked) if picked else 0.0
        avg_hr = to_float(r.get("summary_avg_heart_rate")) or to_float(r.get("tracker_avg_heart_rate"))
        if not avg_hr:
            picked = pick_source(hr.window(s_ms, e_ms))
            avg_hr = (sum(picked) / len(picked)) if picked else 0.0
        stats["gh_with_steps"] += 1 if n_steps else 0
        stats["gh_with_distance"] += 1 if meters else 0
        stats["gh_with_hr"] += 1 if avg_hr else 0
        walks.append(make_walk(s_ms, e_ms, active_sec, meters, n_steps, avg_hr,
                               r.get("activity_name", ""), r.get("log_type", ""),
                               parse_offset(r.get("utc_offset", "")), "google_health"))
    return walks


# --------------------------------------------------------------------------- legacy Google Fit (verified)

FIT_SESSIONS = r"(^|/)Fit/All Sessions/[^/]*\.json$"


def parse_legacy_fit(inputs: Inputs, notes: List[str], stats: Counter) -> List[Walk]:
    walks = []
    for name in inputs.matching(FIT_SESSIONS):
        try:
            j = json.loads(inputs.read_text(name))
        except json.JSONDecodeError:
            continue
        if (j.get("fitnessActivity") or "").lower() != "walking":
            continue
        start = parse_start(j.get("startTime", ""), timezone.utc)
        end = parse_start(j.get("endTime", ""), timezone.utc)
        if start is None or end is None or end <= start:
            continue
        stats["fit_walk_sessions"] += 1
        agg = {a.get("metricName"): (a.get("intValue") if a.get("intValue") is not None else a.get("floatValue"))
               for a in j.get("aggregate", [])}
        dur = re.match(r"([\d.]+)s", str(j.get("duration", "")))
        active_sec = int(round(float(dur.group(1)))) if dur else int((end - start).total_seconds())
        m = re.search(r"T\d{2}_\d{2}_[\d.]+([+-]\d{2})_(\d{2})_", Path(name).name)
        offset = parse_offset(f"{m.group(1)}:{m.group(2)}") if m else None
        walks.append(make_walk(to_ms(start), to_ms(end), active_sec,
                               float(agg.get("com.google.distance.delta") or 0.0),
                               float(agg.get("com.google.step_count.delta") or 0.0), 0.0,
                               "Walking (Google Fit)", "legacy_fit", offset, "legacy_fit"))
    return walks


# --------------------------------------------------------------------------- Fitbit Global Export (unverified)

FITBIT_EXERCISE = r"(^|/)exercise[-_]?\d*\.json$"


def parse_fitbit_exercise_json(inputs: Inputs, input_tz, notes: List[str], stats: Counter) -> List[Walk]:
    walks = []
    for name in inputs.matching(FITBIT_EXERCISE):
        try:
            entries = json.loads(inputs.read_text(name))
        except json.JSONDecodeError as exc:
            notes.append(f"skipped {name}: not JSON ({exc})")
            continue
        if not isinstance(entries, list):
            continue
        notes.append(f"parsed {name} with the UNVERIFIED Fitbit exercise-JSON mapping (--input-tz)")
        for e in entries:
            if not isinstance(e, dict) or not is_walk(e.get("activityName"), e.get("activityTypeId")):
                continue
            start = parse_start(e.get("startTime") or e.get("originalStartTime") or "", input_tz)
            total_ms = to_float(e.get("duration")) or to_float(e.get("originalDuration")) or 0.0
            if start is None or total_ms <= 0:
                continue
            stats["fitbit_walk_sessions"] += 1
            active_ms = to_float(e.get("activeDuration")) or total_ms
            unit = str(e.get("distanceUnit") or "Kilometer").strip().lower()
            dist = to_float(e.get("distance")) or 0.0
            s_ms = to_ms(start)
            walks.append(make_walk(
                s_ms, s_ms + int(total_ms), int(round(active_ms / 1000.0)),
                dist * UNIT_TO_METERS.get(unit, 1000.0),
                to_float(e.get("steps")) or 0.0, to_float(e.get("averageHeartRate")) or 0.0,
                str(e.get("activityName") or ""), str(e.get("logType") or ""), None, "fitbit_json"))
    return walks


def collect_walks(path: Path, input_tz, notes: List[str], stats: Counter,
                  include_legacy_fit: bool) -> List[Walk]:
    inputs = Inputs(path)
    walks = parse_google_health(inputs, notes, stats)
    walks += parse_fitbit_exercise_json(inputs, input_tz, notes, stats)
    legacy = inputs.matching(FIT_SESSIONS)
    if include_legacy_fit:
        walks += parse_legacy_fit(inputs, notes, stats)
    elif legacy:
        notes.append(f"{len(legacy)} legacy Google Fit session files present; add --include-legacy-fit to import their walks")
    stats["files_indexed"] = len(inputs.names)
    return walks


# --------------------------------------------------------------------------- filter / dedupe

def local_hour(w: Walk, zone) -> int:
    """Start hour in the walk's own recorded UTC offset, else in `zone`."""
    if w.utcOffsetSec is not None:
        tz = timezone(timedelta(seconds=w.utcOffsetSec))
        return datetime.fromtimestamp(w.startedAtMs / 1000, tz=tz).hour
    return datetime.fromtimestamp(w.startedAtMs / 1000, tz=zone).hour


def filter_walks(walks: Iterable[Walk], zone, morning_only: bool, start_hour: int, end_hour: int,
                 min_minutes: int, since_ms: Optional[int]) -> List[Walk]:
    out = []
    for w in walks:
        if w.activeDurationSec < min_minutes * 60:
            continue
        if since_ms is not None and w.startedAtMs < since_ms:
            continue
        if morning_only:
            hour = local_hour(w, zone)
            if not (start_hour <= hour < end_hour):
                continue
        out.append(w)
    return out


def dedupe(walks: List[Walk], existing_starts: List[Tuple[str, int]]) -> Tuple[List[Walk], int, int]:
    """Drop Takeout walks within 2 min of an existing (hc_/native) walk or of each other."""
    kept: List[Walk] = []
    dup_existing = dup_self = 0
    existing_sorted = sorted(s for _, s in existing_starts)
    for w in sorted(walks, key=lambda x: (x.startedAtMs, -x.activeDurationSec)):
        if any(abs(s - w.startedAtMs) <= DEDUP_WINDOW_MS for s in existing_sorted):
            dup_existing += 1
            continue
        if kept and abs(kept[-1].startedAtMs - w.startedAtMs) <= DEDUP_WINDOW_MS:
            dup_self += 1
            continue
        kept.append(w)
    return kept, dup_existing, dup_self


def load_existing(json_path: Optional[Path], db_path: Optional[Path]) -> List[Tuple[str, int]]:
    starts: List[Tuple[str, int]] = []
    if json_path:
        root = json.loads(json_path.read_text())
        items = root.get("walks", []) if isinstance(root, dict) else root
        starts += [(str(i.get("id", "")), int(i["startedAtMs"])) for i in items if "startedAtMs" in i]
    if db_path:
        con = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
        try:
            cols = {r[1] for r in con.execute("PRAGMA table_info(walk_sessions)")}
            q = "SELECT id, startedAtMs FROM walk_sessions"
            if "source" in cols:
                q += " WHERE source != 'takeout'"
            starts += [(r[0], int(r[1])) for r in con.execute(q)]
        finally:
            con.close()
    return starts


# --------------------------------------------------------------------------- main

def main(argv: Optional[List[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("input", type=Path, help="Takeout .zip, extracted folder, or a single exercise-*.json")
    ap.add_argument("-o", "--output", type=Path, default=Path("takeout_walks.json"))
    ap.add_argument("--zone", default="Asia/Jerusalem", help="zone for the morning filter (default Asia/Jerusalem)")
    ap.add_argument("--input-tz", default="UTC",
                    help="zone of naive Takeout timestamps (default UTC; UNVERIFIED, see docstring)")
    ap.add_argument("--all-day", action="store_true", help="disable the morning filter")
    ap.add_argument("--morning-start", type=int, default=5)
    ap.add_argument("--morning-end", type=int, default=11, help="exclusive hour (default 11)")
    ap.add_argument("--min-minutes", type=int, default=10)
    ap.add_argument("--months-back", type=int, default=None, help="only walks from the last N months")
    ap.add_argument("--existing-json", type=Path, help="pulsestride-walks JSON of already-synced walks")
    ap.add_argument("--existing-db", type=Path, help="copy of the watch's pulse_stride.db to de-duplicate against")
    ap.add_argument("--include-legacy-fit", action="store_true",
                    help="also import walking sessions from the old Google Fit export (Fit/All Sessions)")
    args = ap.parse_args(argv)

    zone = ZoneInfo(args.zone)
    input_tz = timezone.utc if args.input_tz.upper() == "UTC" else ZoneInfo(args.input_tz)
    notes: List[str] = []

    stats: Counter = Counter()
    all_walks = collect_walks(args.input, input_tz, notes, stats, args.include_legacy_fit)
    if not all_walks and not any(k.endswith("walk_sessions") for k in stats):
        print("No Google Health UserExercises CSV, Fitbit exercise JSON or Fit sessions found.", file=sys.stderr)
        return 2

    since_ms = None
    if args.months_back:
        since_ms = int((datetime.now(timezone.utc) - timedelta(days=30.44 * args.months_back)).timestamp() * 1000)
    filtered = filter_walks(all_walks, zone, not args.all_day, args.morning_start, args.morning_end,
                            args.min_minutes, since_ms)
    existing = load_existing(args.existing_json, args.existing_db)
    kept, dup_existing, dup_self = dedupe(filtered, existing)

    payload = {
        "format": "pulsestride-walks",
        "version": 1,
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "inputTz": args.input_tz,
        "walks": [{k: v for k, v in asdict(w).items()
                   if k not in ("activityName", "logType", "utcOffsetSec", "origin")} for w in kept],
    }
    args.output.write_text(json.dumps(payload, indent=1))

    hours = Counter(local_hour(w, zone) for w in all_walks)
    for k in sorted(stats):
        print(f"{k}: {stats[k]}", file=sys.stderr)
    print(f"walks in export: {len(all_walks)} " + str(dict(Counter(w.activityName for w in all_walks))), file=sys.stderr)
    if kept:
        first = datetime.fromtimestamp(kept[0].startedAtMs / 1000, tz=zone).date()
        last = datetime.fromtimestamp(kept[-1].startedAtMs / 1000, tz=zone).date()
        print(f"written walks span {first} .. {last}; by type "
              + str(dict(Counter(w.activityName for w in kept))), file=sys.stderr)
        print(f"written walks with HR: {sum(1 for w in kept if w.avgHrBpm)}, with steps/cadence: "
              f"{sum(1 for w in kept if w.avgCadenceSpm)}, with distance: {sum(1 for w in kept if w.distanceMiles)}",
              file=sys.stderr)
    print(f"after filters ({'all day' if args.all_day else f'{args.morning_start:02d}:00-{args.morning_end:02d}:00'},"
          f" >= {args.min_minutes} min): {len(filtered)}", file=sys.stderr)
    print(f"duplicates dropped: {dup_existing} vs existing, {dup_self} within export", file=sys.stderr)
    print(f"written: {len(kept)} -> {args.output}", file=sys.stderr)
    print(f"start hour histogram ({args.zone}, all walks; check it matches when you walk): "
          + " ".join(f"{h:02d}h:{hours[h]}" for h in sorted(hours)), file=sys.stderr)
    for n in sorted(set(notes)):
        print(f"note: {n}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
