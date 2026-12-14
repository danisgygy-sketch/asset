"""Draws the skill's reference figures (original work, CC0). Run: python3 make_figures.py  -> ../images/*.png

Shading is computed from a real light direction (Lambert + bounce + specular), so the figures show light the way it behaves.
"""
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'images')
FONT = '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
BOLD = '/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
INK = (30, 28, 36)
PAPER = (250, 248, 244)
ACCENT = (214, 40, 90)


def font(size, bold=False):
    return ImageFont.truetype(BOLD if bold else FONT, size)


def canvas(w, h, title=None):
    im = Image.new('RGB', (w, h), PAPER)
    d = ImageDraw.Draw(im)
    if title:
        d.text((24, 18), title, fill=INK, font=font(30, True))
    return im, d


def label(d, xy, text, to=None, size=18, color=ACCENT, anchor='la'):
    """Text at xy, with a leader line to `to` (the thing it names)."""
    if to:
        d.line([xy, to], fill=color, width=2)
        d.ellipse([to[0] - 4, to[1] - 4, to[0] + 4, to[1] + 4], fill=color)
    d.text(xy, text, fill=INK, font=font(size), anchor=anchor)


def save(im, name):
    os.makedirs(OUT, exist_ok=True)
    im.save(os.path.join(OUT, name), optimize=True)
    print('wrote', name, im.size)


def norm(v):
    v = np.array(v, dtype=float)
    return v / np.linalg.norm(v)


LIGHT = norm([-0.55, -0.65, 0.55])  # from the top left, a bit in front (x right, y down, z to the viewer)
BOUNCE = norm([0.35, 0.9, 0.1])     # light bounced up from the floor
VIEW = np.array([0, 0, 1.0])


def sphere_terms(r):
    """Normal-based light terms for a sphere of radius r: (inside mask, lambert, bounce, spec)."""
    y, x = np.mgrid[-r:r, -r:r] + 0.5
    inside = x * x + y * y <= r * r
    z = np.sqrt(np.clip(r * r - x * x - y * y, 0, None))
    n = np.stack([x, y, z], -1) / r
    lam = n @ LIGHT
    bounce = np.clip(n @ BOUNCE, 0, None)
    refl = 2 * lam[..., None] * n - LIGHT
    spec = np.clip(refl @ VIEW, 0, None) ** 40
    return inside, lam, bounce, spec


def paste_rgba(im, arr, alpha, at):
    rgba = np.dstack([np.clip(arr, 0, 255).astype(np.uint8), (np.clip(alpha, 0, 1) * 255).astype(np.uint8)])
    im.paste(Image.fromarray(rgba, 'RGBA'), at, Image.fromarray(rgba, 'RGBA'))


def cast_shadow(im, cx, ground, r, dark=0.55, spread=1.0):
    """A soft elliptical cast shadow on the floor, darkest where the form touches it (occlusion)."""
    w, h = int(r * 2.6 * spread), int(r * 0.7)
    y, x = np.mgrid[0:h, 0:w] + 0.5
    ex, ey = (x - w * 0.42) / (w * 0.5), (y - h * 0.5) / (h * 0.5)
    d = np.sqrt(ex * ex + ey * ey)
    a = np.clip(1 - d, 0, 1) ** 0.8 * dark
    contact = np.exp(-(((x - w * 0.3) / (r * 0.35)) ** 2 + ((y - h * 0.5) / (h * 0.18)) ** 2))
    a = np.clip(a + contact * 0.35, 0, 0.9)
    paste_rgba(im, np.zeros((h, w, 3)) + 40, a, (int(cx - r * 0.55), int(ground - h / 2)))


