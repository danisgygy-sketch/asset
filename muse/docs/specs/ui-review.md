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

- Tablet: content is stretched. There are wide empty canvases, a narrow timeline, and a single-column Home. Phase 3 "tablet layouts" will fix this.
- Layer names come from the tool ("rect", "ellipse"), so the selected-layer header reads "rect". A friendlier default name belongs in core.
- In the Layers sheet, the ▲ ▼ glyph buttons are small and faint at 1×. Their touch-target size was not measured.
- On phones, the bottom chip rows scroll sideways with no visible hint beyond the clipped last chip. This is acceptable for now.
- The text-layer selection panel is not in the gallery. The test cannot tap a canvas position reliably, so it is covered by `ScreensTest` behaviour only.

## Limits of this review

- Robolectric draws with its own font set. On a real device, Roboto and emoji fallback can differ slightly.
- Dialogs with a text field never report idle under Robolectric at phone sizes, so the gallery shoots them on a stopped clock.
- No TalkBack run was done. It needs a device.
