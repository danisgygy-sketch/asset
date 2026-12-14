# Webtoon panels (vertical scroll)

Look at: `../images/webtoon-panels.png`. Watch: Walter Ostlie's webtoon panel videos and the CLIP STUDIO webtoon
series (links in `sources.md`).

- **Size**: the WEBTOON upload width is 800 px; draw at 1600 px and export at 800. Uploads are cut into tall
  slices; Muse exports them with `projects_export` (JPEG slices).
- **One reading direction**: top to bottom. Panels mostly run full width. Use side-by-side panels sparingly, for
  quick beats.
- **Gutter = time**: 100–200 px between panels in a scene, 400+ px for time passing or suspense. A scene change
  needs at least 200 px, per the WEBTOON creator handbook. Small gutters read as fast.
- **At most about 2 panels on a phone screen** at once. Leave sky in each panel for balloons.
- **Rhythm**: establishing shot (wide) → medium shot (who talks) → close-up (reaction) → … Vary size and shape.
  Save tall, borderless panels for impact (action, falls, reveals).
- **Balloons**: in reading order, top to bottom and left to right. Keep each to 1–2 short lines. Point tails at
  the speaker's mouth.
- **Episode end**: a cliffhanger panel, such as a face, a line of dialogue or a reveal.

## In Muse
1. `drawing_create_document` 1600 × (episode length, for example 12000).
2. `drawing_panels` with `action: layout`, `cols: 1` and your rows; adjust single panels with `update`.
3. Draw each panel's art on its own layer with `inPanel` set (`drawing_update_layer`) so it is cut to the panel.
4. `drawing_add_balloon` for dialogue and narration.
5. Preview the whole strip at `maxSize: 1024`, and each panel with `region`.