# ---------------------------------------------------------------- 1. light on a sphere
def light_on_sphere():
    im, d = canvas(1320, 760, 'Light on a form: the 7 zones (light from top-left)')
    r = 230
    cx, cy = 430, 380
    cast_shadow(im, cx, cy + r - 10, r)
    inside, lam, bounce, spec = sphere_terms(r)
    light = 0.45 + 0.52 * np.clip(lam, 0, 1) ** 0.8
    dark = 0.2 + 0.18 * bounce                                   # the shadow side: lifted only by bounce
    t = np.clip((lam + 0.06) / 0.12, 0, 1)                       # a short turn from light to shadow
    v = light * t + dark * (1 - t)
    v -= 0.1 * np.exp(-((lam + 0.12) / 0.1) ** 2)                # the core shadow: just past the terminator, darkest
    v = np.clip(v + spec * 0.5, 0, 1) * 255
    paste_rgba(im, np.dstack([v, v, v * 0.98]), inside.astype(float), (cx - r, cy - r))
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=INK, width=3)
    lx, ly = cx - 330, cy - 300
    d.line([(lx, ly), (cx - 140, cy - 130)], fill=(240, 170, 0), width=6)
    d.polygon([(cx - 140, cy - 130), (cx - 165, cy - 132), (cx - 145, cy - 150)], fill=(240, 170, 0))
    d.text((lx - 20, ly - 34), 'LIGHT', fill=(200, 130, 0), font=font(22, True))
    X = 740
    label(d, (X, 120), '1 Highlight: the light mirrored, hard and small', (cx - 95, cy - 120))
    label(d, (X, 175), '2 Light: faces the light, the brightest values', (cx - 120, cy - 20))
    label(d, (X, 230), '3 Halftone: turning away, getting darker', (cx + 40, cy - 60))
    label(d, (X, 285), '4 Core shadow / terminator: darkest band of the form', (cx + 120, cy + 100))
    label(d, (X, 340), '5 Reflected light: bounce from the floor,', (cx + 150, cy + 170))
    d.text((X + 22, 364), 'always darker than any halftone', fill=INK, font=font(18))
    label(d, (X, 420), '6 Cast shadow: the form blocks the light', (cx + 260, cy + r + 5))
    label(d, (X, 475), '7 Occlusion: darkest, where form meets floor', (cx + 40, cy + r - 2))
    d.text((X, 560), 'Rule: every value in the shadow side is darker', fill=INK, font=font(18, True))
    d.text((X, 586), 'than every value in the light side.', fill=INK, font=font(18, True))
    d.text((X, 630), 'Anime/manhwa keeps 1, 2, 4 (as a hard edge) and', fill=INK, font=font(18))
    d.text((X, 656), 'often 5 as a rim of colour. See cel-vs-soft.png.', fill=INK, font=font(18))
    save(im, 'light-on-sphere.png')


# ---------------------------------------------------------------- 2. the same form in three styles
def rgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], dtype=float)


def styles():
    im, d = canvas(1500, 640, 'One form, three looks: flat  ->  cel (anime)  ->  soft (manhwa)')
    r = 170
    base, shade, deep, rim = rgb('#F4C7A1'), rgb('#C98A86'), rgb('#A0607A'), rgb('#FFE9C9')
    inside, lam, bounce, spec = sphere_terms(r)
    names = ['FLAT: base colour only', 'CEL: base + one hard shadow', 'SOFT: + soft edge, deep core,', '']
    for i in range(3):
        cx = 260 + i * 490
        cy = 330
        if i == 0:
            col = np.broadcast_to(base, lam.shape + (3,)).copy()
        elif i == 1:
            t = (lam > 0.05).astype(float)[..., None]
            col = base * t + shade * (1 - t)
            col = np.where((spec > 0.5)[..., None], np.array([255, 252, 245.0]), col)
        else:
            t = np.clip((lam - 0.0) / 0.35 + 0.5, 0, 1)[..., None]
            col = base * t + shade * (1 - t)
            core = np.exp(-((lam + 0.05) / 0.12) ** 2)[..., None]
            col = col * (1 - core * 0.35) + deep * core * 0.35
            rimm = (np.clip(bounce - 0.55, 0, 1) * 2.2)[..., None] * (lam < 0)[..., None]
            col = col + (rim - col) * np.clip(rimm, 0, 0.8)
            col = col + (255 - col) * np.clip(spec * 1.4, 0, 1)[..., None]
        paste_rgba(im, col, inside.astype(float), (cx - r, cy - r))
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=INK, width=3)
        d.text((cx, cy + r + 30), names[i], fill=INK, font=font(19, True), anchor='mm')
    d.text((1240, 330 + r + 56), 'rim light from the bounce', fill=INK, font=font(19, True), anchor='mm')
    for i, (c, n) in enumerate([(base, 'base'), (shade, 'shadow: darker, redder, a bit purple'), (deep, 'core: deeper still'), (rim, 'rim/bounce: warm, light')]):
        d.rectangle([40 + i * 360, 590, 80 + i * 360, 620], fill=tuple(int(x) for x in c), outline=INK)
        d.text((90 + i * 360, 596), n, fill=INK, font=font(16))
    save(im, 'cel-vs-soft.png')


