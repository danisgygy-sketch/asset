# Drawing: Muse vs Ibis Paint vs Clip Studio Paint

✅ = Muse already has it. ➕ = added in this round. ⏭ = not done yet (reason given).

| Feature | Ibis Paint | Clip Studio | Muse |
|---|---|---|---|
| Layers: add, delete, reorder, hide, opacity | yes | yes | ✅ |
| Layer thumbnails, drag to reorder | yes | yes | ✅ |
| Brushes (pen, pencil, marker, airbrush) + eraser | 2500+ | many + custom | ✅ 4 types |
| Size, opacity, stabilizer | yes | yes | ✅ |
| Stylus pressure | yes | yes | ✅ (width follows pressure) |
| Straight / circle ruler | yes | yes | ✅ |
| Colour palette + HSV picker | yes | yes | ✅ |
| Pinch zoom and pan | yes | yes | ✅ |
| Move / scale a layer | yes | yes | ✅ |
| Import an image for tracing | yes | yes | ✅ |
| Export PNG/JPEG, send to the Library | yes | yes | ✅ |
| Undo / redo, agent (MCP) control | undo only | undo only | ✅ |
| **Fill bucket** | yes | yes | ➕ fills the region on the current layer |
| **Eyedropper** | yes | yes | ➕ |
| **Layer blend modes** | yes | yes | ➕ multiply, screen, overlay |
| **Clipping mask** | yes | yes | ➕ |
| **Duplicate layer** | yes | yes | ➕ |
| **Merge down** | yes | yes | ➕ (flattens to a picture) |
| **Symmetry ruler** | yes | yes | ➕ left/right mirror |
| Lasso selection (move, scale, turn, flip, delete, cut to new layer) | yes | yes | ➕ strokes are cut at the lasso edge |
| Layer filters: hue, saturation, brightness, contrast, blur | yes | yes | ➕ |
| Rotate / flip layer | yes | yes | ➕ |
| Rotate view (two fingers) / flip view | yes | yes | ➕ |
| Gradient tool (linear, radial) | yes | yes | ➕ colour to transparent; clip the layer to limit it |
| Screentones | yes | yes | ⏭ niche (manga); import a tone PNG and clip it |
| Perspective rulers, 3D models, comic frames | partly | yes | ⏭ out of scope for v1 |
| Animation timeline (frame by frame) | yes | yes | ⏭ the video editor covers motion |
| Custom brush import | yes | yes | ⏭ .abr/.sut formats are proprietary and engine-specific |
| Time-lapse video | yes | yes | ➕ replayed from the strokes in paint order, MP4 to Movies/Muse |

## Round 2 (with Gemini's ranking as advice)

Gemini ranked these next: view rotate/flip, lasso, layer rotate/flip, filters, time-lapse, gradient. All six are done.
It advised skipping 3D models, frame-by-frame animation, custom brush import, comic frames and screentones for a small team. Those remain ⏭.

Limits from round 1, now fixed:
- The symmetry (mirror) half shows live while painting.
- A merged layer's picture is a hidden asset. It is kept in backups but not listed in the Library.
- Clipping masks and blend modes no longer force a full redraw. The cache keeps, as rasters:
  - what lies under the active layer's clip group;
  - the group's layers around the active layer;
  - runs of layers above: normal ones merged, each blended group on its own.

Known limits:
- A layer with filters or fills is redrawn in full on each new stroke.
- Each time-lapse frame renders the drawing from scratch.
- A lasso cuts strokes, not the picture placed on a layer.

## Batch 1 (v1.0 road): core design and brush system

