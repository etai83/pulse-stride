"""Run: python3 -m unittest tools/test_takeout_import.py"""
import json
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import takeout_import as ti  # noqa: E402

FIXTURE = Path(__file__).resolve().parent / "fixtures" / "exercise-0.json"


class TakeoutImportTest(unittest.TestCase):
    def run_tool(self, *extra):
        with tempfile.TemporaryDirectory() as d:
            zpath = Path(d) / "takeout.zip"
            with zipfile.ZipFile(zpath, "w") as zf:
                zf.write(FIXTURE, "Takeout/Fitbit/Global Export Data/exercise-0.json")
            out = Path(d) / "out.json"
            rc = ti.main([str(zpath), "-o", str(out), *extra])
            self.assertEqual(rc, 0)
            return json.loads(out.read_text())

    def test_morning_walks_utc_input_deduped(self):
        data = self.run_tool()
        self.assertEqual(data["format"], "pulsestride-walks")
        walks = data["walks"]
        # 04:30 UTC = 06:30 Jerusalem (morning); 04:31 duplicate dropped; 15:00 UTC afternoon;
        # 5-minute walk too short; run and hike are not walks.
        self.assertEqual(len(walks), 1)
        w = walks[0]
        self.assertTrue(w["id"].startswith("tk_"))
        self.assertEqual(w["activeDurationSec"], 1800)
        self.assertEqual(w["avgCadenceSpm"], 132)  # 3960 steps / 30 min
        self.assertAlmostEqual(w["distanceMiles"], 3.1 / 1.609344, places=3)
        self.assertEqual(w["source"], "takeout")

    def test_all_day_and_miles(self):
        walks = self.run_tool("--all-day")["walks"]
        self.assertEqual(len(walks), 2)
        self.assertAlmostEqual(walks[1]["distanceMiles"], 1.2, places=3)

    def test_existing_hc_walk_wins(self):
        start = ti.parse_start("11/20/26 04:32:00", ti.timezone.utc)
        with tempfile.TemporaryDirectory() as d:
            ex = Path(d) / "existing.json"
            ex.write_text(json.dumps({"walks": [{"id": "hc_x", "startedAtMs": int(start.timestamp() * 1000)}]}))
            walks = self.run_tool("--existing-json", str(ex))["walks"]
        self.assertEqual(walks, [])

    def test_input_tz_shifts_morning_window(self):
        # Interpreted as Jerusalem wall clock, 04:30 is before 05:00 -> filtered out.
        self.assertEqual(self.run_tool("--input-tz", "Asia/Jerusalem")["walks"], [])


GH_HEADER = ("exercise_id,exercise_start,exercise_end,utc_offset,activity_name,log_type,"
             "summary_steps,summary_distance_mm,summary_avg_heart_rate,deletion_reason")


def build_google_health(root: Path):
    """Synthetic export with the real Google Health file layout and headers (fake values)."""
    gh = root / "Google Health"
    ex = gh / "Health Fitness Data_GoogleData"
    ex.mkdir(parents=True)
    (ex / "UserExercises_2026-02-05.csv").write_text("\n".join([
        GH_HEADER,
        # 04:00Z +03:00 = 07:00 local, 30 min: morning walk, metrics from time series
        "1,2026-11-20T04:00:00Z,2026-11-20T04:30:00Z,+03:00,Outdoor Walk,AUTO_DETECTED,,,,UNSPECIFIED",
        # 07:00 local again, stroller walk 20 min with filled summary columns
        "2,2026-11-21T04:00:00Z,2026-11-21T04:20:00Z,+03:00,Stroller Walk,AUTO_DETECTED,2400,1600000,98,UNSPECIFIED",
        # 14:00Z = 17:00 local: afternoon
        "3,2026-11-22T14:00:00Z,2026-11-22T14:40:00Z,+03:00,Outdoor Walk,AUTO_DETECTED,,,,UNSPECIFIED",
        "4,2026-11-23T04:00:00Z,2026-11-23T05:00:00Z,+03:00,Hike,AUTO_DETECTED,,,,UNSPECIFIED",
    ]) + "\n")
    pa = gh / "Physical Activity_GoogleData"
    for d in ("Steps", "Distance", "Heart Rate"):
        (pa / d).mkdir(parents=True)
    steps = ["timestamp,steps,data source"]
    dist = ["timestamp,distance,data source"]
    for m in range(30):
        steps.append(f"2026-11-20T04:{m:02d}:00Z,110,Pixel Watch 4")
        steps.append(f"2026-11-20T04:{m:02d}:00Z,90,MobileTrack")  # must not be summed
        dist.append(f"2026-11-20T04:{m:02d}:00Z,80.0,Pixel Watch 4")
    steps.append("2026-11-20T05:00:00Z,999,Pixel Watch 4")  # outside the walk
    (pa / "Steps" / "steps_2026-11-01.csv").write_text("\n".join(steps) + "\n")
    (pa / "Distance" / "distance_2026-11-01.csv").write_text("\n".join(dist) + "\n")
    hr = ["timestamp,beats per minute,data source"]
    hr += [f"2026-11-20T04:{m:02d}:30Z,{100 + (m % 2) * 10}.0,Pixel Watch 4" for m in range(30)]
    (pa / "Heart Rate" / "heart_rate_2026-11-20.csv").write_text("\n".join(hr) + "\n")
    fit = root / "Fit" / "All Sessions"
    fit.mkdir(parents=True)
    (fit / "2020-05-01T07_10_00.000+03_00_WALKING.json").write_text(json.dumps({
        "fitnessActivity": "walking", "startTime": "2020-05-01T04:10:00.000Z",
        "endTime": "2020-05-01T04:50:00.000Z", "duration": "1800.5s",
        "aggregate": [{"metricName": "com.google.step_count.delta", "intValue": 3000},
                      {"metricName": "com.google.distance.delta", "floatValue": 2414.0}]}))


class GoogleHealthTest(unittest.TestCase):
    def run_dir(self, *extra):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d) / "Takeout 4"
            build_google_health(root)
            out = Path(d) / "out.json"
            self.assertEqual(ti.main([str(root), "-o", str(out), *extra]), 0)
            return json.loads(out.read_text())["walks"]

    def test_morning_walks_with_time_series_metrics(self):
        walks = self.run_dir()
        self.assertEqual(len(walks), 2)
        w = walks[0]
        self.assertEqual(w["activeDurationSec"], 1800)
        self.assertEqual(w["avgCadenceSpm"], 110)      # watch only, not watch + phone
        self.assertAlmostEqual(w["distanceMiles"], 2400 / 1609.344, places=3)
        self.assertEqual(w["avgHrBpm"], 105)
        s = walks[1]
        self.assertEqual(s["avgCadenceSpm"], 120)      # 2400 steps / 20 min from summary
        self.assertAlmostEqual(s["distanceMiles"], 1600 / 1609.344, places=3)
        self.assertEqual(s["avgHrBpm"], 98)

    def test_all_day_and_legacy_fit(self):
        self.assertEqual(len(self.run_dir("--all-day")), 3)
        walks = self.run_dir("--include-legacy-fit")
        self.assertEqual(len(walks), 3)
        legacy = walks[0]
        self.assertEqual(legacy["activeDurationSec"], 1800)
        self.assertEqual(legacy["avgCadenceSpm"], 100)
        self.assertEqual(legacy["avgHrBpm"], 0)


if __name__ == "__main__":
    unittest.main()
