# Muse data model (format version 1)

The source of truth is `android/core/src/main/kotlin/app/muse/core/Model.kt` and `Stores.kt`.
This page explains that code and the rules around it. It does not replace it.

## Storage on the device

```
<app files dir>/
  projects/<projectId>.json     one file per project, written atomically (temp file, then rename)
  assets/index.json             the Asset Library index (list of Asset records)
  assets/<assetId>.<png|jpg|webp|mp4|…|ttf|otf>
  library.json                  saved brush presets, favourites and imported materials (built-ins are not stored)
```

Exports go to `Pictures/Muse/` through MediaStore (Android 10+) and to the app's own Pictures folder on older versions.
Projects never embed image bytes; they point at assets by ID (architecture review R10).

## Common rules

- IDs are short random strings made by the app. Agents never choose IDs.
- Colors are `#AARRGGBB` strings. Tools also accept `#RRGGBB` and store it as opaque.
- Coordinates are canvas pixels with the origin at the top left. Allowed values are ±100000.
- Every project file has `formatVersion`. A file with a newer version than the app knows is not loaded. It is listed as unreadable and left untouched, so an older app never overwrites newer data.
- JSON uses `"kind"` to say which subtype an object is (`drawing`/`design`, `text`/`shape`/`image`). Unknown fields are ignored on load.

## Project (shared fields)

| Field | Type | Notes |
|---|---|---|
| kind | `drawing` \| `design` | |
| id, name | string | name 1–100 chars |
| width, height | int | 16–8192 |
| background | color | `#00000000` gives a transparent canvas |
| formatVersion | int | currently 1 |

## Drawing project

`layers: DrawingLayer[]` is ordered bottom to top, holds 1–100 layers, and always has at least one.

DrawingLayer: `id, name, visible, opacity (0–1), strokes: Stroke[], image: PlacedImage?`

- `image` is an imported picture drawn under the strokes, for example for tracing. The eraser erases it too, but only on its own layer.
- Stroke: `id, points, color, size, opacity, erase, brush, at, spec`.
  - `spec` (BrushSpec, optional) makes the stroke a custom brush drawn as stamps: `tip` (round/soft/square or a stamp material id), `spacing`, `angle`, `followStroke`, `roundness`, `taperStart`, `taperEnd`, `pressureSize`, `pressureOpacity`, `flow`, `scatter`, `sizeJitter`, `angleJitter`, `texture` (material id), `textureScale`. On a `fill` stroke, `texture` is the fill pattern.
  - `points` is a flat list `x0, y0, p0, x1, y1, p1, …`, where `p` is pressure from 0 to 1.
  - At most 10,000 points per stroke and 20,000 strokes per layer.
- Drawings are stored as vectors, not pixels (ADR-003, Proposed). That makes undo and agent edits cheap and exact.
  - The cost: very heavy paintings grow large. Rasterizing a layer is the planned escape hatch.

## Design project

`layers: DesignLayer[]` is ordered bottom to top, holds up to 100 layers, and may be empty.

Every design layer has `id, name, visible, opacity, x, y, width, height, rotation, blend, group`. Layers that share a `group` id select, move, align and copy together; the members of a group stay next to each other in the stack. `x, y` is the top-left corner, and rotation is in degrees around the center.

| kind | extra fields |
|---|---|
| text | `text` (≤2000 chars), `fontSize`, `color`, `bold`, `align` (start/center/end), `font` (sans/serif/mono/condensed/light/medium/black/cursive/casual/smallcaps), `fontAsset` (an imported font asset; overrides `font`), `lineSpacing` (0.5–3), `shadow`, `italic`, `underline`, `caps`, `letterSpacing` (em), `outlineColor`, `outlineWidth`, `background` (box colour or null), `backgroundRadius`. Height follows the text: lines × fontSize × 1.3 × lineSpacing |
| shape | `shape` (rect/ellipse), `fill`, `cornerRadius`, `strokeColor`, `strokeWidth`, `gradient` (end color or null), `gradientAngle` (degrees, 90 = top to bottom) |
| image | `assetId`, `crop` ([left, top, right, bottom] fractions cut away, or null) |

