"""Audio-first scene timing. Keeps every scene's narration intact and records measured WAV durations."""
import argparse, json, wave
from pathlib import Path

def wav_seconds(path):
    with wave.open(str(path), "rb") as f:
        return f.getnframes() / f.getframerate()

def build_timing_map(storyboard, voice_durations, fps=15, pad=0.18):
    scenes = storyboard.get("scenes") or []
    if not scenes:
        raise ValueError("Storyboard has no scenes.")
    if len(scenes) != len(voice_durations):
        raise ValueError("One measured narration duration is required per scene.")
    cursor = 0.0
    rows = []
    for index, (scene, voice_seconds) in enumerate(zip(scenes, voice_durations)):
        if not scene.get("narration", "").strip():
            raise ValueError(f"Scene {index + 1} has no narration.")
        speech = float(voice_seconds)
        if speech <= 0:
            raise ValueError(f"Scene {index + 1} has an invalid narration duration.")
        allocated = max(float(scene.get("duration", 0)), speech + pad)
        start = cursor
        end = start + allocated
        rows.append({"scene_index": index, "scene_id": scene.get("id", f"scene_{index+1:02d}"),
                     "start_seconds": round(start, 4), "end_seconds": round(end, 4),
                     "duration_seconds": round(allocated, 4), "voice_seconds": round(speech, 4),
                     "tail_padding_seconds": round(allocated - speech, 4),
                     "start_frame": round(start * fps), "end_frame": round(end * fps)})
        cursor = end
    return {"fps": fps, "total_seconds": round(cursor, 4), "total_frames": round(cursor * fps),
            "scene_count": len(rows), "scenes": rows}

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--storyboard", required=True)
    p.add_argument("--voice-durations-json", required=True)
    p.add_argument("--output", required=True)
    p.add_argument("--fps", type=int, default=15)
    a = p.parse_args()
    data = json.loads(Path(a.storyboard).read_text(encoding="utf-8"))
    durations = json.loads(Path(a.voice_durations_json).read_text(encoding="utf-8"))
    result = build_timing_map(data, durations, a.fps)
    Path(a.output).parent.mkdir(parents=True, exist_ok=True)
    Path(a.output).write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(f"Audio timing: {result['scene_count']} scenes, {result['total_seconds']:.2f}s, {result['total_frames']} frames")
if __name__ == "__main__":
    main()
