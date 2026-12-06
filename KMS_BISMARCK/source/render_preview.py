"""Render documentation/preview_{side,top,oblique}.png from the .mcstructure (needs Pillow).
These are flat-colour previews for checking the silhouette against reference drawings, not in-game shots."""
import os
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import nbt_le  # noqa: E402

COLOURS = [  # first matching prefix wins
    ("polished_blackstone", (53, 48, 56)), ("blackstone", (42, 36, 41)), ("polished_deepslate", (72, 72, 73)),
    ("deepslate_tiles", (54, 54, 55)), ("andesite", (136, 136, 136)), ("stone", (125, 125, 125)),
    ("red_terracotta", (143, 61, 46)), ("packed_mud", (142, 106, 79)), ("stripped_birch", (196, 176, 118)),
    ("smooth_sandstone", (216, 209, 157)), ("calcite", (223, 224, 220)),
    ("light_gray_concrete", (160, 160, 155)), ("gray_concrete", (90, 92, 96)), ("black", (25, 25, 28)),
    ("brown_terracotta", (110, 50, 35)), ("green_terracotta", (75, 95, 45)), ("birch_planks", (205, 185, 130)), ("smooth_stone", (175, 175, 175)),
    ("andesite_wall", (125, 125, 125)), ("iron_bars", (110, 110, 110)), ("white", (232, 232, 232)),
    ("redstone_lamp", (170, 110, 60)), ("glass_pane", (170, 210, 230)), ("iron", (205, 205, 205)),
    ("green_concrete", (70, 100, 40)), ("light_blue", (100, 170, 210)), ("waxed", (200, 120, 80)),
    ("sea_lantern", (225, 240, 240)), ("polished_andesite", (140, 145, 140)), ("ladder", (150, 110, 60)),
    ("spruce", (110, 80, 50)), ("lever", (120, 90, 60)), ("deepslate", (60, 60, 65)), ("verdant", (150, 230, 120)),
    ("red_stained", (220, 40, 40)), ("green_stained", (40, 200, 40)), ("redstone_wire", (160, 20, 20)),
]


def load(folder):
    """Join the X segments kms_bismarck_0..n into one lookup."""
    segs, lx = [], 0
    i = 0
    while os.path.exists(os.path.join(folder, f"kms_bismarck_{i}.mcstructure")):
        r = nbt_le.loads(open(os.path.join(folder, f"kms_bismarck_{i}.mcstructure"), "rb").read())
        sx, ly, lz = r["size"]
        idx = r["structure"]["block_indices"][0]
        pal = [b["name"][10:] for b in r["structure"]["palette"]["default"]["block_palette"]]
        cols = [None if n == "air" else next((v for k, v in COLOURS if n.startswith(k)), (150, 150, 150)) for n in pal]
        segs.append((lx, sx, idx, cols))
        lx += sx
        i += 1

    def col(x, y, z):
        for x0, sx, idx, cols in segs:
            if x0 <= x < x0 + sx:
                v = idx[((x - x0) * ly + y) * lz + z]
                return None if v < 0 else cols[v]
        return None
    return lx, ly, lz, col


def main():
    path = os.path.join(ROOT, "behavior_pack", "structures", "bismarck")
    lx, ly, lz, col = load(path)
    out = os.path.join(ROOT, "documentation")
    s = 6
    side = Image.new("RGB", (lx * s, ly * s), (135, 180, 225))
    d = ImageDraw.Draw(side)
    for x in range(lx):
        for y in range(ly):
            c = next((col(x, y, z) for z in range(lz - 1, -1, -1) if col(x, y, z)), None)
            if c is None and y <= 8:
                c = (40, 80, 140)
            if c:
                d.rectangle([x * s, (ly - 1 - y) * s, x * s + s - 1, (ly - y) * s - 1], fill=c)
    side.save(os.path.join(out, "preview_side.png"))
    top = Image.new("RGB", (lx * s, lz * s), (40, 80, 140))
    d = ImageDraw.Draw(top)
    for x in range(lx):
        for z in range(lz):
            c = next((col(x, y, z) for y in range(ly - 1, -1, -1) if col(x, y, z)), None)
            if c:
                d.rectangle([x * s, z * s, x * s + s - 1, z * s + s - 1], fill=c)
    top.save(os.path.join(out, "preview_top.png"))
    # oblique view from starboard, above the waterline
    s = 5
    img = Image.new("RGB", (int(lx * s + lz * s * 0.8) + 40, int(ly * s + lz * s * 0.55) + 40), (150, 190, 225))
    d = ImageDraw.Draw(img)

    def p(x, y, z):
        return 20 + x * s + (lz - z) * s * 0.8, 20 + (ly - y) * s + z * s * 0.55

    for z in range(lz):
        for x in range(-2, lx + 2):
            a = p(x, 8, z)
            d.rectangle([a[0], a[1], a[0] + s, a[1] + s * 0.6], fill=(40, 90, 150))
    shade = lambda c, f: tuple(max(0, min(255, int(v * f))) for v in c)  # noqa: E731
    for z in range(lz):
        for y in range(9, ly):
            for x in range(lx - 1, -1, -1):
                c = col(x, y, z)
                if not c:
                    continue
                x0, y0 = p(x, y + 1, z)
                x1, y1 = p(x, y + 1, z + 1)
                d.polygon([(x0, y0), (x0 + s, y0), (x1 + s, y1), (x1, y1)], fill=shade(c, 1.12))
                d.rectangle([x1, y1, x1 + s, y1 + s], fill=shade(c, 0.95))
                a, b = p(x + 1, y + 1, z), p(x + 1, y + 1, z + 1)
                d.polygon([a, b, (b[0], b[1] + s), (a[0], a[1] + s)], fill=shade(c, 0.8))
    img.save(os.path.join(out, "preview_oblique.png"))
    print("wrote documentation/preview_side.png, preview_top.png, preview_oblique.png")


if __name__ == "__main__":
    main()
