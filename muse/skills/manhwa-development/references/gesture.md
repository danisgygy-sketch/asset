# Gesture, line of action and proportion: the foundation

Get these right before anything else. Rendering cannot save a stiff pose or wrong lengths; a good gesture
makes even a rough sketch look alive. Order: **line of action → tilt lines → proportion → forms → details**.

What follows sums up the five videos listed in sources.md (section "Gesture and anatomy"). It was written from
their titles and frames (thumbnails and frames at a quarter, half and three quarters of each video), not their
spoken words. Watch them for the full explanation.

## 1. The line of action (LOA)

- One long, simple curve that carries the whole pose: from the top of the head, down the spine, into the
  **leg that bears the weight**. It shows where the force of the pose goes.
- Shapes: **C** (a lean, a bend, a reach, a jump), **S** (standing at ease, walking, contrapposto), **I** (a
  straight line: only for stiff poses like attention, or a fall).
- Push the curve further than you think: a timid curve reads as stiff. A pose drawn without a LOA guesses; draw
  the LOA first and the body follows it ("never guess again").
- In Muse: `drawing_construct` with `lineOfAction` (a pen line). The spine, hips and legs bend along it and the
  head tilts with it. Draw it in one or two moves with `bend` 0.1-0.25.

## 2. Tilt lines: shoulders against hips

- Draw a line through both shoulders and one through both hips. In a relaxed standing pose they **tilt
  against each other** (contrapposto): the hip over the weight-bearing leg rises, the shoulder above it drops.
- Parallel tilt lines read as a mannequin; opposing ones read as a person carrying weight. Two figures in the
  same pose, one with level lines and one with opposing lines: the second is the one that looks right.
- In Muse: `shoulderTilt` and `hipTilt` (degrees) in `drawing_construct`; the guide draws both lines long, so
  you can compare them. Typical: `hipTilt` 8-15 and `shoulderTilt` −5 to −10 (opposite signs).

## 3. Stick figure, then forms

- On the LOA and tilt lines: a stick figure (spine, limbs, joints as circles), then the volumes: the rib cage as
  an egg, the pelvis as a bowl, limbs as tapered tubes, hands and feet as simple blocks.
- Work from a reference photo where you can: draw the LOA over it, then the tilt lines, then the stick figure,
  and only then the figure. Photo → simple mannequin → finished drawing.
- In Muse: the construction layer is that stick figure with forms. Ink your own contours over it with the pen
  (`drawing_draw_stroke` `pen`), not by copying the guide's lines.

## 4. Proportion: measure, do not trust the eye

- Unit: the head (crown to chin). Adult 7.5 heads; heroic or long-legged manhwa 8-8.5; teen 6-6.5; chibi 2-4.
- Male: shoulders about 2 heads wide, narrow hips. Female: shoulders about 1.5-1.7 heads, hips as wide as or
  wider than the shoulders, a defined waist.
- Arm from shoulder to wrist about 3 heads (the elbow near the waist, the wrist near the crotch); leg from hip
  to ankle about 3.5 heads (stylised manhwa legs are longer).
- In Muse: `build` and `heads` in `drawing_construct`; the result reports `proportions`. Check your own lines
  with `drawing_measure` (in heads, with the angle) as you go, the way an artist holds up a pencil.

## 5. Learn in order

Theory (gesture, LOA) → anatomy (forms, proportion) → style. Style built on a weak gesture and proportion looks
off however polished; the fundamentals come first.
