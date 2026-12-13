# Palette collection file (generator schema 1.x)

The built-in palettes ship as one UTF-8 JSON file:
`android/core/src/main/resources/app/muse/core/palettes.json`.
The Muse palette generator writes this file. Muse reads only the fields below and never depends on how the generator works inside.

```json
{
  "schema_version": "1.0.0",
  "palettes": [
    {
      "id": "manhwa_webtoon_001",
      "name": "Royal Romance 01",
      "category": "manhwa_webtoon",
      "category_label": "Manhwa & Webtoon",
      "swatches": [ { "name": "Base", "hex": "#CF7592" } ]
    }
  ]
}
```

## Rules

- `schema_version` must start with `1.` Any other major version is refused.
- Palettes are a flat list. They are grouped by `category`.
  - Categories keep the order they first appear in.
  - The first palette's `category_label` names the category.
- A palette's full id is `builtin:<category>/<id>`.
  - Ids must be unique.
  - Ids should stay the same between generator runs, so a user's chosen palette survives an app update.
- `swatches` holds 1 to 30 entries, read in order. `hex` is `#RRGGBB` or `#AARRGGBB`; the `#` and the letter case are optional.
  - 30 is the 6 × 5 grid shown in the app.
  - With fewer than 30, the remaining slots stay empty.
- Every other field is ignored: `description`, `tags`, `oklch`, `ramps`, `blend_guidance` and the rest. The generator may add fields freely.
- Names are cut to 40 characters.
- **Category ids place categories in the 8 tabs** of the palette sheet. A category with any other id gets a tab of its own at the end.

  | Tab | Category ids |
  |---|---|
  | Basics | `basic_essentials`, `grayscale_values` |
  | Skin | `skin_tones_portraits` |
  | Comics | `manhwa_webtoon`, `anime_manga` |
  | Nature | `nature_landscapes` |
  | Pastel | `pastel_aesthetic`, `retro_traditional_media` |
  | Dark | `dark_gothic_horror` |
  | Vibrant | `vibrant_neon_scifi` |
  | Ramps | `complex_ramps`, shown in file order as two halves, "Ramps 1" and "Ramps 2" |

Any error stops the whole file from loading. The message names the palette and its category, for example:
`Palette 'P' in 'A' has a colour 'red' that is not #RRGGBB.`

The unit test `CatalogTest.bundledPalettesLoadAndAreReadOnly` checks the bundled file. A bad file therefore fails the build, never the app.

## In the app

- **Mine** comes first. It always has **My Palette**, which starts empty, followed by the user's own palettes.
  - In your own palettes, the first empty slot adds the current colour, and a long press removes a colour.
  - **New** makes another palette.
  - The menu offers Import .gpl, Export .gpl and Delete. For My Palette, Delete is Clear.
  - An imported `.gpl` with more than 30 colours becomes several palettes, so no colour is lost.
- Built-in palettes are read-only. **Copy to Mine** makes an editable copy.
