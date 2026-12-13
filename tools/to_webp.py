"""Convert an image to a drawable-nodpi WebP, cropped to the target aspect and resized.
usage: python tools/to_webp.py <source> <resource_name> [WxH=1080x720] [quality=88]"""
import os, sys
from PIL import Image
src, name = sys.argv[1], sys.argv[2]
w, h = map(int, (sys.argv[3] if len(sys.argv) > 3 else "1080x720").split("x"))
q = int(sys.argv[4]) if len(sys.argv) > 4 else 88
im = Image.open(src).convert("RGB")
r = w / h
if im.width / im.height > r:
    nw = int(im.height * r); im = im.crop(((im.width - nw) // 2, 0, (im.width + nw) // 2, im.height))
else:
    nh = int(im.width / r); im = im.crop((0, (im.height - nh) // 2, im.width, (im.height + nh) // 2))
out = os.path.join(os.path.dirname(__file__), "..", "app/src/main/res/drawable-nodpi", name + ".webp")
im.resize((w, h), Image.LANCZOS).save(out, "WEBP", quality=q); print(os.path.normpath(out), w, "x", h)
