"""Audio-first, frame-accurate scene timing for Ivy Clips."""
import argparse
import json
import math
from pathlib import Path


def _finite_number(value, label):
    try:
        number = float(value)
    except (TypeError, ValueError):
        raise ValueError(f"{label} must be a finite number.") from None
    if not math.isfinite(number):
        raise ValueError(f"{label} must be a finite number.")
    return number


def build_timing_map(storyboard, voice_durations, fps=15, pad=0.18, sample_rate=48000):
    """Build contiguous scene boundaries from measured narration and whole video frames.

    Scene durations are rounded up to whole frames, never down. Audio sample
    boundaries are derived from the same frame clock so the audio and picture
    timelines share one exact total duration.
    """
    if isinstance(fps, bool) or int(fps) != fps or int(fps) <= 0:
        raise ValueError("FPS must be a positive integer.")
    fps = int(fps)
    pad = _finite_number(pad, "Narration padding")
    if pad < 0:
        raise ValueError("Narration padding cannot be negative.")
    if isinstance(sample_rate, bool) or int(sample_rate) != sample_rate or int(sample_rate) <= 0:
        raise ValueError("Audio sample rate must be a positive integer.")
    sample_rate = int(sample_rate)

    scenes = storyboard.get("scenes") or []
    if not scenes:
        raise ValueError("Storyboard has no scenes.")
    if len(scenes) != len(voice_durations):
        raise ValueError("One measured narration duration is required per scene.")

    cursor_frames = 0
    rows = []
    for index, (scene, voice_seconds) in enumerate(zip(scenes, voice_durations)):
        narration = scene.get("narration", "")
        if not isinstance(narration, str) or not narration.strip():
            raise ValueError(f"Scene {index + 1} has no narration.")

        speech = _finite_number(voice_seconds, f"Scene {index + 1} narration duration")
        if speech <= 0:
            raise ValueError(f"Scene {index + 1} has an invalid narration duration.")

        requested = _finite_number(scene.get("duration", 0), f"Scene {index + 1} duration")
        if requested < 0:
            raise ValueError(f"Scene {index + 1} duration cannot be negative.")

        target_seconds = max(requested, speech + pad)
        frame_count = max(1, math.ceil(target_seconds * fps - 1e-9))
        start_frame = cursor_frames
        end_frame = start_frame + frame_count
        start_sample = round(start_frame * sample_rate / fps)
        end_sample = round(end_frame * sample_rate / fps)
        start_seconds = start_frame / fps
        end_seconds = end_frame / fps
        duration_seconds = frame_count / fps

        rows.append({
            "scene_index": index,
            "scene_id": scene.get("id", f"scene_{index + 1:02d}"),
            "start_seconds": round(start_seconds, 6),
            "end_seconds": round(end_seconds, 6),
            "duration_seconds": round(duration_seconds, 6),
            "voice_seconds": round(speech, 6),
            "tail_padding_seconds": round(duration_seconds - speech, 6),
            "start_frame": start_frame,
            "end_frame": end_frame,
            "frame_count": frame_count,
            "start_sample": start_sample,
            "end_sample": end_sample,
            "audio_samples": end_sample - start_sample,
            "sample_rate": sample_rate,
        })
        cursor_frames = end_frame

    total_samples = round(cursor_frames * sample_rate / fps)
    total_seconds = cursor_frames / fps
    return {
        "fps": fps,
        "sample_rate": sample_rate,
        "total_seconds": round(total_seconds, 6),
        "total_frames": cursor_frames,
        "total_audio_samples": total_samples,
        "scene_count": len(rows),
        "scenes": rows,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--storyboard", required=True)
    parser.add_argument("--voice-durations-json", required=True)
    parser.add_argument("--output", required=True)
    parser.add_argument("--fps", type=int, default=15)
    parser.add_argument("--pad", type=float, default=0.18)
    parser.add_argument("--sample-rate", type=int, default=48000)
    args = parser.parse_args()

    data = json.loads(Path(args.storyboard).read_text(encoding="utf-8"))
    durations = json.loads(Path(args.voice_durations_json).read_text(encoding="utf-8"))
    result = build_timing_map(data, durations, args.fps, args.pad, args.sample_rate)
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(
        f"Audio timing: {result['scene_count']} scenes, "
        f"{result['total_seconds']:.2f}s, {result['total_frames']} frames, "
        f"{result['total_audio_samples']} audio samples"
    )


if __name__ == "__main__":
    main()
