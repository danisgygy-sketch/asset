# Gesture, line of action and proportion: the foundation

Get these right before anything else. Rendering cannot save a stiff pose or wrong lengths; a good gesture
makes even a rough sketch look alive. Order: **line of action → tilt lines → proportion → forms → details**.

What follows sums up the five videos listed in sources.md (section "Gesture and anatomy"). Sections 1-5 were
written from their titles and frames; sections 6-8 from part of the spoken explanation of the line-of-action
video with the demo character Miesha (minutes 1:20-7:12, a machine-translated transcript the user supplied).
Watch them for the full explanation.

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

## 6. The straight side and the curved side

- A body in a pose has a **stretched side** and a **squashed side**. On the stretched side the muscles are pulled
  long and cannot bulge: its contour runs smooth and nearly straight. On the squashed side the muscles bunch up:
  its contour shows the bumps and ridges.
- So the side with the fewest bumps is the straight side, and the LOA follows it. If you cannot find the LOA,
  look for the smoothest long contour from the head down to the foot that carries the weight.
- Ink it that way: one long, calm line on the stretched side; shorter, overlapping lines that bump in and out on
  the squashed side. Two equally wobbly sides make a figure look stiff.

## 7. Find the LOA from the reason for the pose

- When the gesture is unclear (hidden by clothes, a neutral reference, nothing to react to), do not copy the
  reference: decide **why** the figure moves. Three questions: where is the figure, what is it reacting to, and
  **at which moment** of that action is it (wind-up, strike, recovery)?
- The answer picks the curve. The video's example, a street fight with one reference pose drawn two ways:
  - The opponent is out of reach and the figure moves in: the torso leans forward, the back leg swings back to
    keep the centre of gravity over the feet, the front leg comes forward. That gives one direction to each half
    of an S.
  - The opponent is too close and the figure defends: the torso curls in and down to show less of itself, the
    legs stay fairly straight for balance. The body drops into a C.
- Any curve you can explain is a good answer; two different reasons can give two equally good poses. The LOA is
  a thinking tool, not a rule: it may cross the body or not, and you should not trace it mechanically.
- In Muse: write the reason in one sentence before `drawing_construct` (where, reacting to what, which moment),
  then choose C or S and the `bend` from it. When a figure carries weight, the end of the LOA goes into the foot
  under the centre of gravity.

## 8. How to practise (and how the agent should work)

- Stage 1: on reference photos, trace the LOA over the pose. Repeat on many poses until you see the curve
  without drawing it.
- Stage 2: blank canvas, fresh reference: picture the pose's curve in your head and put it down in **one clean
  stroke**. That is the sign you are ready.
- Stage 3: practise on figure-drawing pose sites by asking of each pose what it reacts to and how that shapes the
  body.
- Time split from the video: a gesture takes 2-3 minutes, and about two thirds of that is thinking about what to
  draw. For the agent: decide the reason and the curve first, then draw the LOA as one pen stroke with at most two
  moves; do not redraw it stroke by stroke.
