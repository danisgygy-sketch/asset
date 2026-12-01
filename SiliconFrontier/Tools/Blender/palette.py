"""Shared palette atlas for every Silicon Frontier model: one 8x8 grid of 16px cells.
(name, hex, metallic, smoothness, emission)  -- palette follows the art direction brief."""
PAL = [
    # environment (brief)
    ("warm_white", "#F2F4F6", 0.0, 0.35, 0), ("slate_blue", "#DCE5EE", 0.0, 0.35, 0), ("deep_navy", "#25364B", 0.0, 0.40, 0), ("steel_gray", "#AAB7C6", 0.6, 0.55, 0),
    ("glass_cyan", "#75C8D5", 0.1, 0.88, 0.35), ("natural_green", "#76AD88", 0.0, 0.20, 0), ("concrete", "#C9D1D9", 0.0, 0.25, 0), ("concrete_dark", "#98A5B3", 0.0, 0.25, 0),
    # metals / dark
    ("metal_dark", "#3B4A5E", 0.7, 0.50, 0), ("metal_light", "#C9D3DE", 0.8, 0.60, 0), ("chrome", "#E6ECF2", 0.95, 0.80, 0), ("black", "#1B2432", 0.1, 0.45, 0),
    ("rubber", "#2B3340", 0.0, 0.20, 0), ("gold", "#D9B45A", 0.9, 0.70, 0), ("copper", "#C98A5A", 0.9, 0.55, 0), ("pcb_green", "#2F7D6B", 0.2, 0.55, 0),
    # ground
    ("asphalt", "#4B5A6B", 0.0, 0.15, 0), ("road_line", "#E9EEF3", 0.0, 0.20, 0), ("sidewalk", "#C3CEDA", 0.0, 0.25, 0), ("grass", "#8DBF8A", 0.0, 0.10, 0),
    ("grass_dark", "#6FA57C", 0.0, 0.10, 0), ("trunk", "#8C6A4F", 0.0, 0.15, 0), ("wood", "#B88B5B", 0.0, 0.30, 0), ("wood_dark", "#7C5A41", 0.0, 0.30, 0),
    # departments: engineering blue, research purple, manufacturing orange, finance green, marketing cyan
    ("dept_blue", "#5B8DEF", 0.0, 0.40, 0), ("dept_purple", "#A78BFA", 0.0, 0.40, 0), ("dept_orange", "#F2A15A", 0.0, 0.40, 0), ("dept_green", "#62C48C", 0.0, 0.40, 0),
    ("dept_cyan", "#42C6D5", 0.0, 0.40, 0), ("floor_blue", "#C9D8F7", 0.0, 0.30, 0), ("floor_purple", "#DDD5FA", 0.0, 0.30, 0), ("floor_orange", "#F7DDBF", 0.0, 0.30, 0),
    ("floor_cyan", "#CBEFF3", 0.0, 0.30, 0), ("floor_light", "#E8EDF2", 0.0, 0.30, 0), ("yellow", "#F0B45D", 0.0, 0.40, 0), ("red", "#E87979", 0.0, 0.40, 0),
    # people
    ("skin1", "#F1C9A5", 0.0, 0.30, 0), ("skin2", "#D9A47E", 0.0, 0.30, 0), ("skin3", "#A9714F", 0.0, 0.30, 0), ("hair_dark", "#2E2A2A", 0.0, 0.25, 0),
    ("hair_brown", "#5A3E2B", 0.0, 0.25, 0), ("hair_blond", "#D9B36B", 0.0, 0.25, 0), ("pants", "#3C4A63", 0.0, 0.25, 0), ("shoe", "#1F2733", 0.0, 0.25, 0),
    # emissive (screens and indicator lights only; never large glowing areas)
    ("screen_cyan", "#7BE0F0", 0.0, 0.80, 0.9), ("screen_blue", "#7AA8FF", 0.0, 0.80, 0.9), ("led_green", "#62C48C", 0.0, 0.60, 1.2), ("led_orange", "#F0B45D", 0.0, 0.60, 1.2),
    ("led_red", "#E87979", 0.0, 0.60, 1.2), ("window_warm", "#FFE7B0", 0.0, 0.60, 0.55), ("logo_cyan", "#42C6D5", 0.0, 0.60, 0.6), ("screen_dark", "#16202E", 0.0, 0.90, 0),
]
COLS = 8
ROWS = (len(PAL) + COLS - 1) // COLS
CELL = 16
IDX = {e[0]: i for i, e in enumerate(PAL)}

def uv(name):
    r, c = divmod(IDX[name], COLS)
    return ((c + .5) / COLS, 1.0 - (r + .5) / ROWS)

def write_textures(out_dir):
    from PIL import Image
    import os
    os.makedirs(out_dir, exist_ok=True)
    w, h = COLS * CELL, ROWS * CELL
    base, mask, emi = Image.new("RGBA", (w, h), (0, 0, 0, 255)), Image.new("RGBA", (w, h), (0, 0, 0, 255)), Image.new("RGBA", (w, h), (0, 0, 0, 255))
    for i, (n, hx, m, s, e) in enumerate(PAL):
        r, c = divmod(i, COLS); rgb = tuple(int(hx[j:j + 2], 16) for j in (1, 3, 5))
        for y in range(r * CELL, (r + 1) * CELL):
            for x in range(c * CELL, (c + 1) * CELL):
                base.putpixel((x, y), rgb + (255,)); mask.putpixel((x, y), (int(m * 255), 255, 0, int(s * 255)))
                emi.putpixel((x, y), tuple(min(255, int(v * e)) for v in rgb) + (255,) if e > 0 else (0, 0, 0, 255))
    base.save(os.path.join(out_dir, "SF_Atlas_BaseColor.png")); mask.save(os.path.join(out_dir, "SF_Atlas_Mask.png")); emi.save(os.path.join(out_dir, "SF_Atlas_Emission.png"))
