#!/usr/bin/env python3
"""Builds Klaude's Clawd sprites from a ClawdMoji checkout (https://github.com/afspies/ClawdMoji, MIT).

    python3 tools/clawd/make_sprites.py /path/to/ClawdMoji

Writes app/src/main/assets/clawd/<name>.png (a horizontal strip of 128x128 frames) and
app/src/main/assets/clawd/sprites.json (frame count, per-frame milliseconds, ground line).

Two kinds of sprite:
- Everyday poses (idle, walk, sleep, hop, look, happy, wave) drawn here from ClawdMoji's own 12x8 grid,
  colours, closed/happy eye helpers and white outline, at the size its animated variants use, so they
  match those variants exactly.
- ClawdMoji's animated variants (love, fire, mariachi, ...) as they are, frame by frame. Variants with an
  opaque square background (moonlight, downunder) and the eye-only clawd9000 are left out: they cannot
  stand on the widget's platform.

The ground line is the row Clawd's feet (or the variant's lowest prop) rest on, so every sprite stands on
the same platform. Requires Pillow and NumPy.
"""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageSequence

SRC = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(SRC))
from shared.clawd import ART, GX, GY, CLAWD_RGB, EYE_RGB, WHITE_RGB, border_mask, pen_disk, shut_eye, happy_eye  # noqa: E402

OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/clawd"
OUT.mkdir(parents=True, exist_ok=True)
S = 128            # frame size, as ClawdMoji
CELL = 8           # the size its animated variants draw Clawd at (96 px wide)
OX = (S - GX * CELL) // 2
GROUND = 124       # feet rest on this row (leaves room for the 3 px outline)
Z_RGB = (111, 127, 168)

VARIANTS = ["love", "dealwithit", "notclawd", "clown", "detective", "bugcatcher", "mariachi", "fire", "mad",
            "melting", "cakeaboo", "birthday", "rain", "surf", "santa", "sushi", "barbie", "corkhat",
            "robinhood", "unclesam"]

# A tiny pixel "z" for sleeping (4x4, scaled).
Z_GLYPH = ["####", "..#.", ".#..", "####"]


def draw(rows, eyes="open", dy=0, extra=None):
    """One frame: `rows` is a 12x8 grid ('#' body, 'O' eye cell), moved down by dy pixels."""
    body = np.zeros((S, S), bool)
    eye_cells = []
    oy = GROUND - GY * CELL + dy
    for j, row in enumerate(rows):
        for i, ch in enumerate(row):
            if ch in "#O":
                y, x = oy + j * CELL, OX + i * CELL
                body[max(0, y):y + CELL, x:x + CELL] = True
                if ch == "O":
                    eye_cells.append((y, x))
    img = np.zeros((S, S, 4), np.uint8)
    img[border_mask(body, pen_disk(3))] = WHITE_RGB + (255,)
    img[body] = CLAWD_RGB + (255,)
    rgb = img[..., :3]
    for (y, x) in eye_cells:
        if eyes == "open":
            rgb[y:y + CELL, x:x + CELL] = EYE_RGB
        elif eyes in ("shut", "happy"):
            ink = np.zeros((S, S), np.uint8)           # the helpers draw into a 2-D label array
            (shut_eye if eyes == "shut" else happy_eye)(ink, y, x, CELL, 1)
            rgb[ink == 1] = EYE_RGB
        elif eyes in ("left", "right"):
            w = CELL * 5 // 8
            x0 = x if eyes == "left" else x + CELL - w
            rgb[y:y + CELL, x0:x0 + w] = EYE_RGB
    if extra:
        extra(img)
    return img


def with_cells(rows, remove=(), add=()):
    g = [list(r) for r in rows]
    for (j, i) in remove:
        g[j][i] = "."
    for (j, i) in add:
        g[j][i] = "#"
    return ["".join(r) for r in g]


LEGS_A = [(7, 4), (7, 9)]            # lift two legs...
LEGS_B = [(7, 2), (7, 7)]            # ...then the other two
TUCKED = ART[:6]                     # no legs: sitting


def z_letter(img, x, y, scale, alpha):
    mask = np.zeros((S, S), bool)
    for j, row in enumerate(Z_GLYPH):
        for i, ch in enumerate(row):
            if ch == "#":
                yy, xx = y + j * scale, x + i * scale
                if 0 <= yy < S - scale and 0 <= xx < S - scale:
                    mask[yy:yy + scale, xx:xx + scale] = True
    ring = border_mask(mask, pen_disk(1))
    a = int(255 * alpha)
    img[ring & (img[..., 3] == 0)] = WHITE_RGB + (a,)
    img[mask] = Z_RGB + (a,)


