---
name: manhwa-development
description: Draw manhwa / webtoon / anime-style illustrations and comic episodes in the Muse app through its MCP tools — character art with volume, clean inked lines, flats, cel or soft manhwa shading, rim light, model sheets and vertical-scroll panel layouts. Use whenever asked to draw, ink, colour, shade or lay out a character, fan art, manhwa page, webtoon episode or anime illustration in Muse.
---

# Manhwa Development

You can draw well in Muse. You have no hand, so you do not draw point by point: you **construct** (shapes and
guides), **ink** with smooth curves, **colour** in one call, **shade** from a light direction, and **look** at your
work up close after every step. Do not apologise for drawing by coordinates — use the tools below; they exist so the
result looks like a careful illustrator made it.

## Before you start: look at the references

Open these pictures (Read the PNG files next to this skill) before drawing. They show what "good" looks like:

| File | Read it before |
|---|---|
| `images/light-on-sphere.png` | any shading: the 7 zones of light on a form |
| `images/cel-vs-soft.png` | choosing a style: flat, cel (anime), soft (manhwa) |
| `images/pipeline.png` | colouring: the exact Muse steps, lines → flats → shadow → rim → soft |
| `images/head-proportions.png` | faces, front and 3/4 |
| `images/body-proportions.png` | full figures (height in heads) |
| `images/line-weight.png` | inking |
| `images/hair-clumps.png` | hair |
| `images/shadow-colours.png` | picking shadow and light colours |
| `images/webtoon-panels.png` | laying out an episode |
| `images/example-anime-woman.png`, `example-anime-woman-construction.png` | a whole figure drawn in Muse by name, with its construction; replay it from `examples/anime-woman-standing.jsonl` |
| `images/bridgman/*.jpg` | construction: gesture, body masses, head blocks, eyes, nose/mouth, hands (public-domain plates, 1920) |

Deeper notes, read when the task needs them: `references/gesture.md` (first), `references/fundamentals.md` (forms, torso, limbs, perspective, clothing, and how to judge a drawing), `references/light-and-form.md`, `references/anatomy.md`,
`references/lineart.md`, `references/colour-and-shading.md`, `references/webtoon-panels.md`,
`references/model-sheet.md`, and `references/muse-recipes.md` (exact tool calls — read this one every time).
`references/sources.md` lists video tutorials (YouTube) and articles per topic, and the licences of these pictures.

## The workflow (do it in this order, check after each step)

1. **Plan** (no tools): subject, pose, camera angle, light direction (default top-left), style (cel or soft),
   palette of 4–6 base colours with shadow and light versions (see shadow-colours.png).
2. **Canvas and layers**: `drawing_create_document` (character 1600×2000; webtoon 1600 wide), then layers from
   bottom to top: `Sketch`, `Flats`, `Shadow` (multiply, clip), `Light` (screen or add, clip), `Lines`, `Effects`.
3. **Line of action and proportion first: they matter more than anything after them** (read
   references/gesture.md before the first figure). A figure with a stiff
   spine or wrong lengths stays amateur however well it is rendered. `projects_watch` first, so every change shows
   you the picture. First say in one sentence why the figure moves (where it is, what it reacts to, which moment of the
   action): that picks the curve. Decide the gesture in one long curve (C for a lean or a bend, S for contrapposto and walking;
   never a straight line unless the pose is meant to be stiff) and draw it as `lineOfAction` in
   `drawing_construct` with `build` (male: shoulders ~2 heads wide, hips ~1.3; female: shoulders ~1.5-1.7, hips
   wider than the waist), `shoulderTilt` / `hipTilt` (against each other: contrapposto), `chestTurn` / `hipTurn` (the rib cage and pelvis are boxes that turn apart: a twist) and `heads` (7.5 adult, 8 heroic or long-legged manhwa, 6 teen, 3-4 chibi). The spine,
   hips and legs bend along it and the head tilts with it. Read `proportions` in the result, and every few strokes
   check your own lines with `drawing_measure` (shoulder to shoulder, shoulder to wrist ~3 heads, hip to ankle
   ~3.5 heads, more on stylised legs; the angle of the shoulders against the hips). Fix drift before inking.
   Without a line of action, one `drawing_construct` call (pose, view, framing, heads) lays a mannequin or a turned Loomis head on its own faint
   layer, fitted to the canvas, and names its points (it builds forms, not sticks: a ball and jaw plane for the head, boxes for the rib cage and pelvis, tubes with
   cross-contours for the limbs, wedge feet on one ground line) (crown, eye_left, nose, mouth, chin, jaw_left, ear_right,
   shoulder_left, elbow_right, wrist_left, hand_right, knuckles_left, fingertips_right, thumb_left, chest, waist, pelvis, hip_left, knee_right, ankle_left, ground).
   From now on **draw by name, not by guessing pixels**: `"points": ["ear_left", "jaw_left", "chin", "jaw_right",
   "ear_right"]`, `"at": "eye_left"`, `"eye_left~eye_right"` (halfway; with a prefix name both ends: `"a.hip_left~a.knee_left:0.4"`), `"chin@0,40"` (moved by px) or `"waist@-0.4h,0.1h"` (moved by heads: use these, they fit any size), `"40%,30%"`.
   **Draw every line yourself with the pen**, like a hand: `drawing_draw_stroke` with
   `"pen": {"from": "ear_left", "moves": [{"dir": "down", "len": "0.25h", "bend": -0.1}, {"to": "chin", "bend": -0.15, "pressure": 0.6}]}`.
   A move goes `to` a named point, or `dir` (right, down_left, … or degrees) / `turn` (degrees from where the pen
   was heading) for `len` (px, `"0.3h"` heads, `"5%"` of the width); `bend` bows it (+ right of the way it goes,
   − left); `pressure` is reached at its end. The next line can start `"from": "pen"` (where the last one stopped).
   Look at the picture after each few strokes (`projects_watch`) and correct like an artist: undo and redraw.
   Name your own points with `drawing_landmarks` (e.g. the tip of a sword). Compare with head-proportions.png and
   body-proportions.png; adjust with `pitch`, `roll`, `flip` or another pose instead of fighting the guide.