Done:
- Poster layers: multi-select (long-press adds), Select all, Group/Ungroup without rasterising, multi-move/scale/turn, Duplicate/Delete of a selection.
- Align (left/center/right/top/middle/bottom, to the selection or the page), Distribute (3+), smart guides to the page and to other layers' edges and centres.
- Typography: import .ttf/.otf (stored as assets, so they reopen and travel in backups), 10 built-in faces, italic, underline, caps, letter spacing, outline, background box with rounded corners.
- Brush engine: stamp tips (round/soft/square/stamps), spacing, angle and follow-stroke, roundness, taper in/out, pressure → size/opacity, flow, scatter and jitter, textures.
- Library: 11 built-in presets, saved presets, favourites, stamps/textures/patterns (12 built-in plus images), pattern fills, .musebrush import/export, library in backups.

Not done yet: stroke-level dual brush and wet mixing; preview of imported fonts' italic in the picker; group naming in a layer list (Studio has no layer panel yet).

## Batch 2: layer organisation

- Layer folders (Ibis Paint style): create from layers, add/move in and out, open/close, hide, fade, lock, reorder as a block,
  duplicate, merge to one layer, ungroup (keeps the look), delete. Move mode has "Whole folder" for group transform (`drawing_transform_folder`).
- Layer lock (also inherited from a locked folder) blocks painting, fill, gradient, lasso, shapes, transform, clear, merge and delete;
  name, visibility and opacity stay editable so it can be unlocked.
- Alpha lock keeps paint inside what is already on the layer (`SRC_ATOP`); erasing still works.
- Still open: folder opacity is per layer, not rendered as one group (overlapping layers in a faded folder show through each other);
  folders inside folders; the live stroke preview does not clip to the alpha lock until the stroke lands.

## Batch 3: vector layers

- Vector layers (Ibis Paint style, Layers → + → Vector layer): every line is fitted to a Bézier path and stays editable —
  colour, width, opacity, brush and line type (solid, dashed, dotted) after drawing (`drawing_update_strokes`).
- Path tool (pen nib, on vector layers only): tap a line, drag its points or handles, add or delete points (`drawing_edit_path`).
- Vector eraser: the eraser on a vector layer cuts only the touched parts, leaving each remaining piece as its own editable line;
  "Whole lines" removes every line touched (`drawing_vector_erase`).
- Still open: fills and gradients on vector layers; joining two lines into one; the path tool edits one line at a time;
  the live eraser preview shows the eraser mark until the cut lands; the whole-lines eraser ignores mirror.

## Batch 4: colouring and drawing guides

- Bucket fill reads lines from this layer, all layers, or a chosen reference layer (lines and colour on separate layers);
  gap closing (4–32 px), tolerance and expand under soft edges are set from the fill bar. Dragging with the fill tool is a lasso fill.
- Perspective rulers: 1, 2 and 3 points with a horizon and draggable vanishing points; strokes snap to the guide nearest their direction.
- Symmetry: mirror left-right, top-bottom, four ways, radial ×4–16 and kaleidoscope (radial plus mirror), with a draggable centre.
- Still open: reference fills do not see colour laid by other reference fills; perspective grids are not saved with the drawing;
  the vector eraser in whole-lines mode ignores symmetry and lasso fills.
- Batch 5 closed those: reference fills see earlier reference fills (ordered by time, then id, so they never read each other
  in a circle); rulers and symmetry are saved with the drawing; the whole-lines eraser follows symmetry and removes lasso fills.

## Batch 5: reference window and pixel selections

- Reference window: up to 8 pictures in a floating window over the canvas. Drag it by its bar, pinch to zoom, tap to pick a
  colour. They are never layers and never exported.
- Select tool: magic wand (the touching area of similar colour) or colour range (every similar pixel), as new, add or subtract.
  Then invert, grow, shrink, feather; fill, clear, copy, cut to layer. While a selection is active, brushes, fills and gradients
  stay inside it. A lasso outline can be turned into a pixel selection ("Refine").
- Still open: a selection is not shown as marching ants (a tint instead); move and transform work on the cut-out layer, not
  on the selection in place; selections made on very large drawings are at most 2048 px on their longest side.


## B10: deeper Drawing Studio (target: three steps below Ibis Paint / Clip Studio)

