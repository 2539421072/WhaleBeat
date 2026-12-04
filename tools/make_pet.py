"""
Rebuild the pet sprite sheets from the full frame sets.

Why this exists: the sheets that shipped up to dev8 were 10x5 = 50 frames per
action, but every source clip is 10.04s pulled at 10 fps, i.e. 100 frames. Only
the first half of each animation ever reached the sheet, so every action visibly
stopped in the middle of its motion and snapped back to idle.

This script packs all 100 frames into a 10x10 grid (120x144 per cell, the same
cell size as the older 1.4.0-dev1 assets and still ~1.2x the 46x54dp the app
draws), so playback at 10 fps covers the whole 10s clip.

Usage:  py -3 tools/make_pet.py
"""
from PIL import Image, ImageFilter
import os
import sys

SRC = r"F:\dsh project\kugou-tv\refs\dsh-pet\frames30"
OUT = r"F:\dsh project\kugou-tv\WhaleBeat\app\src\main\assets\pet"

CELL_W, CELL_H = 120, 144
COLS, ROWS = 10, 10
FRAMES = COLS * ROWS


def with_alpha(im: Image.Image) -> Image.Image:
    """Near-black background -> transparent, dilated 1px to kill the halo."""
    im = im.convert("RGB")
    mask = im.convert("L").point(lambda v: 255 if v < 12 else 0)
    mask = mask.filter(ImageFilter.MaxFilter(3))
    rgba = im.convert("RGBA")
    rgba.putalpha(mask.point(lambda v: 0 if v else 255))
    return rgba


def main() -> int:
    if not os.path.isdir(SRC):
        print(f"missing source dir: {SRC}")
        return 1
    os.makedirs(OUT, exist_ok=True)

    actions = sorted(d for d in os.listdir(SRC) if os.path.isdir(os.path.join(SRC, d)))
    print(f"actions: {len(actions)}")
    for action in actions:
        folder = os.path.join(SRC, action)
        files = sorted(f for f in os.listdir(folder) if f.lower().endswith(".png"))
        if len(files) < FRAMES:
            print(f"  !! {action}: only {len(files)} frames, padding with the last one")
        sheet = Image.new("RGBA", (CELL_W * COLS, CELL_H * ROWS), (0, 0, 0, 0))
        for i in range(FRAMES):
            name = files[min(i, len(files) - 1)]
            frame = with_alpha(Image.open(os.path.join(folder, name)).resize((CELL_W, CELL_H), Image.LANCZOS))
            sheet.paste(frame, ((i % COLS) * CELL_W, (i // COLS) * CELL_H))
        target = os.path.join(OUT, f"pet_{action}.webp")
        sheet.save(target, "WEBP", quality=85, method=6)
        print(f"  {action}: {len(files)} frames -> {os.path.basename(target)} {os.path.getsize(target)//1024} KiB")

    idle_src = os.path.join(SRC, "idle.png")
    if os.path.isfile(idle_src):
        idle = with_alpha(Image.open(idle_src).resize((CELL_W, CELL_H), Image.LANCZOS))
        idle.save(os.path.join(OUT, "pet_idle.webp"), "WEBP", quality=90, method=6)
        print("  idle -> pet_idle.webp")
    return 0


if __name__ == "__main__":
    sys.exit(main())
