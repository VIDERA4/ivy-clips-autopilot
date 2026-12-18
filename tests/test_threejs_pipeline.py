import unittest
from engine.threejs.timing import build_timing_map
from engine.threejs.qa import validate_project

class ThreeJsPipelineTests(unittest.TestCase):
    def test_audio_timing_expands_scene_to_fit_narration(self):
        story={"scenes":[{"id":"a","duration":1,"narration":"Hello there."},{"id":"b","duration":2,"narration":"Second scene."}]}
        result=build_timing_map(story,[1.5,1.0],fps=10,pad=.2)
        self.assertAlmostEqual(result["scenes"][0]["duration_seconds"],1.7)
        self.assertAlmostEqual(result["scenes"][1]["start_seconds"],1.7)
        self.assertEqual(result["total_frames"],37)

    def test_timing_rejects_mismatched_voice_tracks(self):
        with self.assertRaises(ValueError):
            build_timing_map({"scenes":[{"narration":"hello"}]},[],fps=15)

    def test_project_qa_detects_missing_scene_assets(self):
        story={"scenes":[{"duration":1,"narration":"hello","environment":"city","camera":"push_in","action":"talk"}]}
        timing={"scene_count":1}
        result=validate_project(story,timing,[])
        self.assertFalse(result["passed"])
        self.assertIn("No rendered frame assets were produced.",result["errors"])

if __name__=="__main__": unittest.main()
