import argparse
import json
import math
import shutil
import subprocess
import tempfile
import wave
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

W, H, FPS = 720, 1280, 15
ENVIRONMENTS = {
    "city": ("#111c34", "#344e70"),
    "office": ("#142638", "#46617a"),
    "studio": ("#211a39", "#554675"),
    "home": ("#24313b", "#697b83"),
    "street": ("#1a293b", "#526477"),
    "warehouse": ("#202b34", "#58636a"),
}
ACTIONS = {"talk", "explain", "walk", "think", "point", "celebrate"}
BACKGROUND_CACHE = {}

def font(size, bold=False):
    names = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "C:/Windows/Fonts/arialbd.ttf" if bold else "C:/Windows/Fonts/arial.ttf"
    ]
    for name in names:
        if Path(name).exists():
            return ImageFont.truetype(name, size)
    return ImageFont.load_default()

def wrap(draw, text, face, width):
    lines, line = [], ""
    for word in str(text).split():
        trial = (line + " " + word).strip()
        if draw.textbbox((0, 0), trial, font=face)[2] <= width:
            line = trial
        else:
            if line: lines.append(line)
            line = word
    if line: lines.append(line)
    return lines

def rgb(hex_color):
    return tuple(int(hex_color[i:i+2], 16) for i in (1, 3, 5))

def draw_gradient(draw, top, bottom):
    a, b = rgb(top), rgb(bottom)
    for y in range(H):
        t = y / H
        c = tuple(int(a[i] + (b[i]-a[i])*t) for i in range(3))
        draw.line((0, y, W, y), fill=c)

