"""Technical QA gates for Ivy Clips 3D renders."""
import argparse, json, shutil, subprocess
from pathlib import Path

def probe(path):
    if not shutil.which("ffprobe"):
        raise RuntimeError("ffprobe is required for video QA.")
    raw=subprocess.check_output(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(path)],text=True)
    return json.loads(raw)

def validate_video(path, expected_width=1080, expected_height=1920, min_duration=0.5):
    p=Path(path); errors=[]; warnings=[]
    if not p.is_file() or p.stat().st_size == 0:
        return {"passed":False,"errors":["MP4 is missing or empty."],"warnings":[]}
    data=probe(p); streams=data.get("streams",[])
    video=next((s for s in streams if s.get("codec_type")=="video"),None)
    audio=next((s for s in streams if s.get("codec_type")=="audio"),None)
    if video is None: errors.append("No video stream.")
    else:
        if int(video.get("width",0)) != expected_width or int(video.get("height",0)) != expected_height:
            errors.append(f"Expected {expected_width}x{expected_height}; got {video.get('width')}x{video.get('height')}.")
        if video.get("codec_name") != "h264": warnings.append(f"Video codec is {video.get('codec_name')}, expected h264.")
    if audio is None: errors.append("No narration audio stream.")
    elif audio.get("codec_name") not in ("aac","mp3","opus"): warnings.append(f"Unexpected audio codec: {audio.get('codec_name')}.")
    duration=float(data.get("format",{}).get("duration",0))
    if duration < min_duration: errors.append(f"Video duration {duration:.3f}s is below {min_duration}s.")
    if p.stat().st_size < 4096: errors.append("MP4 is suspiciously small.")
    return {"passed":not errors,"errors":errors,"warnings":warnings,"duration_seconds":round(duration,3),
            "file_bytes":p.stat().st_size,"width":int(video.get("width",0)) if video else 0,
            "height":int(video.get("height",0)) if video else 0,"video_codec":video.get("codec_name") if video else None,
            "audio_codec":audio.get("codec_name") if audio else None}

def validate_project(storyboard, timing, frame_paths):
    errors=[]
    scenes=storyboard.get("scenes",[])
    if not scenes: errors.append("Storyboard has no scenes.")
    if len(scenes) != timing.get("scene_count"): errors.append("Timing map scene count does not match storyboard.")
    for i,s in enumerate(scenes):
        if not str(s.get("narration","")).strip(): errors.append(f"Scene {i+1} has no narration.")
        if float(s.get("duration",0)) <= 0: errors.append(f"Scene {i+1} has non-positive duration.")
        for key in ("environment","camera","action"):
            if not s.get(key): errors.append(f"Scene {i+1} is missing {key}.")
    if not frame_paths: errors.append("No rendered frame assets were produced.")
    missing=[str(p) for p in frame_paths if not Path(p).is_file() or Path(p).stat().st_size==0]
    if missing: errors.append(f"{len(missing)} frame assets are missing or empty.")
    return {"passed":not errors,"errors":errors,"scene_count":len(scenes),"frame_count":len(frame_paths)}

def main():
    p=argparse.ArgumentParser();p.add_argument("--video",required=True);p.add_argument("--storyboard",required=True);p.add_argument("--timing",required=True);p.add_argument("--frames-json",required=True);p.add_argument("--output",default="dist/qa-report.json");a=p.parse_args()
    storyboard=json.loads(Path(a.storyboard).read_text());timing=json.loads(Path(a.timing).read_text());frames=json.loads(Path(a.frames_json).read_text())
    result={"video":validate_video(a.video),"project":validate_project(storyboard,timing,frames)}
    result["passed"]=result["video"]["passed"] and result["project"]["passed"]
    Path(a.output).parent.mkdir(parents=True,exist_ok=True);Path(a.output).write_text(json.dumps(result,indent=2)+"\n")
    print(json.dumps(result,indent=2))
    if not result["passed"]: raise SystemExit(1)
if __name__=="__main__":main()
