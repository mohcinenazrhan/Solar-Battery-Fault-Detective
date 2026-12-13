"""Contact sheet of drawable-nodpi images matching a prefix, labelled with the cases that use them.
usage: python tools/art_sheet.py [prefix=field_]   -> .scratch/art_sheet.png"""
import glob, json, os, sys
from PIL import Image, ImageDraw
base = os.path.join(os.path.dirname(__file__), "..")
prefix = sys.argv[1] if len(sys.argv) > 1 else "field_"
files = sorted(glob.glob(os.path.join(base, "app/src/main/res/drawable-nodpi", prefix + "*.webp")))
uses = {}
for p in glob.glob(os.path.join(base, "app/src/main/assets/content/*.json")):
    text = open(p, encoding="utf-8").read(); cid = json.loads(text)["id"]
    for f in files:
        n = os.path.basename(f)[:-5]
        if f'"{n}"' in text: uses.setdefault(n, []).append(cid)
W, H, cols = 360, 240, 4
rows = max(1, (len(files) + cols - 1) // cols)
sheet = Image.new("RGB", (W * cols, (H + 24) * rows), "black"); d = ImageDraw.Draw(sheet)
for i, f in enumerate(files):
    n = os.path.basename(f)[:-5]; x, y = (i % cols) * W, (i // cols) * (H + 24)
    sheet.paste(Image.open(f).convert("RGB").resize((W, H)), (x, y))
    d.text((x + 4, y + H + 4), n + " " + ",".join(sorted(uses.get(n, []))), fill="white")
os.makedirs(os.path.join(base, ".scratch"), exist_ok=True)
out = os.path.join(base, ".scratch", "art_sheet.png"); sheet.save(out); print(out, len(files), "images")