Goal (the user's words): the studio must be able to produce professional pictures. So each item is judged by whether a working illustrator would miss it, and the output must leave the app intact (layers, print resolution).

Research (December 2026):
- Ibis Paint: official lecture index (ibispaint.com/lecture). About 80 filters in 9 groups, 27 blend modes, rulers (straight, circle, ellipse, radial, mirror, kaleidoscope, array), Liquify pen, vector layers, adjustment layers.
- Clip Studio: official function list (clipstudio.net/en/functional_list). 28 blend modes, correction and gradient-map layers, colour jitter and dual brush, liquify and mesh, special rulers (parallel, radial, concentric), focus and speed lines, plus 3D.

"Three steps below" means:
- **Keep:** the core of what an illustrator touches every day: blending, layer effects, a richer brush engine, liquify, more rulers, and comic line tools.
- **Leave out:** 3D, AI colouring, mesh/puppet warp, realistic paint mixing, the 80-filter catalogue and .abr import.

What Muse had before B10:
- **Brushes:** 4 brush engines plus a stamped brush (tip, spacing, angle, roundness, taper, pressure, flow, scatter, jitter, texture), smudge and mixer.
- **Fills:** reference fill, gap close, lasso fill, linear and radial gradient.
- **Layers:**
  - masks, clipping, alpha lock, folders, vector layers
  - 4 blend modes
  - brightness, contrast, saturation and hue
  - blur
  - curves, levels and gradient map
- **Aids:** rulers (straight, circle, perspective), symmetry and kaleidoscope.
- **Comics:** balloons and webtoon export.

| # | Item | Ibis | CSP | Muse after B10 |
|---|---|---|---|---|
| B10.1 | Blend modes | 27 | 28 | ✅ 4 → 17: + darken, lighten, colour dodge/burn, add, soft/hard light, difference, exclusion, hue, saturation, colour, luminosity. Drawing and design layers. |
| B10.2 | Layer effects (non-destructive) | filters + adjustment layers | correction layers + filters | ✅ Effect stack per drawing layer: blur, glow, sharpen, noise, pixelate, posterize, invert, chromatic aberration, motion blur, outline, drop shadow |
| B10.3 | Brush engine | start/end opacity, angle | colour jitter, dual brush | ✅ + hue, saturation and brightness jitter per stamp; taper fades opacity as well as size; new presets that use them |
| B10.4 | Liquify | Liquify pen | Liquify tool | ✅ Liquify brushes: push, pinch, bloat, twirl (9 presets in a Liquify category) |
| B10.5 | Rulers | radial, ellipse, array | parallel, radial, concentric | ✅ + radial (focus) and ellipse rulers (the short-axis handle sets the squash); straight already works as parallel and circle as concentric |
| B10.6 | Focus / speed lines | Radial Line, Speed Line filters | Focus lines, Speed lines tools | ✅ `drawing_action_lines`: focus or speed lines as tapered strokes (centre from a focus ruler, count, clear space, scatter, width, seed) |
| B10.7 | Professional output | PSD export, print sizes | PSD export, resolution (dpi) | ✅ `projects_export format=psd` (each layer with its name, opacity, blend and visibility, plus the flattened picture, checked with psd-tools); `dpi` written into PNG/JPEG/PSD, 300 by default on the print presets (A5/A4/A3/Letter/business card, already there) |

⏭ Left out, with reasons:
- 3D figures (CSP's whole 3D stack).
- Mesh and puppet warp.
- Realistic colour mixing.
- AI colourise and background removal.
- Photoshop .abr and .grd import (proprietary formats).
- The long tail of style filters (bevel, emboss, stained glass, QR code...).
- PSD import, and PSD folders / masks / live effects (they come out flattened into each layer); CMYK.

## B11: complete manhwa toolkit, and a professional Creative Studio

Goal (the user's words): make the manhwa tools complete ("lengkap full"), and deepen Creative Studio so its videos, edits
and posters are on a par with professional work.

Research (December 2026): what Clip Studio EX, ibis Paint, MediBang and the webtoon platforms' own creator guides offer
for comics, and what CapCut / VN / Canva Pro offer for video and posters. What Muse already had:
- **Comics:** webtoon canvases, balloons in 8 shapes with tails, bare SFX text with an outline, action lines, slice
  export, PSD.
- **Video:** 13 transitions, bézier keyframes, masks, chroma key, speed ramps, picture-in-picture, audio lanes and ducking.
- **Posters:** templates, print presets with bleed, gradients on shapes, text outline/background, appearance effects.

| # | Item | Pros have | Muse after B11 |
|---|---|---|---|
| B11.1 | Comic panels | CSP frame borders and frame cutting, ibis frame divider | ✅ Panel borders on a layer (layout r×c with gutter and margin, webtoon stack), divide a panel along any line, each layer can be clipped to a panel |
| B11.2 | Screentone | CSP tone layers, ibis screentone | ✅ Halftone dots and line tone as non-destructive layer effects (size = amount) |
| B11.3 | SFX and balloon styling | CSP text tools, warped text | ✅ Balloons and SFX turn (rotation); wavy balloon for a shaky voice |
| B11.4 | Webtoon reading preview | platform previews | ✅ Scroll the episode at phone width, as readers will |
| B11.5 | Series and episodes | CSP story management | ✅ Drawings carry a series name and episode number; Home groups them |
| B11.6 | Upload-ready webtoon export | platform limits (800 px wide, JPEG/PNG parts) | ✅ Slices as JPEG too |
| B11.7 | Captions | CapCut / VN captions, SRT | ✅ A caption track with one style (font, size, colours, box, position); SRT import and export |
| B11.8 | Animated titles | typewriter / word-by-word reveals | ✅ Text overlays reveal by letter or word |
| B11.9 | Colour looks | filters and LUTs | ✅ 10 film looks (warm, cool, vintage, noir, teal & orange, ...) with strength, on clips and images, in preview and export |
| B11.10 | Curved and gradient text | Canva curved text | ✅ Text on an arc, and gradient-filled text |
| B11.11 | Print-ready poster | Canva PDF print | ✅ PDF export at the chosen dpi |
| B11.12 | Export quality | resolution / fps / bitrate | ✅ Export at 720p, 1080p or 4K, with standard or high quality |
| B11.13 | Freeze frame | CapCut freeze | ✅ Hold a clip's frame as a still for a chosen time |
| B11.14 | One-tap text styles | Canva text effects | ✅ Neon, outline, shadow, retro, label and more as presets |
| B11.15 | Beat edits (JJ) | CapCut Beat / auto beat, AM beat markers | ✅ Deepens markers: "Find beats" marks a song's (or clip's) beats, every 1/2/4 |
| B11.16 | Cut on the beat | CapCut split on beat, slideshow to beat | ✅ Deepens split and trim: split a clip at every marker; "end on beat" / "Fit to beats" for every clip |
| B11.17 | Camera keyframes on clips | Alight Motion keyframes on any layer | ✅ Deepens keyframes: main-track clips take the same bézier keys (move, zoom, turn, dim, flash) |
| B11.18 | Camera moves and beat hits | CapCut zoom/shake/flash effects | ✅ Deepens presets: zoom in/out, pan, spin in; pulse, shake and flash once or on every beat |

⏭ Left out, with reasons:
- AI auto-captions and AI colouring: they need a speech or vision model on the phone or a server.
- 3D, and multi-page print manga books (one canvas is one page; the series groups pages or episodes).
- Reverse playback: Media3 cannot decode backwards cheaply.
- .cube LUT import: the looks are built in. Import is a follow-up if people ask.
- Optical-flow slow motion, stabilisation and velocity motion blur: GPU-heavy; the speed curves (montage, hero, bullet, flash in/out) cover velocity edits.