New fields always get defaults, so files from older builds still load without a version bump.

## Video project

The kind is `video`. Shared fields come first, then `fps` (24/25/30/60). Video width and height must be even numbers.

- `clips: VideoClip[]` is the main track. The clips play one after another, each fitted into the frame on the `background` color.
  - VideoClip: `id, assetId, trimStartMs, trimEndMs, volume (0–2)`.
  - For a still image, `trimStartMs` is 0 and `trimEndMs` is how long it shows.
  - Clip length is `trimEndMs - trimStartMs`, at least 100 ms. The whole video is at most 10 minutes.
- `layers: DesignLayer[]` are overlays: the same text, shape and image layers as a design.
  - `timing: {layerId: {startMs, endMs}}` says when each overlay is visible. A layer with no timing entry shows for the whole video.
  - Clips have `adjust` (see below) and `transition`: `cut`, or `fade`, a 400 ms dip through black from the previous clip.
  - `keyframes: {layerId: [{atMs, dx, dy, scale, rotation, opacity, easing}]}` animates an overlay. `atMs` counts from when the overlay appears. The values are relative to the layer (offset, size multiplier around the centre, added degrees, opacity multiplier), so moving the layer keeps its animation. Between keys the values ease (`linear`, `ease_in`, `ease_out`, `ease_in_out`); outside them they hold. Missing in older files means no animation.
- `audio: AudioClip[]` holds up to 20 clips.
  - AudioClip: `id, assetId, startMs` (timeline position)`, trimStartMs, trimEndMs, volume`.
  - When added, music is trimmed to end with the video by default.

A clip refers to its media by asset ID, so the same file can be used several times without copying it.
Export uses Media3 Transformer and produces H.264 + AAC MP4, saved to `Movies/Muse/`:

- The main track and each audio clip become separate sequences, which are mixed together.
- Overlays are drawn per frame through an `OverlayEffect`.

## Asset

`id, name, mimeType, fileName, width, height, sizeBytes, sourceProjectId?, createdAt, durationMs?` (durationMs is for video and audio)

`type` is derived from the MIME type (`image`, later `video` and `audio`). `sourceProjectId` links an artwork back to the drawing it was published from.

## History (not persisted)

Each change made through `Muse.call` keeps the project before and after, tagged with an actor: `user` or `agent:<session>`.

- Undo and redo work per project, with up to 300 steps in memory.
- "Undo last AI change" reverts the agent's newest change. It refuses if the project changed after that change.
- History resets when the app restarts. Persisting it is a later phase.

## Migrations

When the format changes:

1. Bump `FORMAT_VERSION`.
2. Add a step in `ProjectStore.loadAll` that upgrades older files when they are read.
3. Add a test with a saved v(N-1) file.

## Effects (Phase 3)

- `adjust: {brightness, contrast, saturation}` on image layers and video clips. Each value is -1..1, with 0 meaning unchanged and saturation -1 meaning grey. A missing value means no adjustment. The preview and the export use the same color matrix (`core/Effects.kt`).
- `blend` on every design layer: `normal` (the default), `multiply`, `screen` or `overlay`. It applies in design projects only. Video overlays always draw normally, because the export composites them over the video as one picture.
- Strokes have `brush`: `round` (the default), `pencil`, `marker` or `airbrush`. Eraser strokes are always round.

## Brush library (Batch 1)

`library.json`: `presets: BrushPreset[]` (`id, name, brush, size, opacity, spec`), `materials: Material[]` (`id, name, kind` = stamp/texture/pattern; the id is an image asset id) and `favorites: string[]`. Built-in presets and `builtin:*` materials live in code. Backups carry `library.json`; restoring merges it. A `.musebrush` file (`format: "muse-brushes"`, `version: 1`) holds presets plus the images of the materials they use, base64; importing gives them new ids and stores the images as hidden assets.

