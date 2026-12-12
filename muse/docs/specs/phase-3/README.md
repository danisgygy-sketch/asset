# Phase 3: depth

Source: PRD §13 Phase 3: "Keyframes, richer effects, animation, templates, brush customization, cloud sync, tablet layouts, and additional platforms based on usage data."

The goal is for a tester to make work that looks finished: animated titles, a styled photo, a textured sketch. They should also be able to start from something better than a blank canvas, and not lose work when they change phones.

**Primary metric:** the share of new design and video projects started from a template, and the share of exported videos that use at least one animation.
**Baseline:** none. There is no telemetry, and the PRD keeps everything on the device. Measure it in the beta through a survey.

Every feature follows the same pattern:
- A core tool, so agents get it over MCP with no bridge change (ADR-005).
- The UI.
- Tests.
- New model fields have defaults, so old project files still load and `FORMAT_VERSION` stays 1.

## Impact / effort

| | Low effort | High effort |
|---|---|---|
| **High impact** | 1. Templates · 2. Keyframes + animation presets | 3. Richer effects (adjust, blend, fade) |
| **Low impact** | 4. Brush types + stabilizer + color picker · 6. Backup/restore | 5. Tablet layouts · 7. More platforms (ADR only) |

## Sequence

### 1. Templates: done
- **Task:**
  - Bundle 6 starting points in core (`Templates.kt`): event poster 4:5, YouTube thumbnail 16:9, quote 1:1, story 9:16, reel intro (video) and lower-third (video).
  - Add tools `templates_list` and `studio_create_from_template(templateId, name?)`.
  - The New project dialog gets a "Start from" row.
- **Constraints:**
  - Templates use only text and shapes, with no bundled images (no licensing questions).
  - Every created project is a normal, editable project.
- **Verify:** a JVM test builds every template and round-trips it through JSON. A gallery shot shows the dialog.

### 2. Keyframes and animation: done
- **Task:**
  - Add `VideoProject.keyframes: Map<layerId, List<Keyframe>>`, where `Keyframe(atMs, x, y, scale, rotation, opacity, easing)`.
  - The values are relative to the layer's own properties: offsets and multipliers. That way moving a layer keeps its animation.
  - Tools: `studio_set_keyframe`, `studio_clear_keyframes` and `studio_apply_animation(preset: fade_in|fade_out|slide_up|pop)`. A preset writes keyframes.
  - The overlay panel gets animation chips.
- **Constraints:**
  - The preview and the export share one interpolation (`Renderer.overlaysAt`). An overlay without keyframes renders exactly as before, so its frame cache keeps working.
- **Verify:**
  - JVM: interpolation at a key, between keys and past the last key.
  - Robolectric: a faded overlay is half transparent at the midpoint.

### 3. Richer effects: done
- **Task:**
  - Add `adjust` (brightness, contrast, saturation) to image layers and video clips.
  - Add `blend` (normal, multiply, screen, overlay) to design layers.
  - Add `VideoClip.transition` (cut, fade). A fade dips the clip's ends to the background color.
  - The renderer uses `ColorMatrix` and `PorterDuff`.
  - Export uses Media3 `Brightness`/`Contrast`/`HslAdjustment` and a fade done with an alpha-scale effect.
- **Verify:** Robolectric pixel tests for each adjust and blend mode.
- **Device-only:** the effect in the actual MP4.

### 4. Brush customization: done
- **Task:**
  - Add `Stroke.brush` (round, pencil, marker, airbrush). It is rendered in `Renderer.drawStroke`, so the drawing cache stays correct.
  - Add a stabilizer slider (moving-average input smoothing).
  - Add a free HSV color picker, shared by Drawing and Studio.
  - `drawing_draw_stroke` gets `brush`.
- **Verify:** a Robolectric test that each brush leaves a different pixel signature. The cache-equivalence test still passes.

### 5. Tablet layouts: done, tablet goldens
- **Task:**
  - At a width of 840dp or more, Drawing and Studio tools go in a right side panel, and the canvas gets the rest.
  - Home and Agent become one centered column, at most 840dp wide. This was chosen over two columns: there are only 2 cards and a list, so a second column would stay mostly empty.
  - The video timeline fills the width.
- **Verify:** the tablet goldens.

### 6. Cloud sync, scoped to backup and restore: done, JVM round-trip test
- **Context:** real sync needs accounts and a server. This repo has neither, and the PRD keeps data on the device.
- **Task:**
  - Home gets "Back up" and "Restore". Back up writes a `.muse.zip` (projects plus their assets) through the Storage Access Framework, so Google Drive and other providers work with no code of ours.
  - In core, add `Muse.exportBundle` and `Muse.importBundle`. They are not MCP tools: an agent would be refused anyway (user-only, like `projects_delete`), and a tool cannot hand over a SAF file.
- **Constraints:**
  - Import never overwrites. A project whose id already exists gets a new id.
  - A malformed or oversized zip is refused whole.
- **Verify:** JVM round trip (export, wipe, import, equal) and the id-collision case.
- **Deferred:** live sync, until there is a server.

### 7. Additional platforms: done, ADR-007
- "Based on usage data": none exists yet. Record the options in ADR-007 (Compose Multiplatform reusing the pure Kotlin `core` and `adapter`). No code.

## Blocked / device-only
- Media3 effects, fades and keyframed overlays in the exported MP4.
- Stylus pressure and brush feel.
- SAF backup to Drive.
- Real-device fonts.
