import argparse
import json
import shutil
import subprocess
import tempfile
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

WIDTH, HEIGHT = 1080, 1920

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

def make_frame(scene, index, total, path):
    image = Image.new("RGB", (WIDTH, HEIGHT), scene.get("background", "#101827"))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((54, 70, WIDTH-54, HEIGHT-70), radius=42, outline="#52647c", width=4)
    draw.text((92, 112), "IVY CLIPS", font=load_font(34, True), fill="#9fb6d4")
    draw.text((WIDTH-92, 112), f"{index+1:02d}/{total:02d}", font=load_font(30, True), fill="#9fb6d4", anchor="ra")
    heading_font = load_font(76, True)
    y = 520
    for line in wrap_text(draw, scene.get("heading", f"Scene {index+1}"), heading_font, WIDTH-190):
        draw.text((94, y), line, font=heading_font, fill="white")
        y += 100
    draw.rounded_rectangle((82, 1190, WIDTH-82, 1640), radius=34, fill="#07111f", outline="#34465d", width=3)
    caption_font = load_font(46)
    y = 1250
    for line in wrap_text(draw, scene.get("caption", ""), caption_font, WIDTH-220):
        draw.text((124, y), line, font=caption_font, fill="#e8eef7")
        y += 66
    x, y, bar_width = 92, 1760, WIDTH-184
    draw.rounded_rectangle((x, y, x+bar_width, y+12), radius=6, fill="#34465d")
    draw.rounded_rectangle((x, y, x+int(bar_width*(index+1)/total), y+12), radius=6, fill="#8cc8ff")
    image.save(path, quality=94)

def main():
    parser = argparse.ArgumentParser(description="Render an Ivy Clips vertical storyboard.")
    parser.add_argument("--storyboard", required=True)
    parser.add_argument("--output", default="dist/ivy-clips.mp4")
    parser.add_argument("--voiceover")
    args = parser.parse_args()
    if not shutil.which("ffmpeg"):
        raise SystemExit("FFmpeg is required but was not found on PATH.")
    data = json.loads(Path(args.storyboard).read_text(encoding="utf-8"))
    scenes = data.get("scenes", [])
    if not scenes:
        raise SystemExit("Storyboard must contain at least one scene.")
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as folder:
        folder = Path(folder)
        listing = folder / "scenes.txt"
        with listing.open("w", encoding="utf-8") as stream:
            for index, scene in enumerate(scenes):
                frame = folder / f"scene_{index:04d}.jpg"
                make_frame(scene, index, len(scenes), frame)
                stream.write(f"file '{frame.as_posix()}'\\n")
                stream.write(f"duration {max(1.0, float(scene.get('duration', 4))):.3f}\\n")
            last = folder / f"scene_{len(scenes)-1:04d}.jpg"
            stream.write(f"file '{last.as_posix()}'\\n")
        command = ["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(listing), "-r", "30", "-vf", "scale=1080:1920,format=yuv420p"]
        if args.voiceover:
            voice = Path(args.voiceover)
            if not voice.is_file():
                raise SystemExit(f"Voice-over file not found: {voice}")
            command += ["-i", str(voice), "-map", "0:v:0", "-map", "1:a:0", "-c:a", "aac", "-b:a", "192k", "-shortest"]
        else:
            command += ["-an"]
        command += ["-c:v", "libx264", "-preset", "veryfast", "-crf", "21", str(output)]
        subprocess.run(command, check=True)
    print(f"Rendered video: {output}")

if __name__ == "__main__":
    main()