def draw_procedural_environment(draw, kind, frame, camera):
    top, bottom = ENVIRONMENTS.get(kind, ENVIRONMENTS["city"])
    draw_gradient(draw, top, bottom)
    # Distant atmospheric skyline and layered architecture.
    horizon = 730
    shift = int(12 * math.sin(frame / 55))
    if kind in ("city", "street"):
        for layer, color, step in [(0, "#1b2a42", 112), (1, "#293d56", 154)]:
            offset = (frame // 3 + shift) % step
            for x in range(-step, W+step, step):
                xx = x - offset
                height = 180 + ((x//step * 37 + layer*83) % 260)
                draw.rectangle((xx, horizon-height, xx+step-10, horizon), fill=color)
                for wx in range(xx+14, xx+step-18, 27):
                    for wy in range(horizon-height+25, horizon-18, 38):
                        draw.rectangle((wx, wy, wx+8, wy+13), fill="#d8bd85")
        draw.ellipse((W-150, 90, W-65, 175), fill="#e9c58a")
    elif kind == "office":
        for x in (45, 455):
            draw.rounded_rectangle((x, 170, x+220, 675), radius=12, fill="#1c3043", outline="#8296a6", width=5)
            for yy in range(210, 660, 90):
                draw.line((x+8, yy, x+212, yy), fill="#58738a", width=3)
            for xx in range(x+72, x+220, 72):
                draw.line((xx, 180, xx, 670), fill="#58738a", width=3)
        draw.rectangle((500, 620, 690, 670), fill="#192a39")
        draw.line((500, 620, 690, 620), fill="#a3b3bf", width=5)
    elif kind == "studio":
        draw.ellipse((155, 165, 565, 760), fill="#30264d", outline="#8b78ae", width=8)
        draw.ellipse((220, 230, 500, 690), fill="#3a315c")
        draw.rectangle((0, 700, W, 760), fill="#2a2344")
        draw.ellipse((80, 300, 160, 380), fill="#d6b477")
    elif kind == "home":
        draw.rectangle((65, 220, 280, 680), fill="#344957", outline="#9aa8aa", width=6)
        draw.rectangle((370, 250, 650, 680), fill="#3a4d59", outline="#9aa8aa", width=6)
        draw.rectangle((90, 520, 300, 690), fill="#6e6558")
        draw.rectangle((0, 700, W, 755), fill="#59636a")
    else:
        for x in range(25, W, 180):
            draw.polygon([(x, 260), (x+110, 210), (x+160, 720), (x-10, 720)], fill="#3b4852")
            draw.rectangle((x+22, 300, x+100, 520), fill="#66737a")
        draw.rectangle((0, 690, W, 760), fill="#38454f")
    # Perspective floor.
    draw.polygon([(0, horizon), (W, horizon), (W, H), (0, H)], fill="#202c39")
    for x in range(-W, W*2, 145):
        draw.line((W//2, horizon, x, H), fill="#465564", width=2)
    for j in range(1, 6):
        yy = horizon + int((H-horizon)*(j/6)**2)
        draw.line((0, yy, W, yy), fill="#3b4a58", width=2)
    # foreground props give each scene more depth
    if kind in ("office", "home"):
        draw.ellipse((35, 720, 115, 790), fill="#182b25")
        draw.rectangle((70, 650, 82, 760), fill="#637b55")
        for k in range(4):
            draw.ellipse((42+k*13, 650-k*12, 90+k*9, 705-k*10), fill="#55775b")

def draw_environment(image, kind, frame, camera, background_dir):
    background = Path(background_dir) / f"{kind}.png"
    if background.is_file():
        if str(background) not in BACKGROUND_CACHE:
            BACKGROUND_CACHE[str(background)] = Image.open(background).convert("RGB").resize((W+24, H+24), Image.Resampling.LANCZOS)
        scene = BACKGROUND_CACHE[str(background)]
        drift = int(8 * math.sin(frame / 65))
        left = 12 + (drift if camera == "pan_right" else -drift if camera == "pan_left" else 0)
        image.paste(scene.crop((left, 12, left+W, 12+H)), (0, 0))
        return
    draw_procedural_environment(ImageDraw.Draw(image), kind, frame, camera)

def draw_character(draw, x, ground, phase, action, character, speaking):
    color = "#f4f6fa" if character == "ivy" else "#f4d7a2"
    dark = "#101923"
    swing = math.sin(phase * 2 * math.pi)
    bob = int(5 * math.sin(phase * 4 * math.pi))
    head_y = ground - 210 + bob
    # cast shadow
    draw.ellipse((x-72, ground+2, x+72, ground+25), fill=dark)
    # head, face and mouth (simple narration-driven lip flap)
    draw.ellipse((x-38, head_y-38, x+38, head_y+38), outline=color, width=10)
    draw.ellipse((x-13, head_y-7, x-6, head_y), fill=color)
    draw.ellipse((x+6, head_y-7, x+13, head_y), fill=color)
    mouth_y = head_y + 16
    if speaking and int(phase*18) % 2 == 0:
        draw.ellipse((x-8, mouth_y-2, x+8, mouth_y+9), outline=color, width=3)
    else:
        draw.line((x-8, mouth_y+3, x+8, mouth_y+3), fill=color, width=3)
    # torso and articulated arms
    shoulder_y, hip_y = head_y+43, ground-105+bob
    draw.line((x, shoulder_y, x, hip_y), fill=color, width=12)
    if action == "think":
        draw.line((x, shoulder_y+15, x-48, shoulder_y-5, x-32, head_y-8), fill=color, width=10)
        draw.line((x, shoulder_y+15, x+42, shoulder_y+65, x+72, shoulder_y+60), fill=color, width=10)
    elif action == "point":
        draw.line((x, shoulder_y+12, x-50, shoulder_y+65, x-65, shoulder_y+95), fill=color, width=10)
        draw.line((x, shoulder_y+12, x+55, shoulder_y-20, x+115, shoulder_y-42), fill=color, width=10)
    elif action == "celebrate":
        draw.line((x, shoulder_y+12, x-42, shoulder_y-48, x-65, shoulder_y-90), fill=color, width=10)
        draw.line((x, shoulder_y+12, x+42, shoulder_y-48, x+65, shoulder_y-90), fill=color, width=10)
    elif action == "explain":
        draw.line((x, shoulder_y+12, x-54, shoulder_y+48, x-100, shoulder_y+30), fill=color, width=10)
        draw.line((x, shoulder_y+12, x+52, shoulder_y+35, x+105, shoulder_y+5+int(18*swing)), fill=color, width=10)
    else:
        draw.line((x, shoulder_y+12, x-48, shoulder_y+65, x-82, shoulder_y+45+int(15*swing)), fill=color, width=10)
        draw.line((x, shoulder_y+12, x+48, shoulder_y+65, x+82, shoulder_y+45-int(15*swing)), fill=color, width=10)
    stride = int(43*swing) if action == "walk" else int(7*swing)
    draw.line((x, hip_y, x-34+stride, ground-48, x-38+stride, ground), fill=color, width=12)
    draw.line((x, hip_y, x+34-stride, ground-48, x+38-stride, ground), fill=color, width=12)

def phrase_at(words, elapsed, total):
    if not words: return ""
    chunks = [" ".join(words[i:i+5]) for i in range(0, len(words), 5)]
    index = min(len(chunks)-1, int((elapsed/max(total, 0.1))*len(chunks)))
    return chunks[index]

def make_frame(scene, scene_index, scene_count, frame_no, scene_frames, global_frame, total_frames, elapsed, narration_duration, path, background_dir, next_scene=None):
    image = Image.new("RGB", (W, H))
    draw = ImageDraw.Draw(image)
    camera = scene.get("camera", "static")
    draw_environment(image, scene.get("environment", "city"), global_frame, camera, background_dir)
    p = frame_no / max(1, scene_frames-1)
    camera_shift = {"pan_left": -int(24*p), "pan_right": int(24*p), "push_in": int(16*p), "pull_out": -int(12*p)}.get(camera, 0)
    x = int(W*(0.5 + 0.035*math.sin(p*2*math.pi))) + camera_shift
    words = str(scene.get("narration", "")).split()
    speaking = elapsed < narration_duration and bool(words)
    draw_character(draw, x, 930, p, scene.get("action", "talk"), scene.get("character", "ivy"), speaking)
    # Top title panel
    draw.rounded_rectangle((24, 22, W-24, 142), radius=18, fill="#08111ee8")
    draw.text((48, 48), "IVY CLIPS", font=font(24, True), fill="#c9def4")
    draw.text((W-48, 48), f"{scene_index+1:02d}/{scene_count:02d}", font=font(22, True), fill="#c9def4", anchor="ra")
    y = 170
    for line in wrap(draw, scene.get("heading", f"Scene {scene_index+1}"), font(38, True), W-90)[:2]:
        draw.text((44, y), line, font=font(38, True), fill="white", stroke_width=1, stroke_fill="#111c2b")
        y += 48
    # Phrase-level timed subtitles; scene narration is divided into short readable chunks.
    phrase = phrase_at(words, elapsed, narration_duration)
    draw.rounded_rectangle((30, 1010, W-30, 1195), radius=22, fill="#07111ef0", outline="#9bb2c9", width=2)
    lines = wrap(draw, phrase, font(27, True), W-76)[:3]
    yy = 1050
    for line in lines:
        draw.text((52, yy), line, font=font(27, True), fill="#ffffff")
        yy += 38
    draw.rounded_rectangle((45, 1230, W-45, 1238), radius=4, fill="#53647a")
    draw.rounded_rectangle((45, 1230, 45+int((W-90)*(global_frame+1)/total_frames), 1238), radius=4, fill="#9ed2ff")
    # Blend into the next scene during the final 0.35 seconds.
    if next_scene is not None and frame_no >= scene_frames - max(1, int(FPS*0.35)):
        blend_start = scene_frames - max(1, int(FPS*0.35))
        alpha = (frame_no-blend_start+1) / max(1, scene_frames-blend_start)
        nxt = Image.new("RGB", (W, H))
        nd = ImageDraw.Draw(nxt)
        draw_environment(nxt, next_scene.get("environment", "city"), global_frame+1, next_scene.get("camera", "static"), background_dir)
        draw_character(nd, W//2, 930, 0.0, next_scene.get("action", "talk"), next_scene.get("character", "ivy"), False)
        image = Image.blend(image, nxt, min(0.8, alpha*0.8))
    image.save(path, optimize=True)

def speak(text, output, voice, speed, provider="offline", piper_voice="en_GB-alan-medium"):
    if provider == "piper":
        engine = shutil.which("piper")
        if not engine:
            raise RuntimeError("Piper TTS is missing. Install the piper-tts package before rendering.")
        subprocess.run([engine, "--model", piper_voice, "--output_file", str(output)],
                       input=text, text=True, check=True)
        return
    if provider == "elevenlabs":
        import os
        import urllib.error
        api_key = os.environ.get("ELEVENLABS_API_KEY")
        voice_id = os.environ.get("ELEVENLABS_VOICE_ID")
        if not api_key or not voice_id:
            raise RuntimeError("Premium voice requires ELEVENLABS_API_KEY and ELEVENLABS_VOICE_ID secrets.")
        model = os.environ.get("ELEVENLABS_MODEL_ID", "eleven_multilingual_v2")
        url = f"https://api.elevenlabs.io/v1/text-to-speech/{voice_id}?output_format=mp3_44100_128"
        payload = json.dumps({
            "text": text,
            "model_id": model,
            "voice_settings": {"stability": 0.48, "similarity_boost": 0.78, "style": 0.2, "use_speaker_boost": True}
        }).encode("utf-8")
        request = urllib.request.Request(url, data=payload, headers={
            "xi-api-key": api_key, "Content-Type": "application/json", "Accept": "audio/mpeg"
        }, method="POST")
        try:
            with urllib.request.urlopen(request, timeout=120) as response:
                mp3_data = response.read()
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")[:500]
            raise RuntimeError(f"ElevenLabs request failed ({exc.code}): {detail}") from exc
        mp3_path = Path(str(output) + ".mp3")
        mp3_path.write_bytes(mp3_data)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(mp3_path), str(output)], check=True)
        mp3_path.unlink(missing_ok=True)
        return
    engine = shutil.which("espeak-ng") or shutil.which("espeak")
    if not engine:
        raise RuntimeError("eSpeak NG is missing. Install it before rendering.")
    subprocess.run([engine, "-v", voice, "-s", str(speed), "-w", str(output), text], check=True)

def duration_wav(path):
    with wave.open(str(path), "rb") as audio:
        return audio.getnframes()/audio.getframerate()

def main():
    parser = argparse.ArgumentParser(description="Ivy Clips 3.0 hybrid 2D/3D-style Shorts renderer")
    parser.add_argument("--storyboard", required=True)
    parser.add_argument("--output", default="dist/ivy-clips.mp4")
    parser.add_argument("--voice", default="en-gb")
    parser.add_argument("--speed", type=int, default=155)
    parser.add_argument("--tts-provider", choices=["piper", "offline", "elevenlabs"], default="piper", help="Piper is the free local neural voice; offline uses eSpeak NG.")
    parser.add_argument("--piper-voice", default="en_GB-alan-medium", help="Piper voice model name.")
    parser.add_argument("--target-duration", type=int, choices=[60, 75, 90], default=60)
    parser.add_argument("--background-dir", default="dist/backgrounds")
    args = parser.parse_args()
    for binary in ("ffmpeg", "ffprobe"):
        if not shutil.which(binary):
            raise SystemExit(f"{binary} is required but was not found.")
    data = json.loads(Path(args.storyboard).read_text(encoding="utf-8"))
    scenes = data.get("scenes", [])
    if not scenes: raise SystemExit("Storyboard contains no scenes.")
    if len(scenes) < 6: raise SystemExit("Ivy Clips 3.0 requires at least 6 scenes for a 60-90 second video.")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp_name:
        tmp = Path(tmp_name)
        audio_files, scene_durations, speech_durations = [], [], []
        requested = args.target_duration / len(scenes)
        for i, scene in enumerate(scenes):
            wav = tmp / f"speech_{i:03d}.wav"
            text = str(scene.get("narration") or scene.get("caption") or "")
            speak(text, wav, args.voice, args.speed, args.tts_provider, args.piper_voice)
            speech = duration_wav(wav)
            duration = max(float(scene.get("duration", requested)), speech + 0.35)
            audio_files.append(wav)
            speech_durations.append(speech)
            scene_durations.append(duration)
        total_seconds = sum(scene_durations)
        if total_seconds > 95:
            raise SystemExit(f"Generated narration is too long ({total_seconds:.1f}s). Shorten the storyboard or increase TTS speed.")
        padded_audio = []
        for i, (wav, duration) in enumerate(zip(audio_files, scene_durations)):
            padded = tmp / f"padded_{i:03d}.wav"
            subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(wav), "-af", f"apad=pad_dur={duration}", "-t", f"{duration:.3f}", str(padded)], check=True)
            padded_audio.append(padded)
        audio_list = tmp / "audio.txt"
        with audio_list.open("w", encoding="utf-8") as stream:
            for wav in padded_audio: stream.write(f"file '{wav.as_posix()}'\n")
        narration = tmp / "narration.wav"
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i", str(audio_list), "-c", "copy", str(narration)], check=True)
        frame_counts = [max(1, math.ceil(d*FPS)) for d in scene_durations]
        total_frames = sum(frame_counts)
        frames = tmp / "frames"
        frames.mkdir()
        global_no = 0
        for i, (scene, count, speech) in enumerate(zip(scenes, frame_counts, speech_durations)):
            next_scene = scenes[i+1] if i+1 < len(scenes) else None
            for j in range(count):
                path = frames / f"frame_{global_no:06d}.jpg"
                make_frame(scene, i, len(scenes), j, count, global_no, total_frames,
                           j/FPS, speech, path, args.background_dir, next_scene)
                global_no += 1
        silent = tmp / "silent.mp4"
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-framerate", str(FPS),
                        "-i", str(frames / "frame_%06d.jpg"), "-vf", "scale=1080:1920:flags=lanczos,format=yuv420p",
                        "-c:v", "libx264", "-preset", "veryfast", "-crf", "21", str(silent)], check=True)
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(silent), "-i", str(narration),
                        "-map", "0:v:0", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac",
                        "-b:a", "160k", "-shortest", "-movflags", "+faststart", str(output)], check=True)
    print(f"Rendered Ivy Clips 3.0: {output} ({total_seconds:.1f}s, {len(scenes)} scenes)")

if __name__ == "__main__":
    main()
