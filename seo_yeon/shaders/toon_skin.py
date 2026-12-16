"""Skin and face-feature materials (warm pink shadow, soft terminator, faint rim)."""
from .toon_core import toon

SKIN = (0.93, 0.74, 0.64)          # linear-ish fair skin


def skin():
    return toon("M_SeoYeon_Skin", SKIN, shade=(0.93, 0.70, 0.72), band=(0.95, 0.62, 0.58), threshold=0.40, soft=0.035,
                rim=(1.0, 0.9, 0.85), rim_strength=0.15)


def face_decal(name, image):
    """Painted eye/blush decal: unshaded-ish (high shade value) so eyes stay readable in shadow."""
    return toon(name, (1, 1, 1), shade=(0.82, 0.78, 0.85), image=image, alpha=True, threshold=0.2, band=(1, 1, 1),
                rim_strength=0.0)


def flat(name, color, shade=(0.75, 0.7, 0.8)):
    return toon(name, color, shade=shade, band=(1, 1, 1), rim_strength=0.0)
