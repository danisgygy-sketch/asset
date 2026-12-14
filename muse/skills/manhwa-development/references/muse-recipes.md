# Muse tool recipes (exact calls)

Coordinates are canvas pixels, origin top-left. Examples assume a 1600×2000 canvas and light from the top-left.

## Set up the layer stack

```json
{"tool": "drawing_create_document", "args": {"name": "Character", "width": 1600, "height": 2000}}
```
Then one `projects_batch` (ids come back in each result; add layers bottom to top):
```json
{"projectId": "P", "ops": [
  {"tool": "drawing_update_layer", "args": {"layerId": "L1", "name": "Sketch", "opacity": 0.35}},
  {"tool": "drawing_add_layer", "args": {"name": "Shadow"}},
  {"tool": "drawing_add_layer", "args": {"name": "Light"}},
  {"tool": "drawing_add_layer", "args": {"name": "Lines"}}
]}
```
`drawing_auto_flat` later creates `Flats` right under `Lines`. Move Shadow and Light above it with
`drawing_reorder_layer`, then set them: Shadow `blend: multiply, clip: true`; Light `blend: screen` (or `add`),
`clip: true`. A clipped layer clips to the nearest non-clipped layer below it, which must be Flats.

## Construction without coordinates

The line of action comes first: one C or S curve from the top of the head to the feet. The figure is as tall as
the line, so its length sets the size; `bend` sets how much the body bends (0.1 gentle, 0.25 strong action).
An S needs two moves: `[{"to": "52%,50%", "bend": 0.1}, {"to": "47%,94%", "bend": -0.1}]`.
Without `lineOfAction`, `framing` and `box` place a stiffer figure (fine for a calm portrait).

