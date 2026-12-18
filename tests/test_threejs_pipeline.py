import math
import unittest

from engine.threejs.timing import build_timing_map
from engine.threejs.qa import validate_project


class AudioTimingTests(unittest.TestCase):
    def test_audio_timing_expands_scene_to_fit_narration(self):
        story = {"scenes": [
            {"id": "a", "duration": 1, "narration": "Hello there."},
            {"id": "b", "duration": 2, "narration": "Second scene."},
        ]}
        result = build_timing_map(story, [1.5, 1.0], fps=10, pad=0.2)
        self.assertEqual(result["scenes"][0]["frame_count"], 17)
        self.assertEqual(result["scenes"][0]["duration_seconds"], 1.7)
        self.assertEqual(result["scenes"][1]["start_seconds"], 1.7)
        self.assertEqual(result["total_frames"], 37)
        self.assertEqual(result["total_seconds"], 3.7)

    def test_frame_boundaries_are_contiguous_and_cover_total(self):
        story = {"scenes": [
            {"id": "a", "duration": 0.11, "narration": "One."},
            {"id": "b", "duration": 0.17, "narration": "Two."},
            {"id": "c", "duration": 0.21, "narration": "Three."},
        ]}
        result = build_timing_map(story, [0.04, 0.06, 0.08], fps=15, pad=0.01)
        rows = result["scenes"]
        self.assertEqual(rows[0]["start_frame"], 0)
        for previous, current in zip(rows, rows[1:]):
            self.assertEqual(previous["end_frame"], current["start_frame"])
        self.assertEqual(sum(row["frame_count"] for row in rows), result["total_frames"])
        self.assertEqual(rows[-1]["end_frame"], result["total_frames"])

    def test_audio_sample_boundaries_follow_video_frame_clock(self):
        story = {"scenes": [
            {"duration": 1, "narration": "First."},
            {"duration": 1, "narration": "Second."},
        ]}
        result = build_timing_map(story, [0.5, 0.6], fps=30, sample_rate=48000)
        rows = result["scenes"]
        self.assertEqual(rows[0]["start_sample"], 0)
        self.assertEqual(rows[0]["end_sample"], rows[1]["start_sample"])
        self.assertEqual(sum(row["audio_samples"] for row in rows), result["total_audio_samples"])
        self.assertEqual(result["total_audio_samples"], round(result["total_frames"] * 48000 / 30))

    def test_narration_longer_than_estimate_is_never_cut(self):
        result = build_timing_map(
            {"scenes": [{"duration": 0.5, "narration": "Long narration."}]},
            [3.2], fps=25, pad=0.18
        )
        row = result["scenes"][0]
        self.assertGreaterEqual(row["duration_seconds"], row["voice_seconds"] + 0.18)
        self.assertGreaterEqual(row["audio_samples"], math.ceil(3.38 * 48000))

    def test_rejects_mismatched_voice_tracks(self):
        with self.assertRaisesRegex(ValueError, "One measured narration"):
            build_timing_map({"scenes": [{"narration": "hello"}]}, [], fps=15)

    def test_rejects_invalid_fps_and_negative_padding(self):
        story = {"scenes": [{"duration": 1, "narration": "hello"}]}
        with self.assertRaisesRegex(ValueError, "FPS"):
            build_timing_map(story, [0.5], fps=0)
        with self.assertRaisesRegex(ValueError, "cannot be negative"):
            build_timing_map(story, [0.5], pad=-0.1)

    def test_project_qa_still_detects_missing_scene_assets(self):
        story = {"scenes": [{"duration": 1, "narration": "hello", "environment": "city", "camera": "push_in", "action": "talk"}]}
        result = validate_project(story, {"scene_count": 1}, [])
        self.assertFalse(result["passed"])
        self.assertIn("No rendered frame assets were produced.", result["errors"])

    def test_rejects_invalid_durations_and_empty_narration(self):
        with self.assertRaisesRegex(ValueError, "finite number"):
            build_timing_map(
                {"scenes": [{"duration": 1, "narration": "hello"}]},
                [float("nan")]
            )
        with self.assertRaisesRegex(ValueError, "no narration"):
            build_timing_map(
                {"scenes": [{"duration": 1, "narration": "   "}]},
                [0.5]
            )


if __name__ == "__main__":
    unittest.main()
