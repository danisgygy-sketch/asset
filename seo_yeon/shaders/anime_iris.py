"""Iris material: the painted gradient must survive toon lighting, so the shadow tint is mild and lilac
(keeps amber from going muddy); colour detail lives in the iris texture, depth comes from the concave mesh."""
from .toon_core import toon


def iris(image):
    return toon("M_SeoYeon_Iris", (1, 1, 1), shade=(0.86, 0.84, 0.92), image=image, threshold=0.15, band=(1, 1, 1),
                rim_strength=0.0)