```json
{"tool": "projects_watch", "args": {"projectId": "P"}}
{"tool": "drawing_construct", "args": {"projectId": "P", "pose": "contrapposto", "view": "three_quarter_left", "build": "female", "heads": 7.5,
  "lineOfAction": {"from": "50%,6%", "moves": [{"to": "48%,94%", "bend": -0.12}]}}}
{"tool": "drawing_measure", "args": {"projectId": "P", "from": "shoulder_left", "to": "shoulder_right"}}
```
The result lists every landmark. Draw over it by name (left = the viewer's left):
```json
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "points": ["ear_left", "jaw_left", ["chin", 0.7], "jaw_right", "ear_right"], "smooth": true, "autoWeight": true, "size": 5}}
{"tool": "drawing_create_shape", "args": {"layerId": "LN", "shape": "ellipse", "at": "eye_left@0,4", "width": 46, "height": 60, "fill": true, "color": "#FF2A2230"}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "points": ["shoulder_left@-10,0", "elbow_left@-14,0", "wrist_left@-8,0"], "smooth": true, "autoWeight": true}}
{"tool": "drawing_fill", "args": {"layerId": "FL", "at": "chest", "reference": "LINES", "color": "#FFE9D4C4"}}
{"tool": "drawing_landmarks", "args": {"set": {"sword_tip": "hand_right@260,-180"}}}
```
Ink a body the way the guide teaches (worked example: a standing woman, weight on the viewer's left leg).
The weight side is squashed: its contour bumps in at the waist and out at the hip, in two strokes that overlap.
The other side is stretched: one long calm line. A hand resting on the hip goes on the hip's contour (move it off
the guide's hand point if needed), and the body's line stops behind it and starts again under it:
```json
{"tool": "drawing_construct", "args": {"projectId": "P", "pose": "contrapposto", "build": "female", "prefix": "a", "shoulderTilt": -7, "hipTilt": 10,
  "chestTurn": -12, "hipTurn": 8, "lineOfAction": {"from": "50%,6%", "moves": [{"to": "53%,47%", "bend": 0.08}, {"to": "47%,95%", "bend": -0.07}]}}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "smooth": true, "autoWeight": true, "size": 5, "points": ["a.shoulder_left~a.chest:0.25@0.01h,0.25h", "a.chest@-0.47h,0.34h", "a.waist@-0.41h,-0.02h"]}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "smooth": true, "autoWeight": true, "size": 5.5, "points": ["a.waist@-0.43h,-0.08h", "a.hip_left@-0.16h,-0.14h", "a.hip_left@-0.20h,0.22h", "a.hip_left~a.knee_left:0.45@-0.16h,0", "a.knee_left@-0.14h,-0.05h"]}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "smooth": true, "autoWeight": true, "size": 5.5, "points": ["a.shoulder_right~a.elbow_right:0.25@-0.12h,0.07h", "a.chest@0.49h,0.22h", "a.waist@0.38h,0.05h", "a.hip_right@0.03h,-0.38h"]}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "smooth": true, "autoWeight": true, "size": 4.5, "points": ["a.pelvis@-0.02h,0.47h", "a.pelvis~a.knee_left:0.45@0.03h,0", "a.knee_left@0.11h,-0.02h"]}}
```
Outer calf bulges higher than the inner one; a thin cross-contour across each thigh and the belly shows the turn.
Offsets are in heads (`h`), so the same calls fit any size. The whole drawing, call by call, is in
`examples/anime-woman-standing.jsonl` (replace PROJECT, LINES and CONSTRUCTION with your ids).
The pen, one stroke at a time, no coordinates. A jaw from the left ear to the chin, then a lock of hair:
```json
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "size": 5, "autoWeight": true, "pen": {"from": "ear_left",
  "moves": [{"dir": "down", "len": "0.22h", "bend": -0.08}, {"to": "chin", "bend": -0.12, "pressure": 0.6}]}}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "size": 3, "autoWeight": true, "pen": {"from": "hairline@-30,-20",
  "moves": [{"dir": "down_left", "len": "0.2h", "bend": 0.2}, {"turn": -40, "len": "0.15h", "bend": 0.15, "pressure": 0.2}]}}}
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "pen": {"from": "pen", "moves": [{"turn": 150, "len": "0.12h", "bend": -0.2}]}}}
```
Two characters: give the second `"prefix": "b"`, `"place": "right"`; its points are `b.chin`, `b.hand_left`, ...
Hide the Construction layer when the ink is done.

## Construction by hand (Sketch layer)

```json
{"tool": "drawing_create_shape", "args": {"layerId": "SK", "shape": "ellipse", "x": 600, "y": 200, "width": 400, "height": 400, "color": "#6FA8DC", "size": 3}}
```
Eye line at half the head height (top of skull → chin). The chin sits about 1.35 skull-circle diameters below the
skull top. Head unit = top of skull → chin; a 7.5-head figure on 2000 px is about 250 px per head.

## Ink a line (Lines layer)

A few points are enough: the curve is smoothed through them, and the weight tapers and swells.
```json
{"tool": "drawing_draw_stroke", "args": {"layerId": "LN", "points": [[640,560],[660,700],[720,820],[800,860]],
 "smooth": true, "autoWeight": true, "size": 6, "color": "#FF2A2230"}}
```
Use a dark warm or cool colour (#2A2230), not pure black, for softer manhwa lines. Send 20–80 strokes per
`projects_batch`.

## Flats

```json
{"tool": "drawing_auto_flat", "args": {"projectId": "P", "lineLayerId": "LN", "gap": 3}}
```
It returns `areas: [{strokeId, color, seed:[x,y], area, box:[l,t,r,b]}]`, biggest first. Match each area to a part
by its box (the face box sits under the hair box, and so on). To recolour one area, add a fill with the right
colour at its seed on the Flats layer with `reference` = the Lines layer id. Or pass `colors` to `drawing_auto_flat`
up front if you know the order. Irises and pupils:
```json
{"tool": "drawing_create_shape", "args": {"layerId": "FL", "shape": "ellipse", "x": 700, "y": 700, "width": 60, "height": 80, "fill": true, "color": "#5B4A9A"}}
```

## Shade a form

```json
{"tool": "drawing_select", "args": {"projectId": "P", "wand": [[800,760]], "reference": "layer", "layerId": "FL", "tolerance": 8}}
{"tool": "drawing_shade", "args": {"projectId": "P", "layerId": "SH", "selection": "SEL", "light": "top_left", "depth": 40, "soft": 8, "color": "#FFC99AA0"}}
```
- `depth`: how far the shadow reaches into the form. Use about 10–20% of the form's width for a face, more for
  round things, less for flat cloth.
- Rim light: the same selection with `"highlight": true, "color": "#FFFFE6C8", "depth": 8` on the Light layer.
- Select several areas of one material at once with several wand points, e.g. both arms and the neck.
- Hand-placed shadow (fringe on the forehead, neck under the chin): `drawing_fill` with a smooth `lasso`
  (5–8 points) on the Shadow layer.

## Look closely

```json
{"tool": "projects_render_preview", "args": {"projectId": "P", "region": [560, 560, 480, 360], "maxSize": 1024, "grid": 50}}
{"tool": "drawing_inspect", "args": {"projectId": "P", "points": [[700,720],[900,720]]}}
{"tool": "drawing_inspect", "args": {"projectId": "P", "layerId": "LN"}}
```
The grid labels are canvas coordinates. `drawing_inspect` returns exact colours and a layer's bounding box (to
check symmetry and that a part is where you think).

## Fix without redrawing

- Move or resize a part: `drawing_selection` with a `lasso` around it, then `dx`, `dy`, `scale`, `rotation`.
  For example, move the right eye 5 px left with `dx: -5`.
- Pixel selections (from `drawing_select`) work the same way for painted layers.
- Undo your last call: `projects_undo_last_agent_transaction`. A whole batch counts as one call.

## Webtoon episode

`drawing_create_document` with width 1600 and the episode height (for example 1600×12000). Then
`drawing_panels` (`action: layout`, `rows`, `cols: 1`, `gutter`), `drawing_add_balloon` for dialogue, and
`drawing_update_layer` `inPanel` to cut art to a panel. Export slices for upload with `projects_export`.