# ---------------------------------------------------------------- 3. the Muse colouring pipeline
def blob_masks(w, h):
    """A simple character bust: head, hair cap, body, as boolean masks."""
    y, x = np.mgrid[0:h, 0:w] + 0.5
    head = ((x - w * 0.5) / (w * 0.27)) ** 2 + ((y - h * 0.42) / (h * 0.26)) ** 2 <= 1
    cap = ((x - w * 0.5) / (w * 0.31)) ** 2 + ((y - h * 0.36) / (h * 0.27)) ** 2 <= 1
    fringe = h * 0.27 + h * 0.07 * np.abs(np.sin((x - w * 0.5) / (w * 0.07)))  # scalloped bangs: clumps ending in tips
    sides = (np.abs(x - w * 0.5) > w * 0.21) & (y < h * 0.56 - np.abs(x - w * 0.5) * 0.05)
    hair = cap & ((y < fringe) | sides)
    body = (((x - w * 0.5) / (w * 0.42)) ** 2 + ((y - h * 1.02) / (h * 0.36)) ** 2 <= 1)
    return [('body', body & ~head, '#6E8FD8'), ('head', head, '#F6CFAE'), ('hair', hair, '#3B3350')]


def shade(mask, dx, dy, soft=0):
    """What drawing_shade does: the part of the form the light no longer covers once the form moves toward the light."""
    h, w = mask.shape
    moved = np.zeros_like(mask)  # the form shifted by (dx, dy) toward the light, no wrap-around
    moved[max(0, dy):h + min(0, dy), max(0, dx):w + min(0, dx)] = mask[max(0, -dy):h - max(0, dy), max(0, -dx):w - max(0, dx)]
    s = (mask & ~moved).astype(float)
    if soft:
        s = np.asarray(Image.fromarray((s * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(soft)), float) / 255 * mask
    return s


def outline(mask, width=3):
    m = Image.fromarray((mask * 255).astype(np.uint8))
    return (np.asarray(m.filter(ImageFilter.MaxFilter(width * 2 + 1)), float) > 0) & ~mask


def pipeline():
    W, H = 300, 330
    im, d = canvas(W * 5 + 60, H + 190, 'Colouring pipeline in Muse (each step is one tool call)')
    parts = blob_masks(W, H)
    lines = np.zeros((H, W), bool)
    for _, m, _ in parts:
        lines |= outline(m, 2)
    flats = np.full((H, W, 3), 255.0)
    for _, m, c in parts:
        flats[m] = rgb(c)
    sh = np.zeros((H, W))
    hi = np.zeros((H, W))
    for _, m, _ in parts:
        sh = np.maximum(sh, shade(m, -26, -22))
        hi = np.maximum(hi, shade(m, 14, 12))
    shadow_col = rgb('#8A7AA8') / 255
    shaded = flats * (1 - sh[..., None] * (1 - shadow_col))
    lit = shaded + (255 - shaded) * hi[..., None] * 0.55
    soft_sh = np.zeros((H, W))
    for _, m, _ in parts:
        soft_sh = np.maximum(soft_sh, shade(m, -26, -22, soft=6))
    final = flats * (1 - soft_sh[..., None] * (1 - shadow_col))
    final = final + (rgb('#FFE6C8') - final) * (hi * 0.6)[..., None]
    steps = [
        ('1 Lines', np.where(lines[..., None], np.array(INK, float), 255.0), 'draw_stroke smooth + autoWeight'),
        ('2 Flats', np.where(lines[..., None], np.array(INK, float), flats), 'drawing_auto_flat'),
        ('3 Shadow', np.where(lines[..., None], np.array(INK, float), shaded), 'select wand + drawing_shade'),
        ('4 Rim light', np.where(lines[..., None], np.array(INK, float), lit), 'drawing_shade highlight'),
        ('5 Soft finish', np.where(lines[..., None], np.array(INK, float), final), 'shade soft: 6-12'),
    ]
    for i, (name, arr, tool) in enumerate(steps):
        x0 = 20 + i * (W + 10)
        im.paste(Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8)), (x0, 80))
        d.rectangle([x0, 80, x0 + W, 80 + H], outline=(200, 196, 190))
        d.text((x0 + 8, 80 + H + 12), name, fill=INK, font=font(20, True))
        d.text((x0 + 8, 80 + H + 42), tool, fill=ACCENT, font=font(15))
    d.text((20, 80 + H + 80), 'Light from top-left. Shadow layer: blend multiply + clip to flats. Light layer: blend screen/add + clip.', fill=INK, font=font(16))
    save(im, 'pipeline.png')


