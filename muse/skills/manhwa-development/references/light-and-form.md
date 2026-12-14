# Light and form: why a drawing looks flat, and how to fix it

Look at: `../images/light-on-sphere.png`, `../images/cel-vs-soft.png`. Watch: Proko's "Shading Light and Form –
Basics" and "Practical Guide to Realistic Shading" (links in `sources.md`).

## The one idea
Every object is a simple form: a sphere (head, cheeks, shoulders), a cylinder (neck, arms, legs, hair locks), or a
box (torso, jaw plane). Planes facing the light are bright, planes turning away get darker, and planes facing away
are in shadow. **Shading is a map of which way each surface faces.** That is why a flat fill with random dark
patches looks wrong, and a band that follows the outline on the far side looks round.

## The zones on a lit form (one light)
1. **Highlight**: a small, hard reflection of the light.
2. **Light**: the planes facing the light, the brightest values.
3. **Halftone**: planes turning away, darkening gradually.
4. **Terminator and core shadow**: where the surface turns past the light. This is the darkest part of the form
   itself.
5. **Reflected light**: light bounced from the floor or nearby objects. It lifts the shadow near the far edge, but
   it is *always darker than any halftone*.
6. **Cast shadow**: the shape of the form blocking the light, thrown onto another surface.
7. **Occlusion**: the darkest touch, where two forms meet (chin and neck, arm and body, hair and skin).

Rule: every value on the shadow side is darker than every value on the light side. Most "muddy" pictures break it.

## What anime and manhwa keep
- **Cel (anime)**: base + one hard-edged shadow (zone 4 used as the edge) + a hard highlight, sometimes a second,
  darker shadow in occlusions.
- **Soft (manhwa)**: the same, plus a soft shadow edge (blur 6–12 px at a 1600 px canvas), a deeper core next to
  the edge, a warm rim or bounce light on the far edge, glossy highlights, and often backlight: a bright rim along
  the silhouette.

## Cast shadows to add by hand (form shadows come from `drawing_shade`)
- The fringe on the forehead, following the fringe's zigzag.
- Under the chin onto the neck: a wide shape, darkest right under the jaw.
- Small shadows under the nose and under the lower lip; a thin one under the upper lid onto the eye.
- Under the collar, under the bust, where arms meet the body, inside sleeves.
- Folds: each fold is a small cylinder. Its shadow is on the far side, and its cast shadow falls below it.

## Choosing the light
Default: a key light from the top-left, slightly in front. For drama, light from behind: the character sits mostly
in shadow with a bright rim (`drawing_shade highlight: true`, large `depth`). Keep **one** light direction for the
whole picture or panel.
