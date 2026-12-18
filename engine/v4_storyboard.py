"""Deterministic V4 storyboard builder. Preserves the user's supplied narration exactly."""
import argparse, json
from pathlib import Path

COUNT={60:8,75:10,90:12}
TEMPLATES=["cinematic_establishing","character_dialogue","action_walk","discovery_reveal","reaction_closeup","object_insert"]
ACTIONS=["talk","walk","think","point","explain","react","celebrate","talk","explain","react","think","celebrate"]
EXPRESSIONS=["curious","neutral","determined","surprised","worried","happy","determined","happy","curious","surprised","neutral","happy"]

def build(topic,script,seconds,style_profile="ivy_reference",lead_character="ivy",camera_preset="cinematic"):
 words=script.strip().split()
 if not words: raise ValueError("A complete narration script is required.")
 n=COUNT[seconds]; scenes=[]
 for i in range(n):
  a=round(i*len(words)/n); b=round((i+1)*len(words)/n)
  narration=" ".join(words[a:b])
  camera_sets={
   "cinematic":["push_in","slow_dolly","tracking_right","orbit_left","push_in","pan_right"],
   "action":["tracking_right","tracking_left","push_in","orbit_right","pan_left","pull_out"],
   "dramatic":["push_in","orbit_left","tilt_up","slow_dolly","push_in","pull_out"],
   "steady":["static","pan_left","static","pan_right","static","slow_dolly"]
  }
  camera=camera_sets.get(camera_preset,camera_sets["cinematic"])[i%6]
  template_id=TEMPLATES[i%len(TEMPLATES)]
  cast=[] if template_id=="object_insert" else ([lead_character] if i%4 in (0,1,3) else [lead_character,"aloysius" if lead_character!="aloysius" else "companion"])
  positions=[] if not cast else ([.32,.69] if len(cast)>1 else [.5])
  scenes.append({
   "id":f"scene_{i+1:02d}","duration":seconds/n,
   "heading":["THE HOOK","THE SETUP","THE FIRST TURN","THE DISCOVERY","THE REVEAL","THE CONSEQUENCE","THE LESSON","THE PAYOFF","THE DETAIL","WHY IT MATTERS","THE FINAL TURN","THE LAST WORD"][i],
   "narration":narration,"caption":narration[:110],"show_caption":False,
   "template_id":template_id,
   "environment":["railway","city","studio","warehouse","street","mountains","laboratory","castle"][i%8],
   "character_ids":cast,
   "character_positions":[.5] if i%4 in (0,1,3) else [.32,.69],
   "character_scale":1.0,"action":ACTIONS[i%len(ACTIONS)],
   "expression":EXPRESSIONS[i%len(EXPRESSIONS)],
   "camera":camera,
   "camera_easing":"smoother" if i%2==0 else "ease_in_out",
   "lighting":["golden_hour","soft_key","daylight","dramatic_rim"][i%4],
   "transition":"cut" if i in (0,n-1) else "crossfade"
  })
 return {"version":4,"title":topic.strip()[:100],"duration_target":seconds,"style_profile":style_profile,
         "generation_mode":"v4-deterministic-script","script_source":"user-provided","source_script":script,"lead_character":lead_character,"camera_preset":camera_preset,"scenes":scenes}

def main():
 p=argparse.ArgumentParser(); p.add_argument("--topic",required=True); p.add_argument("--script-file",required=True)
 p.add_argument("--duration",type=int,choices=COUNT,default=60); p.add_argument("--style-profile",default="ivy_reference"); p.add_argument("--lead-character",default="ivy",help="Character ID or named lead (e.g. CHAR_001 through CHAR_100, ivy, aloysius)"); p.add_argument("--camera-preset",choices=["cinematic","action","dramatic","steady"],default="cinematic")
 p.add_argument("--output",default="dist/storyboard-v4.json"); a=p.parse_args()
 data=build(a.topic,Path(a.script_file).read_text(encoding="utf-8"),a.duration,a.style_profile,a.lead_character,a.camera_preset)
 Path(a.output).parent.mkdir(parents=True,exist_ok=True); Path(a.output).write_text(json.dumps(data,indent=2),encoding="utf-8")
 print(f"Created V4 storyboard: {a.output} ({len(data['scenes'])} scenes, {a.duration}s target)")
if __name__=="__main__": main()