Built-in brushes (`BrushCatalog.kt`, about 230) carry a `category` (Sketch, Ink, Marker, Paint, Watercolor, Airbrush, Dry media, Lettering, Texture, Nature, Effects, Deco, Blend; saved presets have none and list as "Mine"). Built-in palettes come from the bundled `palettes.json` (format in `docs/specs/palette-json.md`; `builtin:<category>/<palette>` ids, read-only, "Copy to Mine" to edit). `palettes.json` in app storage keeps the user's palettes ("My Palette", id `my-palette`, is always listed first), the colour history and the active id.

**Asset sources and licences.** Every built-in brush, stamp, texture, pattern and palette is made by Muse itself: brushes are `BrushSpec` settings, the `builtin:*` materials are drawn in code (`Renderer.builtinMask`) and the palettes come from the project's own palette generator. Third-party files (fonts, textures, stickers) are listed with their source and licence in `docs/assets.md`.

## Video composition, speed and folders (Batch 2)

All new fields have defaults, so older files load unchanged (no format bump).

- `VideoClip` adds `speed` (0.1–10), `ramp` (`[{at 0–1, speed}]`, 2–20 points; replaces `speed`), `keepPitch`,
  and a placement inside the frame: `x`, `y` (px from centre), `scale`, `rotation` (° clockwise), `crop` ([l, t, r, b] fractions), `fit` (`fit`|`fill`).
  `lengthMs` is the played length: the source part is stepped every 50 ms at the curve's speed (`Speed.kt`, the same steps Media3 is given).
- `VideoLayer` (`kind: "video"`): picture-in-picture on its own track — `assetId`, trims, `volume`, speed fields, `crop`, `fit`.
  Its `timing` end is always start + played length. At most 4 per project. In export each becomes its own Media3 sequence
  (topmost first, gaps around its window) placed by `VideoCompositorSettings` with the layer's keyframed box and opacity.
- `DrawingProject.folders: [LayerFolder{id, name, visible, opacity, locked, collapsed}]`; `DrawingLayer` adds `folder`, `locked`, `alphaLock`.
  A folder's layers sit together in the stack; a folder with no layers is dropped. A folder's visibility and opacity multiply into its layers when drawn.
