import argparse
import json
import math
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

WIDTH, HEIGHT, FPS = 1080, 1920, 15
PALETTES = {
    "office": ("#101c2d", "#263e58", "#6b8499"),
    "city": ("#101b35", "#273d63", "#7389a7"),
    "studio": ("#17152c", "#332b52", "#8c78ad"),
    "home": ("#192331", "#405365", "#9c8e79"),
}

def load_font(size, bold=False):
    paths = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "C:/Windows/Fonts/arialbd.ttf" if bold else "C:/Windows/Fonts/arial.ttf",
    ]
    for path in paths:
        if Path(path).exists():
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()

def wrap_text(draw, text, face, max_width):
    lines, current = [], ""
    for word in str(text).split():
        trial = (current + " " + word).strip()
        if draw.textbbox((0, 0), trial, font=face)[2] <= max_width:
            current = trial
        else:
            if current:
                lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines

def lerp(a, b, t):
    return int(a + (b-a)*t)

def draw_environment(draw, scene, frame_no):
    kind = scene.get("environment", "office").lower()
    top, bottom, accent = PALETTES.get(kind, PALETTES["office"])
    c1 = tuple(int(top[i:i+2], 16) for i in (1, 3, 5))
    c2 = tuple(int(bottom[i:i+2], 16) for i in (1, 3, 5))
    for y in range(HEIGHT):
        t = y / HEIGHT
        color = tuple(lerp(c1[i], c2[i], t) for i in range(3))
        draw.line((0, y, WIDTH, y), fill=color)
    # Perspective floor and architectural depth.
    horizon = 1120
    draw.polygon([(0, horizon), (WIDTH, horizon), (WIDTH, HEIGHT), (0, HEIGHT)], fill="#202d3c")
    for x in range(-500, WIDTH+600, 220):
        draw.line((WIDTH//2, horizon, x, HEIGHT), fill="#405064", width=3)
    for j in range(1, 6):
        y = horizon + int((HEIGHT-horizon) * (j/6)**2)
        draw.line((0, y, WIDTH, y), fill="#35485b", width=2)
    if kind == "city":
        # Layered skyline silhouettes with lit windows.
        for layer, color in [(0, "#1b2a43"), (1, "#263b58")]:
            step = 150 if layer == 0 else 190
            offset = (frame_no // 5) % step
            for x in range(-step, WIDTH+step, step):
                xx = x - offset
                height = 260 + ((x//step * 71 + layer*113) % 420)
                draw.rectangle((xx, horizon-height, xx+step-18, horizon), fill=color)
                for wx in range(xx+22, xx+step-28, 42):
                    for wy in range(horizon-height+35, horizon-25, 58):
                        draw.rectangle((wx, wy, wx+12, wy+20), fill="#d9b979")
    elif kind == "office":
        for x in (85, 690):
            draw.rounded_rectangle((x, 280, x+300, 1000), radius=18, fill="#18283b", outline="#718aa3", width=8)
            for wy in range(330, 970, 150):
                draw.line((x+12, wy, x+288, wy), fill="#526b83", width=5)
            for wx in range(x+95, x+300, 110):
                draw.line((wx, 292, wx, 990), fill="#526b83", width=5)
        draw.polygon([(0, 1050), (1080, 1050), (920, 1135), (160, 1135)], fill="#34495c")
        draw.rectangle((760, 950, 1030, 990), fill="#172334")
    elif kind == "studio":
        draw.ellipse((240, 300, 840, 1050), fill="#282344", outline="#6c5d91", width=10)
        draw.ellipse((330, 390, 750, 960), fill="#302b50")
        draw.rectangle((0, 1060, WIDTH, 1120), fill="#25203e")
    else:
        draw.rectangle((100, 360, 430, 940), fill="#293c4e", outline="#8b9aa5", width=8)
        draw.rectangle((650, 320, 980, 940), fill="#293c4e", outline="#8b9aa5", width=8)
        draw.rectangle((0, 1050, WIDTH, 1100), fill="#536070")
    # Warm cinematic practical light.
    draw.ellipse((WIDTH-240, 180, WIDTH-80, 340), fill="#d6b477")
    draw.ellipse((WIDTH-310, 110, WIDTH-10, 410), outline="#9b835e", width=5)

def draw_stickman(draw, x, y, phase, action="talk"):
    white = "#f5f7fb"
    shadow = "#07111f"
    swing = math.sin(phase * 2 * math.pi)
    bob = int(12 * math.sin(phase * 4 * math.pi))
    # Soft ground shadow.
    draw.ellipse((x-105, y+320, x+105, y+365), fill=shadow)
    head_y = y - 220 + bob
    draw.ellipse((x-58, head_y-58, x+58, head_y+58), outline=white, width=17)
    draw.line((x, head_y+58, x, y+95+bob), fill=white, width=19)
    # Arms: conversational gestures with gentle alternating movement.
    left_hand = (x-155, y-20-int(55*swing))
    right_hand = (x+155, y-10+int(55*swing))
    if action == "explain":
        left_hand = (x-170, y-120)
        right_hand = (x+175, y-140-int(30*swing))
    draw.line((x, y-95+bob, x-90, y-20+bob, left_hand[0], left_hand[1]), fill=white, width=16, joint="curve")
    draw.line((x, y-95+bob, x+90, y-20+bob, right_hand[0], right_hand[1]), fill=white, width=16, joint="curve")
    # Walking cycle.
    stride = int(95*swing)
    draw.line((x, y+90+bob, x-65+stride, y+220, x-80+stride, y+325), fill=white, width=18, joint="curve")
    draw.line((x, y+90+bob, x+65-stride, y+220, x+80-stride, y+325), fill=white, width=18, joint="curve")
    draw.ellipse((x-12, head_y-10, x-2, head_y), fill=white)
    draw.ellipse((x+12, head_y-10, x+22, head_y), fill=white)

def make_frame(scene, scene_index, scene_count, local_frame, scene_frames, global_frame, total_frames, path):
    image = Image.new("RGB", (WIDTH, HEIGHT))
    draw = ImageDraw.Draw(image)
    draw_environment(draw, scene, global_frame)
    progress = local_frame / max(1, scene_frames)
    x = int(WIDTH * (0.5 + 0.045*math.sin(progress*2*math.pi)))
    draw_stickman(draw, x, 1160, progress, scene.get("action", "talk"))
    # Cinematic dark gradients behind readable typography.
    draw.rectangle((0, 0, WIDTH, 250), fill="#08111dcc")
    draw.text((70, 75), "IVY CLIPS", font=load_font(34, True), fill="#c4d9f2")
    draw.text((WIDTH-70, 75), f"{scene_index+1:02d}/{scene_count:02d}", font=load_font(30, True), fill="#c4d9f2", anchor="ra")
    heading_font = load_font(62, True)
    y = 300
    for line in wrap_text(draw, scene.get("heading", f"Scene {scene_index+1}"), heading_font, WIDTH-140):
        draw.text((70, y), line, font=heading_font, fill="white", stroke_width=2, stroke_fill="#101827")
        y += 82
    draw.rounded_rectangle((55, 1510, WIDTH-55, 1810), radius=30, fill="#07111fee", outline="#7389a7", width=3)
    caption_font = load_font(39)
    y = 1570
    caption = scene.get("caption", "")
    for line in wrap_text(draw, caption, caption_font, WIDTH-150)[:3]:
        draw.text((90, y), line, font=caption_font, fill="#f2f5fa")
        y += 54
    draw.rounded_rectangle((70, 1860, WIDTH-70, 1872), radius=6, fill="#53647a")
    draw.rounded_rectangle((70, 1860, 70+int((WIDTH-140)*(global_frame+1)/total_frames), 1872), radius=6, fill="#9ed2ff")
    image.save(path, optimize=True)

def speak(text, wav_path, voice, speed):
    if not text.strip():
        # A short silent audio segment preserves audio/video timing.
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "anullsrc=r=22050:cl=mono", "-t", "1", str(wav_path)], check=True)
        return
    engine = shutil.which("espeak-ng") or shutil.which("espeak")
    if not engine:
        raise SystemExit("Install espeak-ng to generate free offline narration.")
    subprocess.run([engine, "-v", voice, "-s", str(speed), "-w", str(wav_path), text], check=True)

def wav_duration(path):
    with wave.open(str(path), "rb") as audio:
        return audio.getnframes() / float(audio.getframerate())

def main():
    parser = argparse.ArgumentParser(description="Create hybrid stickman + cinematic environment Shorts with free offline TTS.")
    parser.add_argument("--storyboard", required=True)
    parser.add_argument("--output", default="dist/ivy-clips.mp4")
    parser.add_argument("--voice", default="en-gb", help="eSpeak voice, e.g. en-gb or en-us")
    parser.add_argument("--speed", type=int, default=155)
    args = parser.parse_args()
    for binary in ("ffmpeg", "ffprobe"):
        if not shutil.which(binary):
            raise SystemExit(f"{binary} is required but was not found.")
    data = json.loads(Path(args.storyboard).read_text(encoding="utf-8"))
    scenes = data.get("scenes", [])
    if not scenes:
        raise SystemExit("Storyboard must contain at least one scene.")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as folder_name:
        folder = Path(folder_name)
        audio_parts, durations = [], []
        for i, scene in enumerate(scenes):
            audio_path = folder / f"voice_{i:03d}.wav"
            narration = scene.get("narration") or scene.get("caption", "")
            speak(narration, audio_path, args.voice, args.speed)
            duration = max(float(scene.get("duration", 4)), wav_duration(audio_path) + 0.45)
            durations.append(duration)
            audio_parts.append(audio_path)
        audio_list = folder / "audio.txt"
        with audio_list.open("w", encoding="utf-8") as stream:
            for audio_path in audio_parts:
                stream.write(f"file '{audio_path.as_posix()}'\n")
        narration_mix = folder / "narration.wav"
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i", str(audio_list), "-c", "copy", str(narration_mix)], check=True)
        total_frames = sum(max(1, math.ceil(duration*FPS)) for duration in durations)
        frame_dir = folder / "frames"
        frame_dir.mkdir()
        global_frame = 0
        for i, (scene, duration) in enumerate(zip(scenes, durations)):
            count = max(1, math.ceil(duration*FPS))
            for local_frame in range(count):
                frame_path = frame_dir / f"frame_{global_frame:06d}.png"
                make_frame(scene, i, len(scenes), local_frame, count, global_frame, total_frames, frame_path)
                global_frame += 1
        silent_video = folder / "silent.mp4"
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS), "-i", str(frame_dir / "frame_%06d.png"), "-c:v", "libx264", "-preset", "veryfast", "-crf", "22", "-pix_fmt", "yuv420p", str(silent_video)], check=True)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(silent_video), "-i", str(narration_mix), "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-shortest", "-movflags", "+faststart", str(output)], check=True)
    print(f"Rendered hybrid video with offline TTS: {output}")

if __name__ == "__main__":
    main()