# ---------------------------------------------------------------- 4. head proportions
def eye(d, cx, cy, w, h, flip=False, squash=1.0):
    """A simple anime eye: thick upper lash line, tall iris, pupil, two highlights."""
    s = -1 if flip else 1
    w *= squash
    d.ellipse([cx - w * 0.32, cy - h * 0.55, cx + w * 0.32, cy + h * 0.5], fill=(90, 70, 140), outline=INK, width=2)
    d.ellipse([cx - w * 0.14, cy - h * 0.2, cx + w * 0.14, cy + h * 0.25], fill=(30, 20, 50))
    d.ellipse([cx - w * 0.25, cy - h * 0.42, cx - w * 0.05, cy - h * 0.18], fill=(255, 255, 255))
    d.ellipse([cx + w * 0.1, cy + h * 0.15, cx + w * 0.2, cy + h * 0.28], fill=(255, 255, 255))
    d.line([(cx - s * w * 0.55, cy - h * 0.35), (cx - s * w * 0.1, cy - h * 0.62), (cx + s * w * 0.45, cy - h * 0.5), (cx + s * w * 0.6, cy - h * 0.25)], fill=INK, width=7, joint='curve')
    d.line([(cx - s * w * 0.3, cy + h * 0.55), (cx + s * w * 0.35, cy + h * 0.5)], fill=INK, width=2)


