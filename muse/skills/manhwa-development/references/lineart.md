# Line art

Look at: `../images/line-weight.png`. Watch: the line weight videos in `sources.md`.

- **Few points, smooth curve.** Draw each line with 4–12 points and `smooth: true`; the curve runs through them.
  Split a line at a sharp corner into two strokes.
- **Weight**: `autoWeight: true` tapers both ends and thins tight turns, like a pen lifted in a curve.
- **Three sizes** (at a 1600 px wide canvas): 6 px for the silhouette and overlaps, 3.5 px for features and big
  folds, 2 px for hair strands, small folds and texture. Scale with the canvas.
- **Where lines go thick**: the outer edge, where a near form overlaps a far one, the shadow side, under things
  (chin, fringe), and things near the viewer. **Thin**: the lit side, inner detail, far things. A break in a line
  reads as shine.
- **Anime vs manga**: anime keeps lines fairly even; manga and manhwa vary them more. Pick one style and keep to it.
- **Closed shapes**: an outline that bounds a colour must close (overlap the ends a little), or the flats leak.
  `drawing_auto_flat` closes gaps up to `gap` px.
- **Line colour**: for manhwa, use near-black with a hue (#2A2230). For a soft finish, tint lines to the local
  colour at the end (dark red-brown on skin) by painting over them with alpha lock on.
- **Order**: face → hair → body → clothes → details. Zoom-check each part with `region` before moving on.
