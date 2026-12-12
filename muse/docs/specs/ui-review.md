# UI review (before Phase 3)

How it was done: the Roborazzi gallery (`app/src/test/.../ScreenGalleryTest.kt`) captures 15 screen states:
- Screens: Home, the new-project dialog, Drawing plus the Layers sheet, Studio, the asset picker, Crop, the add-text dialog, Video plus the overlay panel, and Agent.
- Variants: phone light, phone dark, phone at 1.3× font, and tablet 1280×800.

The goldens live in `app/src/test/screenshots/`, and CI runs `verifyRoborazziDebug`, so any visual change has to be re-recorded deliberately:

```
./gradlew :app:recordRoborazziDebug
```

Review lenses: Material 3 / mobile-design, design critique, and WCAG 2.1 AA (contrast, 48dp touch targets, text scaling).

## Fixed (P0/P1)

| # | Finding | Where | Fix |
|---|---|---|---|
| 1 | The pairing token showed in full on screen, so a screen share or screenshot leaked access to the app. | Agent | The token is masked (`••••••••`) with a Show/Hide button. Copy still copies the full command. |
| 2 | At 1.3× font, the project name in the top bar collapsed to "…", because the "← Back" text button took the room. | Drawing, Studio, Video, Agent | `BackButton`: a 48dp icon button labelled "Back" for screen readers. |
| 3 | "New token" broke across three lines at 1.3× font. | Agent | The buttons sit in a `FlowRow` and wrap as whole buttons. |
| 4 | On tablet, the bottom tool bar stopped halfway across the screen, and the agent cards were only as wide as their content. | Studio, Video, Agent | `fillMaxWidth()`. |
| 5 | Timeline bars used white text on 70%-alpha colors. The orange overlay bar was about 2.5:1 contrast. | Video | Bars are solid. Overlay is #C43E00 and audio #00695C, both ≥ 4.5:1. Selection is shown by an `onSurface` border instead of transparency. |
| 6 | The "⟲ 15°" / "⟳ 15°" glyphs are missing from common fonts and showed as "○". | Studio | Changed to "Rotate −15°" / "Rotate +15°". |

## Open (P2, or Phase 3)

- ~~Tablet: content is stretched.~~ Fixed in Phase 3: side tool panels at ≥840dp, a timeline that fills the width, and centered Home/Agent.
- Layer names come from the tool ("rect", "ellipse"), so the selected-layer header reads "rect". A friendlier default name belongs in core.
- In the Layers sheet, the ▲ ▼ glyph buttons are small and faint at 1×. Their touch-target size was not measured.
- On phones, the bottom chip rows scroll sideways with no visible hint beyond the clipped last chip. This is acceptable for now.
- The text-layer selection panel is not in the gallery. The test cannot tap a canvas position reliably, so it is covered by `ScreensTest` behaviour only.

## Limits of this review

- Robolectric draws with its own font set. On a real device, Roboto and emoji fallback can differ slightly.
- Dialogs with a text field never report idle under Robolectric at phone sizes, so the gallery shoots them on a stopped clock.
- No TalkBack run was done. It needs a device.

## Round 2: feedback from drawing on a real phone

- **Text-heavy, cramped layout** → Drawing now uses a single row of icons (Brush, Eraser, Move, Ruler, Colour, Layers) and a 48dp top bar with Undo/Redo/⋮. Size and opacity are slim vertical sliders on the canvas edge. Brush types and colours open only when you tap the active brush or the colour. Tablets use the same layout.
- **Eraser showed a grey block** → the stroke in progress is now drawn by the real renderer (`DrawingCache.drawLive`), so the eraser removes pixels live and each brush type looks right while drawing.
- **Rulers** → the Ruler button cycles off → straight → circle. Strokes snap to the line parallel to the ruler (or the circle concentric with it) through the point where the stroke starts. Drag the handles to move the ruler (`snap` in core).
- Icons are copied from material-icons 1.7.8 (Apache 2.0) into `ui/Icons.kt`. The eraser icon is our own.

## Round 3: design advice from Gemini (advice, not decisions)

Adopted:
- Layer thumbnails in the Layers sheet.
- Project thumbnails on Home (`Thumb`).
- Undo/Redo as icons on Studio and Video.
- A 48dp Play/Pause button.

Not yet:
- Icon+label add bars in Studio/Video.
- Brush glyph icons.
- Drag-to-reorder layers.
- Size preview bubble.
- Floating bottom bar.

## Round 4: app-like shell and neutral theme (user feedback + mockup)

- **Theme:** neutral black (dark) and white (light) colour schemes, replacing the dynamic/blue ones, so the artwork carries the colour.
- **Home:** a real home page with a bottom navigation bar (Home, Projects, Create +, Library, AI).
  - Large Drawing and Studio start cards.
  - An AI assistant card with a status dot (off/waiting/connected), whether the agent can edit, and its last action.
  - Recent projects and Library rows with thumbnails.
- **Projects:** a tab with type filters and thumbnail cards.
- **Library:** a tab with a filterable grid and phone import.
- **Create:** a sheet with Drawing / Poster / Short video.
- **Drawing:** an Ibis-style tool rail on the left; size/opacity sliders on the right; a bottom strip with colours and the current layer.
- **Studio and Video:** icon+label toolbars.
- Gemini image generation has no free-tier quota on this key, so no generated mockups were used.
- Icons are now Phosphor Icons 2.1 "regular" (MIT licence, see THIRD_PARTY_NOTICES.md), replacing the copied Material icons and the hand-drawn eraser.
- Gallery shots let animations settle and turn ripples off; a leftover press ripple had made `20-library-tab` flaky.

## Round 5: the rest of the list

- **Home** opens with a *Continue* card: the newest project, large, with an Open button, or "Start drawing" when there is none.
- Projects are sorted by **last edit** and show "Edited just now / 12 min ago / 3 h ago". The time is the project file's save time, so the data model is unchanged.
- **Thumbnails** are cached per project version (projects are immutable, so the same instance means no change).
- **Layers:** long-press a layer and drag it to reorder. The ↑/↓ buttons stay as an accessible alternative.
- **Video panels:**
  - Clip panel: Split, Earlier, Later, Adjust, Delete as icon+label.
  - Overlay panel: Edit text, Top, Middle, Bottom, Delete as icon+label.
  - Audio panel: delete as an icon.

## Round 6: layout patterns from CapCut, Alight Motion and Ibis Paint

These are layout patterns only, with no art, branding or specific look copied.

- **Video (CapCut/AM):**
  - The preview sits on top.
  - A transport row sits under the preview: time on the left, a 48dp Play in the centre, Undo/Redo on the right.
  - The timeline scrolls under a fixed centre playhead. Swiping it scrubs, and playback scrolls it.
  - Clips show a filmstrip thumbnail.
  - A "+" sits at the end of the clip track.
  - The bottom bar swaps to clip/overlay tools when something is selected.
- **Export:** a filled primary button in the top-right corner, in both Video and Studio.
- **Drawing (Ibis):** this round changes nothing. The left tool rail, the quick size/opacity sliders and the bottom colour/layers strip are already in place.
