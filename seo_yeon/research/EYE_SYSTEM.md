# Anime eye production system: design decisions

Code lives in `seo_yeon/modeling/eye_geometry.py`. Shaders are in `seo_yeon/shaders/anime_*.py`, the gaze rig in
`seo_yeon/rigging/eye_controls.py`, and the checks in `seo_yeon/tests/eye_diagnostics.py`.

## Architecture: Method C hybrid
| Part | Built as | Why |
|---|---|---|
| Eye opening | Faces of the head mesh are deleted and rebuilt as rings that end exactly on the lid contour. Lid-margin walls fold straight back along the view axis. | The lid silhouette is real geometry, not a texture edge. The walls cannot be seen from the front, but they give the lid thickness in 3/4 view. |
| Eyeball | A sphere fitted by least squares to the skin over the socket, then pulled back by `D_SCLERA`. A measured check pushes it back further until the top layer is behind the skin everywhere. | A fixed large radius pokes out at the outer corner, where the head turns away. |
| Sclera | A cap of that sphere with a small texture: white, with cool shade toward the corners. | |
| Iris | A separate oval mesh on the sphere with a concave centre and a chamfered rim, plus an iris texture (gradient, faceted cells, limbal rim, pupil). | It rotates about the sphere centre for gaze, so it never clips. |
| Lid shadow | A static mesh that multiplies the sclera and iris under the upper lid: a dark strip at the lash line and a hard-edged lavender block (cel shading in the reference). | It stays under the lid when the iris moves. |
| Highlights | Separate discs that follow the iris. They are mirrored on the right eye, so both eyes show them on the same screen side. | They are never also painted into the iris texture. |
| Upper lash | One mesh made of three parts. The band runs from the lid line to the top of the band and has a ledge behind it. The wing is a long triangle: big base, straight edges, sharp tip. Curved bezier spikes, feather strands and the knife-shaped lash under the wing complete it. | Shapes are geometry. Colour comes from one lash colour field (`textures/eyes/eyelash.png`). |
| Outer wedge, lower lash, crease | Thin conformed strips. | |

## Two modes
- **Mode A (reference):** `seo_yeon_spec()`. Curves are traced from the reference eye panel. Each user correction is stored as a comment next to the value it changed.
- **Mode B (no reference):** `design_spec(cfg)`, which uses the same builder. Parameters are corner angles, open height, iris scale/ratio, wing, blade and lash count. `build.py --stage eye_design` renders three variants into `renders/design_*.png`. They are separate builds, never mixed with Mode A.

## Lids and expressions
`lid_dv()` is a single deformation field. Shape keys built from it are applied identically to the skin, lashes, wedge and crease. Points slide in the eye plane and are re-seated on the original skin surface. Parts that sit behind the skin (lid walls, lash ledge) move forward as the lid closes, so the iris cannot poke through a closed lid.

The available keys are Blink_L/R/Both, Squint_L/R, Wide_L/R, Happy_Eyes, Sad_Eyes and Surprised_Eyes. Lash and crease keys are driven by the head's keys, so an animator only has to key the head.

## Lessons (problems the user had to repeat)
- **Lower lid:** must be an oval arc. A flat bottom with a vertical outer edge reads as a box.
- **Wing:** a big base and a straight taper to a sharp point. Seating the wing onto the head side made it bend into a hook. Past `FLARE_U` the lash leaves the skin and flares outward.
- **Under the wing:** a second knife-shaped lash attached at the corner, plus the reddish-brown wedge.
- **Texture:** avoid hard uniform edges and regular stripes. Use curved strokes, feathered top edges, faint irregular strands and a soft sheen.
- **Blender 5.3:** `shape_key_add` creates keys with value 1.0, so every key has to be set to 0.

## Study: an official anime game MMD head (technique only)

Studied with `research/tools/pmx_view.py` (minimal PMX reader + head/eye renders) and
`research/tools/pmx_analyze.py` (per-part topology, offset from skin, UV box, wireframes).
The model files stay outside the repo: their licence forbids redistribution and reusing parts.
Numbers are fractions of the face-shell height H.

| part | tris (both eyes) | islands | offset from skin | notes |
|---|---|---|---|---|
| upper lash | 556 | 42 | median +0.7 % H, spikes up to +4 % | 2-row band strip, spikes are separate small cards laid over it |
| double-lid crease | 64 | 4 | +0.6 % H | thin strip above the lash |
| brow | 44 | 2 | +0.7 % H | one thin strip floating in front of the skin |
| eye white | 156 | 2 | recessed, median −1.8 % H | sits inside the socket |
| iris | 192 | 6 | — | fan disc (~24 segments) + separate highlight discs |

Lessons applied to Seo-yeon:
- The lash texture is only a colour ramp (near-black core, brown edge, warm red-brown at the wing).
  Shape comes from the mesh. That matches our geometry-plus-ramp approach.
- The outer-corner "knife" is the lash band itself, bending down the outer side of the eye white and
  tapering. It is lash-coloured, not skin or mauve. Our `wedge` now uses the colour of the rendered
  band (dark where it joins, warmer brown lower) so it reads as one piece with the wing.
- Lower lashes are a few small separate spikes; the brow is a thin single strip. Both match our setup.

### Upper lash rebuilt to the study's measured proportions

Measured on flat-ID front renders (lash red, white green, iris blue) with
`research/tools`-style scripts. All values are in widths of the visible eye opening (W):

| measure | study | Seo-yeon now |
|---|---|---|
| band thickness at mid | 0.146 | 0.14 |
| outermost lash point | 1.247 | 1.235 |
| tallest spike (S1) tip | (0.835, 0.272) | (0.836, ~0.28) |
| S2 tip | (1.101, 0.185) | (1.097, 0.18) |

Construction copied from the study:
- one crescent band, even thickness, thickening into the wing base;
- three wide-rooted spike cards (S1 nearly upright, S2 outward, S3 = flat flick and outermost point);
- a wide-rooted knife card joining the band end and running down the outer edge of the white, in the
  warm red-brown part of the colour ramp;
- the outer third of the upper lid drops;
- no fuzz strands, and the lower lashes are only a few spike cards.

Mapping used: u = -0.117 + 0.909·X, v = 0.489 + 0.727·Y (X, Y in W), fitted on two measured spike tips.