- `Stroke.alphaLock`: painted only where the layer already had paint (set from the layer's alpha lock when the stroke is made; erasing ignores it).

## Transitions, keyframe curves, effect stacks and vector layers (Batch 3)

All new fields have defaults, so older files load unchanged (no format bump).

- `VideoClip.transition`: `cut`, `fade` (dip to black, no overlap), or an overlap kind — `dissolve`, `wipe_*`, `push_*`, `slide_*`, `zoom`.
  `transitionMs` (100–5000, default 500) is clamped to half the shorter of the two clips. Overlaps shorten the timeline:
  `clipStarts()` subtracts them and `durationMs` is last start + last length. Export puts even clips on the top track and odd
  clips underneath (both Media3 sequences with gaps; the compositor hides a track while it has no clip) and runs one transition
  shader per clip; the preview renderer draws the same `transitionLooks` (`Effects.kt`).
- `Keyframe.curve`: `[x1, y1, x2, y2]` for easing `bezier` (CSS-style cubic Bézier; y may overshoot). Easings: linear, ease_in/out/in_out,
  their cubic forms, back_in/out, bounce, elastic, hold, bezier. A key set at an existing `atMs` updates it.
- `effects: [Fx{type, amount 0–1, enabled}]` on every design layer (text, shape, image, video overlay) and on `VideoClip`; at most 8,
  applied top to bottom. Types: blur, glow, sharpen, glitch (changes every 83 ms), vignette. CPU (`Fx.kt`) and GLSL (`Shaders.kt`) use the same formulas.
- `DrawingLayer.vector`: its strokes keep `nodes` — a Bézier path, 7 floats per point (x, y, in x, in y, out x, out y, pressure).
  `points` stay the canonical drawn form, sampled from `nodes` after every edit. `Stroke.dash`: `solid` | `dashed` | `dotted`.
  The vector eraser cuts lines into separate, still-editable lines (or removes whole lines); fills and gradients are refused on vector layers.

## Colouring, compositing, audio shaping and drawing guides (Batch 4)

All new fields have defaults, so older files load unchanged (no format bump).

- `Stroke.fill: FillOpts{ref, gap, tolerance, expand}` on bucket fills (null = defaults). `ref`: null = the fill's own layer,
  "all" = every visible layer, or a layer id (lines on one layer, colour on another). The area is recomputed when drawn, so it
  follows later edits to the lines. `gap` closes openings up to that many px. A `lasso` stroke (brush) fills the polygon
  through its points; it also works on vector layers.
- `mask: Mask{shape rect|ellipse|luma|alpha, x, y, width, height (fractions of the box), feather, invert, source}` on every design
  layer and on `VideoClip`. luma / alpha are track mattes: layer `source` (text, shape or image) is hidden and shows this one where it
  is bright / opaque. Since Batch 5 they also work on main-track clips and video layers, and a clip's shape mask is in the clip's
  own picture (it moves, scales and turns with the clip).
- `key: Key{type chroma|luma, color, similarity, softness, spill, threshold, invert}` on clips, image and video layers; applied
  before effects. CPU (`Compositing.kt`) and GLSL (`Shaders.kt`) share the formulas.
- `AudioClip.fadeInMs`, `fadeOutMs`, `volumeKeys: [VolumeKey{atMs, volume}]` (replace `volume` when set). Export applies them with a
  gain-envelope audio processor. Waveforms are decoded once per asset to `<file>.peaks` (50 peaks/s, little-endian floats).
- Drawing guides: perspective rulers (1–3 vanishing points) and symmetry (vertical, horizontal, quad, radial with 2–32 copies,
  optionally mirrored). `drawing_draw_stroke` takes `perspective` and `symmetry` for agents. Saved since Batch 5 (below).

## Poster tools, references and pixel selections (Batch 5)

All new fields have defaults, so older files load unchanged (no format bump).

- `ShapeLayer.shape` is one of rect, ellipse, triangle, diamond, polygon, star, arrow, cross, heart, path. `sides` (3–24) for
  polygon and star points, `inner` (0.1–0.9) for the star's inner radius and the arrow's and cross's thickness, and `path`
  (6 numbers per node: x, y, in-handle x, y, out-handle x, y, all as fractions of the box) for a drawn shape. The outline is
  stretched to fill the box.
- `appearance: Appearance{outlineColor, outlineWidth, shadowColor, shadowBlur, shadowX, shadowY, glowColor, glowSize, borderColor,
  borderWidth, cornerRadius}` on text, shape and image layers (not video layers). Outline, glow and shadow follow the layer's
  pixels; the border is inside the box and is cut by the rounded corners. Scaling a layer scales them.
- `guides: LayoutGuides{bleed, safe: [left, top, right, bottom]}` on design and video projects, in px from the canvas edge. They
  only show in the editor. The named canvas presets (`canvas_presets_list`) fill them in. `studio_resize_canvas` scales or keeps
  the content.
- `DrawingProject.references`: image asset ids shown in the reference window (at most 8), never drawn or exported.
- `DrawingProject.guides: DrawingGuides{ruler, symmetry}`: the ruler and symmetry, saved with the drawing.
  `Ruler.radial` (lines through x1,y1: focus lines) and `Ruler.squash` (< 1 on a circle ruler makes it an ellipse whose long axis
  ends at x2,y2) default to false and 1, so older drawings load unchanged.
- `DrawingLayer.panels: [Panel{id, points: [x, y, ...], border, color}]`: comic panel borders, kept editable on the layer.
  `DrawingLayer.inPanel`: a panel id (on any layer); the layer's paint shows only inside it, its balloons are never cut.
  Deleting a panel frees the layers clipped to it.
- `Balloon.rotation` (degrees) and the `wavy` balloon shape. `DrawingProject.series` / `episode` group comic episodes on Home.
- Layer effects `halftone` and `tone_lines` (screentone): the layer's shading becomes black dots or lines.
- `Stroke.within`: a pixel selection, which is a hidden white PNG asset whose alpha is how much shows (longest side ≤ 2048,
  `sourceProjectId` = the drawing). The stroke, fill or gradient only paints inside it. `brush = "selection"` fills (or, with
  `erase`, clears) the whole selection. Selections are frozen when made, so later painting does not move them. They are not
  cleaned up when no stroke uses them.
- `VideoClip.fadeInMs`, `fadeOutMs`, `volumeKeys`: the clip's own sound, shaped like an `AudioClip`'s.

## Timeline editing and layer masks (Batch 6)

All new fields have defaults, so older files load unchanged (no format bump).

- `VideoProject.markers: [Marker{id, atMs, name, color}]`, sorted by time: bookmarks on the timeline.
- Ripple (`ripple: true` on `studio_delete_clip`, `studio_add_video_clip` and `studio_trim_clip`): overlay timings, audio
  starts and markers at or after the edited clip's old end (or the insert point) move by the change in video length.
  Nothing moves to before the edit point, and overlays without a timing (shown the whole video) stay as they are. Items that
  started inside a removed clip stay where they were. Ripple-deleting an audio clip moves the later audio clips back by its length.
- Snapping (app only): a dragged overlay or audio clip snaps its start or end to the nearest edit point, which is one of: the
  start or end of the video, a clip edge, an overlay or audio edge, or a marker.
- `studio_close_gaps` moves audio clips back to where the one before them ends; overlaps (crossfades) are kept.
- `DrawingLayer.mask: LayerMask{strokes, enabled, invert}`: a non-destructive mask. Its strokes are painted like a layer's.
  Where they have paint the layer is hidden; with `invert` it shows only there. Erase strokes give the layer back. The layer's
  own strokes are never changed. Tools paint the mask with `target: "mask"`. Transforms move the mask with the layer.
  "Apply" bakes it into a picture layer, and merging a layer down bakes it too.
- `drawing_transform_layers` moves, scales, turns or mirrors several layers as one, around the box of all their content.

## Audio lanes, tone, smudge, export queue, pen and palettes (Batch 7)

- `AudioClip.track` (default 0) puts a clip on an audio lane. `VideoProject.audioTracks[i]` holds lane *i*'s
  `AudioTrack(name, volume, muted, solo, voice, duck)`; a lane missing from the list uses the defaults. Gain per sample
  = the clip's own shape (volume / volume keys / fades) × `trackGain(lane, timelineMs)`: lane volume, mute, solo (any
  solo lane silences the others), and ducking — a lane with `duck` > 0 drops by that fraction while a clip on an
  unmuted `voice` lane plays, ramping over `DUCK_RAMP_MS` (300 ms) on each side. Tools: `track` on
  `studio_add_audio_track` / `studio_trim_clip`, and `studio_set_audio_track`.