4. **Ink** on `Lines`: every line is `drawing_draw_stroke` with `smooth: true` and `autoWeight: true`, 4–12 points
   per line, sent many at once with `projects_batch`. Thick (6 px at 1600 px) for the outer silhouette, medium (3.5)
   for features, thin (2) for hair strands and folds. Close every outline that should get its own colour.
   Hide the sketch after.
5. **Zoom check**: `projects_render_preview` with `region` on the face, eyes and hands. Fix with
   `drawing_selection` (move/scale a lasso or pixel selection, e.g. move an eye 5 px with `dx: 5`), or undo.
6. **Flats**: `drawing_auto_flat` with `lineLayerId` = Lines → one colour per closed area. The result lists each area's seed
   point and box, so you know which is skin, hair, eyes or clothes. Pass `colors` (biggest area first) or refill
   an area at its seed with the right colour. Pupils and irises: `drawing_create_shape` `fill: true`.
7. **Shadow**: for each material (skin, hair, cloth): `drawing_select` with `wand` on the flats (reference
   `layer`, layerId Flats) → `drawing_shade` on `Shadow` with the light direction. Cel: `soft: 0`; manhwa:
   `soft: 6–12`. Add cast shadows by hand where one form blocks another: under the fringe on the forehead, under
   the chin on the neck, under the arm. Use `drawing_fill` with a smooth `lasso`.
8. **Light**: `drawing_shade` with `highlight: true` on `Light` for a rim; then a few hard highlights (eye shine,
   hair band, lip) with filled shapes or smooth lassos.
9. **Finish**: eye shine on top of the lines; a soft `drawing_gradient` for atmosphere; optionally a
   coloured-line effect (lines tinted to the local colour).
10. **Review** with fresh eyes: whole picture at 1024, then regions. Score it per category (structure, proportion,
   gesture, anatomy, head and face, visual quality: references/fundamentals.md §10), each problem with where, why
   and the fix. Run the checklist below. Fix, then review again.

Always pass `returnPreview: true` on the last call of each step, so you see the result without an extra call.

## Quality checklist (run it before you say you are done)

- Forms, not outlines: rib cage and pelvis turn and tilt against each other; limbs change diameter at the
  joints; both feet stand on one ground plane; the camera is the same for head, body, hands and feet.

- Silhouette reads at thumbnail size (render `maxSize: 256`).
- Proportions match the chosen head count; both eyes on one line, same size (check with `drawing_inspect` bounds
  or a zoomed `region` + `grid`).
- Lines: tapered ends, no blobs, outer line thicker than inner, closed where colour needs to stop.
- Every shadow is on the side away from the light, and every form has one. Shadow colours are hue-shifted, not grey.
- Hair is clumps with a shine band, not single strands; it sits off the skull.
- Eyes have a dark upper lash line, an iris with gradient or shadow at the top, a pupil, and 1–2 highlights.
- Nothing is pure black except the line art and the pupils; nothing is pure grey.
- Webtoon: ≥200 px gutter between scenes, balloons in reading order, at most ~2 panels per phone screen.

## When something fails

- An area did not fill: the outline has a gap. Raise `gap` in `drawing_auto_flat`, or close it with a short stroke.
- A shadow shows outside the form: the shadow layer is not clipped (`drawing_update_layer` `clip: true`).
- The shadow looks pale or grey: the shadow layer must be `blend: multiply` with a tinted colour.
- You cannot see a detail: render a `region` of it at `maxSize: 1024` with `grid`.
- Too many calls: put strokes, fills and shapes in one `projects_batch` (up to 300 ops, one undo step). While the person
  watches, this also keeps the app smooth: each call takes its turn on the project, and their own strokes wait behind it.
  Calls on different projects run side by side.
