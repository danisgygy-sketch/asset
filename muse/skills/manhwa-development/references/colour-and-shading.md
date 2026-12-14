# Colour and shading

Look at: `../images/shadow-colours.png`, `../images/pipeline.png`, `../images/cel-vs-soft.png`.

## Layer stack (bottom to top)
`Background` → `Flats` → `Shadow` (multiply, clipped) → `Shadow 2 / occlusion` (multiply, clipped) → `Light`
(screen or add, clipped) → `Lines` → `Eye shine and effects`. Clipped layers clip to Flats, so nothing spills
outside the character.

## Picking colours
- **4–6 base colours per character**: skin, hair, eyes, 2–3 for clothes. Muted bases look more professional than
  fully saturated ones; save saturation for the eyes and accents.
- **Shadow colour** on a multiply layer: a single tinted colour (lavender #C9B6E0, rose #E7B4B0) multiplies every
  base into a hue-shifted shadow. Skin shadows lean red or purple, never grey.
- Shadows get darker **and** cooler or more saturated; lights get warmer. Warm light makes cool shadows, and the
  other way round.
- Avoid pure black and pure grey shadows. They look dirty.
- Use a darker multiply (core/occlusion) only in tight spots: between hair clumps, under the chin, at the eye
  corners, in fabric folds.

## Recipes
- **Cel**: `drawing_shade soft: 0` per material, plus hard highlights (filled shapes). Done.
- **Soft manhwa**: `drawing_shade soft: 8–12`, then a second shade with half the depth and a darker colour for the
  core. Add a rim with `highlight: true` in a warm light colour on the Light layer, and finish with a faint
  `drawing_gradient` (warm from the light side) over everything.
- **Backlight / dramatic**: make the shadow `depth` large (most of the form in shadow) and the rim bright and thin.
  Darken the background near the character's edges.
- **Glow**: duplicate the Light layer, blur it (`drawing_update_layer blur: 12`) and set it to add.
- **Eyes**: iris gradient from dark at the top to light at the bottom (`drawing_gradient` within an eye selection),
  then the pupil, then 1–2 white highlights on top of the lines.
- **Hair**: shadow under clumps (multiply), a shine band (a smooth lasso fill in a light, saturated tint on the
  Light layer), and rim light on the far edge.

## Common mistakes
- Shadows on random sides: choose one light and shade every part from it.
- Shading every area the same depth: big round forms (head, thigh) get deep shadows; flat ones (forehead, chest)
  get thin ones.
- Grey multiply colour: shading turns muddy. Tint it.
- Too many tones: two (cel) or three (soft) per material is plenty.