def heads():
    im, d = canvas(1300, 860, 'Head: front and 3/4 (anime / manhwa proportions)')
    cx, top, chin = 330, 120, 700
    hgt = chin - top
    r = hgt * 0.36
    ccy = top + r
    d.ellipse([cx - r, top, cx + r, top + 2 * r], outline=(170, 165, 175), width=2)
    eye_y = top + hgt * 0.53
    jaw = [(cx - r * 0.98, eye_y - hgt * 0.06), (cx - r * 0.85, top + hgt * 0.75), (cx - r * 0.3, chin - hgt * 0.04), (cx, chin),
           (cx + r * 0.3, chin - hgt * 0.04), (cx + r * 0.85, top + hgt * 0.75), (cx + r * 0.98, eye_y - hgt * 0.06)]
    d.line(jaw, fill=INK, width=4, joint='curve')
    d.arc([cx - r, top, cx + r, top + 2 * r], 180, 360, fill=INK, width=4)
    nose_y = eye_y + (chin - eye_y) * 0.45
    mouth_y = nose_y + (chin - nose_y) * 0.38
    brow_y = eye_y - hgt * 0.1
    hair_y = top + (eye_y - top) * 0.35
    for y, n in [(top, 'top of skull'), (hair_y, 'hairline (about 1/3 down to the eyes)'), (brow_y, 'brows'), (eye_y, 'eye line: about HALF (anime: a bit lower)'),
                 (nose_y, 'nose: about halfway eyes -> chin'), (mouth_y, 'mouth: about 1/3 nose -> chin'), (chin, 'chin (pointed, V-shaped jaw in manhwa)')]:
        d.line([(cx - r - 30, y), (cx + r + 30, y)], fill=(120, 170, 220), width=1)
        d.text((cx + r + 40, y), n, fill=INK, font=font(16), anchor='lm')
    ew = r * 0.62
    eye(d, cx - r * 0.45, eye_y, ew, hgt * 0.1)
    eye(d, cx + r * 0.45, eye_y, ew, hgt * 0.1, flip=True)
    d.line([(cx - r * 0.75, brow_y), (cx - r * 0.2, brow_y - 6)], fill=INK, width=3)
    d.line([(cx + r * 0.2, brow_y - 6), (cx + r * 0.75, brow_y)], fill=INK, width=3)
    d.line([(cx + 4, nose_y - 8), (cx - 2, nose_y)], fill=INK, width=3)
    d.line([(cx - r * 0.15, mouth_y), (cx + r * 0.15, mouth_y)], fill=INK, width=3)
    d.line([(cx - r * 0.98, eye_y - 6), (cx - r * 1.08, nose_y)], fill=INK, width=3)
    d.line([(cx + r * 0.98, eye_y - 6), (cx + r * 1.08, nose_y)], fill=INK, width=3)
    d.text((cx, chin + 40), 'Gap between the eyes is about one eye wide.', fill=INK, font=font(17), anchor='mm')
    d.text((cx, chin + 66), 'Ears run from the eye line down to the nose.', fill=INK, font=font(17), anchor='mm')
    # 3/4 view
    qx = 1030
    d.ellipse([qx - r * 0.95, top, qx + r * 0.95, top + 2 * r], outline=(170, 165, 175), width=2)
    d.arc([qx - r * 0.95, top, qx + r * 0.95, top + 2 * r], 150, 360, fill=INK, width=4)
    cl = qx + r * 0.35
    d.arc([cl - r * 0.35, top, cl + r * 0.35, top + 2 * r], 270, 90, fill=(120, 170, 220), width=2)
    jaw3 = [(qx - r * 0.85, eye_y + hgt * 0.02), (qx - r * 0.55, top + hgt * 0.8), (cl - r * 0.05, chin), (cl + r * 0.35, chin - hgt * 0.08),
            (qx + r * 0.85, top + hgt * 0.68), (qx + r * 0.92, eye_y - hgt * 0.04)]
    d.line(jaw3, fill=INK, width=4, joint='curve')
    eye(d, qx - r * 0.2, eye_y, ew, hgt * 0.1)
    eye(d, cl + r * 0.42, eye_y, ew, hgt * 0.1, flip=True, squash=0.6)
    d.line([(cl + r * 0.08, nose_y - 10), (cl + r * 0.15, nose_y)], fill=INK, width=3)
    d.line([(cl - r * 0.15, mouth_y), (cl + r * 0.15, mouth_y)], fill=INK, width=3)
    d.text((qx, chin + 40), '3/4: the centre line curves round the skull;', fill=INK, font=font(17), anchor='mm')
    d.text((qx, chin + 66), 'the far eye is narrower and closer to it.', fill=INK, font=font(17), anchor='mm')
    save(im, 'head-proportions.png')


