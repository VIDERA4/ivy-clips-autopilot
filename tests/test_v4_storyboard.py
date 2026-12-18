import unittest
from engine.v4_storyboard import build

class V4StoryboardTests(unittest.TestCase):
 def test_script_is_preserved_without_duplication(self):
  script="one two three four five six seven eight nine ten"
  data=build("test",script,60)
  joined=" ".join(s["narration"] for s in data["scenes"])
  self.assertEqual(joined,script)
  self.assertEqual(len(data["scenes"]),8)
 def test_scene_contract_has_camera_and_character_fields(self):
  data=build("test"," ".join(["word"]*220),90)
  self.assertEqual(len(data["scenes"]),12)
  for s in data["scenes"]:
   self.assertIn("camera",s); self.assertIn("template_id",s); self.assertIn("character_ids",s)
if __name__=="__main__": unittest.main()
