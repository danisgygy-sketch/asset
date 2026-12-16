"""Highlight discs: constant white (stylised, light-independent; anime highlights are a design element, not a
physically placed reflection). Geometry only, never also painted into the iris texture."""
from .toon_core import toon


def highlight():
    return toon("M_SeoYeon_EyeHighlight", (1, 1, 1), shade=(1, 1, 1), threshold=0.0, band=(1, 1, 1),
                rim_strength=0.0)