# ---------------------------------------------------------------- 5. body proportions
def figure(d, x, ground, H, u, skin=(240, 205, 175)):
    """A mannequin H heads tall, each head u px."""
    top = ground - H * u
    d.ellipse([x - u * 0.42, top, x + u * 0.42, top + u], fill=skin, outline=INK, width=2)
    sh_y = top + u * (1.25 if H > 3 else 1.0)
    crotch = ground - H * u * (0.5 if H >= 5 else 0.42)
    sw = u * (0.95 if H >= 6 else 0.7)
    hip = sw * 0.75
    d.polygon([(x - sw, sh_y), (x + sw, sh_y), (x + hip, crotch - u * 0.3), (x, crotch), (x - hip, crotch - u * 0.3)], fill=skin, outline=INK)
    knee = crotch + (ground - crotch) * 0.5
    for s in (-1, 1):
        d.line([(x + s * hip * 0.55, crotch - u * 0.15), (x + s * hip * 0.5, knee), (x + s * hip * 0.45, ground - 4)], fill=INK, width=max(4, int(u * 0.18)), joint='curve')
        elbow = sh_y + (crotch - sh_y) * 0.5
        d.line([(x + s * sw, sh_y + 4), (x + s * (sw + u * 0.12), elbow), (x + s * (sw + u * 0.15), crotch)], fill=INK, width=max(3, int(u * 0.14)), joint='curve')
    d.line([(x, top + u * 0.95), (x, sh_y)], fill=INK, width=max(3, int(u * 0.15)))


def bodies():
    im, d = canvas(1400, 900, 'Height in heads: pick one and keep it for the whole comic')
    ground = 840
    unit_px = 84
    total = 8.5 * unit_px
    for k in range(10):
        y = ground - k * unit_px
        d.line([(60, y), (1360, y)], fill=(215, 225, 240), width=1)
        d.text((30, y), str(k), fill=(120, 140, 170), font=font(16), anchor='mm')
    for x, H, name in [(200, 2.5, 'chibi 2-3'), (430, 5, 'child / cute 4-5'), (700, 6.5, 'anime standard 6-7'), (980, 7.5, 'manhwa adult 7-8'), (1230, 8.5, 'manhwa hero 8-9')]:
        u = unit_px  # one head is the same size for everyone: taller characters have more heads, not bigger ones
        figure(d, x, ground, H, u)
        d.text((x, ground + 25), name, fill=INK, font=font(18, True), anchor='mm')
    d.text((60, 70), 'Landmarks (6-8 heads): chin 1 · chest 2 · navel ~3 · crotch at half · knee halfway crotch->floor · wrist at crotch · elbow at waist.', fill=INK, font=font(17))
    d.text((60, 96), 'Manhwa leads are tall (7.5-9) with long legs and small heads; keep each character\'s height consistent panel to panel.', fill=INK, font=font(17))
    save(im, 'body-proportions.png')


def ribbon(pts, widths):
    """A filled outline around the path pts, widths[i] px wide at each point: how an inked line with pressure looks."""
    p = np.array(pts, float)
    tng = np.gradient(p, axis=0)
    nrm = np.stack([-tng[:, 1], tng[:, 0]], 1) / (np.linalg.norm(tng, axis=1, keepdims=True) + 1e-9)
    half = np.array(widths)[:, None] / 2
    return [tuple(q) for q in p + nrm * half] + [tuple(q) for q in (p - nrm * half)[::-1]]


# ---------------------------------------------------------------- 6. line weight
def line_weight():
    im, d = canvas(1300, 620, 'Line weight: same path, uniform vs inked')
    t = np.linspace(0, 1, 200)
    pts = [(120 + 420 * tt, 300 - 160 * np.sin(np.pi * tt) + 60 * np.sin(3 * np.pi * tt)) for tt in t]
    d.line(pts, fill=INK, width=5)
    d.text((330, 420), 'uniform: flat, stiff', fill=INK, font=font(19, True), anchor='mm')
    d.polygon(ribbon([(x + 640, y) for x, y in pts], [1 + 17 * np.sqrt(min(tt, 1 - tt) / 0.5) * (1 - 0.45 * abs(np.cos(3 * np.pi * tt))) for tt in t]), fill=INK)
    d.text((970, 420), 'inked: tapered ends, swell mid-line (autoWeight)', fill=INK, font=font(19, True), anchor='mm')
    tips = ['THICK: outer silhouette, overlaps, the shadow side, near things', 'THIN: inner detail, hair strands, folds, far things, the lit side',
            'Taper every line end; break the line where light hits hardest', 'Use 3 sizes per picture, e.g. 6 / 3.5 / 2 px at 1000 px canvas']
    for i, s in enumerate(tips):
        d.text((120, 480 + i * 30), '• ' + s, fill=INK, font=font(18))
    save(im, 'line-weight.png')