def sleep_frame(k, n):
    sitting = TUCKED + ["." * GX, "." * GX]
    def zs(img):
        for idx in range(2):
            p = ((k / n) + idx * 0.5) % 1.0          # two z's rising out of phase
            x = 96 + int(10 * p) + idx * 4
            y = 70 - int(60 * p)
            alpha = min(1.0, 3 * (1 - p))
            z_letter(img, x, y, 2 + int(2 * p), alpha)
    breathe = 1 if (k % n) >= n // 2 else 0
    return draw(sitting, "shut", dy=2 * CELL + breathe, extra=zs)


def procedural():
    out = {}
    idle = [draw(ART) for _ in range(28)]
    idle[24] = idle[25] = draw(ART, "shut")
    out["idle"] = (idle, [100] * 28)
    a = with_cells(ART, remove=LEGS_A); b = with_cells(ART, remove=LEGS_B)
    out["walk"] = ([draw(a, dy=-2), draw(ART), draw(b, dy=-2), draw(ART)], [130] * 4)
    out["sleep"] = ([sleep_frame(k, 24) for k in range(24)], [150] * 24)
    hop_dy = [4, -6, -14, -20, -22, -20, -14, -6, 0, 4, 0, 0]
    hop = [draw(TUCKED + ["." * GX] * 2, dy=2 * CELL - 4) if d == 4 else draw(ART, dy=d) for d in hop_dy]
    out["hop"] = (hop, [70] * len(hop))
    look = [draw(ART)] * 5 + [draw(ART, "left")] * 6 + [draw(ART)] * 3 + [draw(ART, "right")] * 6 + [draw(ART)] * 2
    out["look"] = (look, [120] * len(look))
    out["happy"] = ([draw(ART, "happy"), draw(ART, "happy", dy=-4), draw(ART, "happy", dy=-6), draw(ART, "happy", dy=-4)], [110] * 4)
    up = with_cells(ART, remove=[(2, 11), (3, 11)], add=[(1, 11), (0, 11)])
    mid = with_cells(ART, remove=[(3, 11)], add=[(1, 11)])
    out["wave"] = ([draw(ART, "happy"), draw(mid, "happy"), draw(up, "happy"), draw(mid, "happy")] * 2, [120] * 8)
    return out


def variant(name):
    gif = next((SRC / "emoji" / name).glob("*.gif"))
    im = Image.open(gif)
    frames, durs = [], []
    for fr in ImageSequence.Iterator(im):
        frames.append(np.array(fr.convert("RGBA")))
        durs.append(max(20, int(fr.info.get("duration", 100) or 100)))
    return frames, durs


def ground_of(frames):
    rows = [np.where(f[..., 3].any(1))[0] for f in frames]
    return int(max(r.max() for r in rows if len(r))) + 1


def save(name, frames, durs, ground, meta):
    strip = Image.new("RGBA", (S * len(frames), S), (0, 0, 0, 0))
    for i, f in enumerate(frames):
        strip.paste(Image.fromarray(f, "RGBA"), (i * S, 0))
    strip.save(OUT / f"{name}.png", optimize=True)
    meta[name] = {"frames": len(frames), "size": S, "ms": durs, "ground": ground}


def main():
    meta = {}
    for name, (frames, durs) in procedural().items():
        save(name, frames, durs, GROUND, meta)
    for name in VARIANTS:
        frames, durs = variant(name)
        save(name, frames, durs, ground_of(frames), meta)
    (OUT / "sprites.json").write_text(json.dumps(meta, indent=1) + "\n")
    total = sum((OUT / f"{n}.png").stat().st_size for n in meta)
    print(f"{len(meta)} sprites, {total // 1024} KB -> {OUT}")


main()


def launcher_icon():
    """The adaptive launcher icon: Clawd's 12x8 grid with a white outline, centred in the safe zone."""
    cell, ox, oy = 5, 24, 34
    res = Path(__file__).resolve().parents[2] / "app/src/main/res/drawable"
    def rects(chars, grow):
        d = []
        for j, row in enumerate(ART):
            for i, ch in enumerate(row):
                if ch in chars:
                    x, y = ox + i * cell - grow, oy + j * cell - grow
                    s = cell + 2 * grow
                    d.append(f"M{x},{y}h{s}v{s}h-{s}z")
        return "".join(d)
    hexrgb = lambda c: "#FF%02X%02X%02X" % c
    vec = lambda paths: ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
                         '    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n'
                         + "".join(f'    <path android:fillColor="{c}" android:pathData="{d}" />\n' for c, d in paths) + "</vector>\n")
    note = "<!-- Generated by tools/clawd/make_sprites.py from ClawdMoji's 12x8 grid (MIT). -->\n"
    (res / "ic_launcher_clawd.xml").write_text(note + vec([
        ("#FFFFFFFF", rects("#O", 2)), (hexrgb(CLAWD_RGB), rects("#O", 0)), (hexrgb(EYE_RGB), rects("O", 0))]))
    (res / "ic_launcher_clawd_mono.xml").write_text(note + vec([("#FFFFFFFF", rects("#O", 0))]))
    print("wrote launcher icon")


launcher_icon()