- `DrawingLayer.tone: Tone?` — levels (`inBlack`, `inWhite`, `gamma`, `outBlack`, `outWhite`), curves (`curve` on all
  channels, `red`, `green`, `blue`; x, y pairs in 0..1 joined by a monotone spline), and a gradient map (`gradient`
  colours dark → light, `gradientAmount`). Applied to the layer's pixels in that order. Tool: `drawing_set_layer_tone`.
  Merging down and applying a mask bake filters and tone in, so the merged layer no longer carries them.
- Stroke brushes `smudge` and `mixer` move paint already on the layer (opacity = strength, size = width); mixer also
  blends in the stroke colour. They work on paint layers only (not vector layers, masks, or with erase / custom tips).
- App-level files (not in projects or bundles): `exports.json` (the export queue and the last 50 finished exports;
  queued or running jobs read back as `interrupted`), `palettes.json` (palettes, active palette, colour history), and the
  `stylus` setting (`StylusConfig`: pressure curve, minimum pressure, tilt, palm rejection, finger offset in dp).

## Comics: webtoon canvas and balloons (Batch 9c)

- `DrawingLayer.balloons: List<Balloon>` (default empty, so old files load unchanged).
  - A `Balloon` has `id`, `text`, centre `x`/`y`, `width`, and `height`. A height of 0 fits the text.
  - `shape` is one of `BALLOON_SHAPES`: oval (speech), box, round, shout, thought, whisper, narration (caption) or none (bare SFX text).
  - The optional tail tip is `tailX`/`tailY`.
  - Lettering is set by `fontSize`, `font`, `bold`, `italic` and `color`. The balloon itself has `fill`, `stroke` and `strokeWidth`.