# ---------------------------------------------------------------- 7. hair as clumps
def hair():
    im, d = canvas(1300, 720, 'Hair: big clumps over a skull, with a gap for volume')

    def clump(root, ctrl, tip, w):
        t = np.linspace(0, 1, 40)[:, None]
        path = (1 - t) ** 2 * np.array(root) + 2 * (1 - t) * t * np.array(ctrl) + t ** 2 * np.array(tip)
        return ribbon(path, [w * (1 - tt) ** 0.7 + 1 for tt in t[:, 0]])

    for k, cx in enumerate([320, 940]):
        cy, r = 380, 180
        R = r + 30  # the hair mass sits off the skull
        parts = []
        # fringe: clumps fall from the crown toward the brow, curving outward, tips pointing down
        for i, off in enumerate(np.linspace(-0.85, 0.85, 7)):
            root = (cx + np.sin(off * 1.1) * R * 0.98, cy - np.cos(off * 1.1) * R * 0.98)  # fanned along the crown
            tip = (cx + off * R * 0.95, cy + 40 + 30 * (1 - abs(off)))
            ctrl = (cx + off * R * 1.15, cy - R * 0.25)
            parts.append(clump(root, ctrl, tip, 74 - 14 * abs(off)))
        for s_ in (-1, 1):  # side locks past the cheek
            parts.append(clump((cx + s_ * R * 0.8, cy - R * 0.55), (cx + s_ * R * 1.12, cy + 20), (cx + s_ * R * 0.86, cy + 190), 70))
        crown = [(cx + np.cos(a) * R, cy + np.sin(a) * R) for a in np.linspace(np.pi * 1.15, np.pi * 1.85, 50)]
        d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(170, 165, 175), width=2)
        if k == 1:
            d.polygon(crown, fill=(70, 60, 95))
            for p in parts:
                d.polygon(p, fill=(70, 60, 95))
            for p in parts[:7]:  # shade where a clump tucks under the next: the inner half of each
                n = len(p) // 2
                d.polygon(p[n // 3:n] + p[-n:-n // 3][::-1][:0] + [p[-n // 3]], fill=(42, 35, 62))
            d.arc([cx - R * 0.78, cy - R * 0.82, cx + R * 0.78, cy + R * 0.25], 205, 335, fill=(185, 175, 230), width=16)
        for p in parts:
            d.polygon(p, outline=INK)
    d.text((320, 660), 'lines: clumps from the crown, curving out, tips down', fill=INK, font=font(18, True), anchor='mm')
    d.text((940, 660), 'colour: flat, shadow where clumps tuck under, one shine band', fill=INK, font=font(18, True), anchor='mm')
    d.line([(320, 170 - 2), (320, 200)], fill=ACCENT, width=3)
    d.text((340, 160), 'gap between skull and hair = volume', fill=ACCENT, font=font(17, True))
    save(im, 'hair-clumps.png')


# ---------------------------------------------------------------- 8. webtoon panel flow
def webtoon():
    S = 0.5  # the strip is 800 px wide, drawn at half size
    im, d = canvas(1100, 2050, 'Webtoon strip (800 px wide, drawn at 1/2): pacing by gutter')
    x0, y = 80, 90
    Wd = int(800 * S)

    def panel(h, text, inset=0, border=True, fill=(225, 222, 232)):
        nonlocal y
        box = [x0 + inset, y, x0 + Wd - inset, y + h]
        if border:
            d.rectangle(box, fill=fill, outline=INK, width=3)
        else:
            d.rectangle(box, fill=fill)
        d.text((x0 + Wd + 30, y + h / 2), text, fill=INK, font=font(17), anchor='lm')
        y += h

    def gutter(h, text):
        nonlocal y
        d.line([(x0 + Wd + 10, y + 4), (x0 + Wd + 10, y + h - 4)], fill=ACCENT, width=3)
        d.text((x0 + Wd + 30, y + h / 2), text, fill=ACCENT, font=font(16), anchor='lm')
        y += h

    panel(int(520 * S), 'Establishing shot: wide, full width, where are we?', border=False, fill=(200, 215, 235))
    gutter(int(160 * S), 'normal gutter ~100-200 px')
    panel(int(380 * S), 'Medium shot: who talks; leave sky for balloons', inset=40)
    gutter(int(60 * S), 'small gutter: fast, same moment')
    panel(int(300 * S), 'Reaction close-up', inset=120)
    gutter(int(500 * S), 'BIG gutter (400+ px): time passes / suspense')
    sx = y
    d.rectangle([x0, y, x0 + Wd // 2 - 10, y + int(320 * S)], fill=(225, 222, 232), outline=INK, width=3)
    d.rectangle([x0 + Wd // 2 + 10, y, x0 + Wd, y + int(320 * S)], fill=(225, 222, 232), outline=INK, width=3)
    d.text((x0 + Wd + 30, y + 80), 'Side by side: sparingly, quick beats', fill=INK, font=font(17), anchor='lm')
    y += int(320 * S)
    gutter(int(160 * S), '')
    panel(int(900 * S), 'Tall impact panel: action, fall, reveal. No border = bigger', border=False, fill=(235, 205, 210))
    gutter(int(200 * S), '')
    panel(int(360 * S), 'Cliffhanger: last panel, a face or a line', inset=60)
    d.text((x0, y + 40), 'Rules: at most ~2 panels on a phone screen at once; read top to bottom only; balloons in reading order;', fill=INK, font=font(16))
    d.text((x0, y + 66), 'scene change >= 200 px of gutter; vary panel size for rhythm; draw at 2x (1600 px) and export at 800.', fill=INK, font=font(16))
    save(im, 'webtoon-panels.png')


# ---------------------------------------------------------------- 9. colour: hue shift
def palette():
    im, d = canvas(1300, 640, 'Shadow colours: shift the hue, do not just darken')
    rows = [('skin', '#F6D2B6', '#D99A92', '#B9707C', '#FFF1E2'), ('hair (dark)', '#4A3F66', '#2E2747', '#1D1830', '#8E86C8'),
            ('blue cloth', '#7C9BE0', '#5E6FB8', '#463F8C', '#CFE0FF'), ('white cloth', '#F7F5FA', '#C9C3DD', '#9F98BE', '#FFFFFF')]
    heads_ = ['base', 'shadow (multiply)', 'core / deep', 'highlight / rim']
    for j, h in enumerate(heads_):
        d.text((300 + j * 220, 90), h, fill=INK, font=font(17, True))
    for i, row in enumerate(rows):
        y = 130 + i * 110
        d.text((40, y + 35), row[0], fill=INK, font=font(19, True))
        for j, c in enumerate(row[1:]):
            d.rectangle([300 + j * 220, y, 480 + j * 220, y + 80], fill=tuple(int(c[k:k + 2], 16) for k in (1, 3, 5)), outline=INK)
            d.text((390 + j * 220, y + 92), c, fill=INK, font=font(14), anchor='mm')
    d.text((40, 590), 'Shadows go darker AND cooler/more saturated (towards purple or red); lights go warmer. Black and pure grey shadows look dirty.', fill=INK, font=font(16))
    save(im, 'shadow-colours.png')


if __name__ == '__main__':
    light_on_sphere()
    styles()
    pipeline()
    heads()
    bodies()
    line_weight()
    hair()
    webtoon()
    palette()
