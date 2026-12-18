"""Create a labelled contact sheet from rendered scene preview frames."""
import argparse, json, math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

def create_contact_sheet(frames, output, columns=4, cell_width=270):
    paths = [Path(p) for p in frames]
    if not paths:
        raise ValueError("No preview frames were supplied.")
    thumbs = []
    for p in paths:
        with Image.open(p) as im:
            im = im.convert("RGB")
            h = int(cell_width * im.height / im.width)
            im.thumbnail((cell_width, h), Image.Resampling.LANCZOS)
            thumbs.append((p.stem, im.copy()))
    label_h, gap = 34, 16
    cell_h = max(im.height for _, im in thumbs) + label_h
    rows = math.ceil(len(thumbs) / columns)
    sheet = Image.new("RGB", (columns * cell_width + (columns + 1) * gap,
                              rows * cell_h + (rows + 1) * gap), "#171923")
    draw = ImageDraw.Draw(sheet)
    try: font = ImageFont.truetype("DejaVuSans.ttf", 17)
    except OSError: font = ImageFont.load_default()
    for i, (name, im) in enumerate(thumbs):
        x = gap + (i % columns) * (cell_width + gap)
        y = gap + (i // columns) * (cell_h + gap)
        sheet.paste(im, (x, y))
        draw.text((x, y + im.height + 8), name.replace("frame_", "FRAME "), fill="white", font=font)
    Path(output).parent.mkdir(parents=True, exist_ok=True)
    sheet.save(output, quality=92)
    return {"frames": len(thumbs), "columns": columns, "rows": rows, "width": sheet.width, "height": sheet.height}

def main():
    p=argparse.ArgumentParser();p.add_argument("--frames-json",required=True);p.add_argument("--output",required=True);p.add_argument("--columns",type=int,default=4);a=p.parse_args()
    result=create_contact_sheet(json.loads(Path(a.frames_json).read_text()),a.output,a.columns)
    print(f"Contact sheet: {result['frames']} frames → {a.output}")
if __name__=="__main__":main()