- Balloons draw above the layer's art (`Renderer.drawBalloon`).
  - Layer transforms move and scale them, but never turn or mirror their text.
  - Duplicating a layer gives its balloons new ids.
  - Merging down, applying a mask or clearing a layer removes them.
- Tools:
  - `drawing_add_balloon`: without `layerId`, it uses the top balloon layer, or makes a "Balloons" layer on top.
  - `drawing_update_balloon`: `tail: false` removes the tail.
  - `drawing_delete_balloon`.
- Webtoon canvases: the "Comic" presets `webtoon` (800×6400), `webtoon_long` (800×8000) and `webtoon_panel` (800×1280).
- `projects_export` with `sliceHeight` (drawings, PNG) saves the picture in top-to-bottom parts named `<name>-01.png`, `-02.png` and so on.
  - It returns `parts` and `savedTo[]`.
  - In the app, "Export webtoon parts" (1280 px parts) shows for drawings taller than twice their width.
- App: the **Text** tool in the drawing toolbar.
  - Its chips pick the shape for new balloons.
  - Tap empty canvas to write a new balloon. Speech balloons start with a tail pointing down.
  - Tap a balloon to pick it, then drag to move it. Drag the tail knob to re-aim the tail, or the right-edge knob to change the width.
  - The bar holds Edit, Shape, Size, Tail, Style (bold, italic, font), Colours (letters, inside, outline) and Delete.

## Shipped assets (Batch A)

- `Asset.pack` (default null): set on files the app ships (`stickers`, `comic`, `backgrounds`, `doodles`), copied into the Library by `AssetStore.seed`. Backups skip them.
- Fonts in `BUNDLED_FONTS` load from app assets; brush textures `builtin:<name>` prefer the photographed tile in app assets. Sources and licences: `docs/assets.md`.

## Video and poster finishing (Batch 11b)

All new fields have defaults, so older files load unchanged (no format bump).

- `VideoProject.captions: [Caption{startMs, endMs, text}]`, sorted and never overlapping (at most 2000), all drawn in
  `captionStyle: CaptionStyle{font, fontSize (share of height), color, bold, box?, outline?, y (share of height)}`. Burned
  into the MP4; `projects_export format srt` writes them as SubRip. `studio_set_captions` takes a list or `.srt`/WebVTT text.
- `Adjust.look` (warm, cool, vintage, noir, teal_orange, fade, vivid, mono, sunset, cinema) and `lookAmount` 0–1: a colour
  matrix composed over brightness/contrast/saturation/hue, the same in preview and export.
- `TextLayer.arc` (degrees, one line on an arc), `gradient` + `gradientAngle` (letters fade from `color`), `reveal`
  (none, typewriter, words) + `revealMs` (video overlays appear letter by letter or word by word).
- `Keyframe.flash` (0–1, mix toward white) and `VideoClip.keys`: camera keys on a main-track clip, `atMs` after the clip
  starts, applied after its placement (export: a time-based matrix and colour effect on the clip; preview: the renderer).
  The keyframe tools take `clipId` instead of `layerId`; splitting a clip splits its keys. At most 400 keys per target.
- Beat markers: `studio_add_marker beatsFrom` marks onsets found in the waveform peaks (`detectBeats`) as markers named
  "Beat", replacing earlier ones. Markers are capped at 1000.
- `ExportJob.resolution` (short side 720/1080/2160) and `quality` (standard/high: bitrate w·h·fps·0.08/0.16, 1–80 Mbit/s).
