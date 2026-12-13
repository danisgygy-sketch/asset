# Palette collection file (`muse-palettes` v1)

The built-in palettes ship as one UTF-8 JSON file:
`android/core/src/main/resources/app/muse/core/palettes.json`.
The palette generator writes this file. Muse reads only this format and never depends on how the generator works inside.

```json
{
  "format": "muse-palettes",
  "version": 1,
  "categories": [
    {
      "id": "manhwa-webtoon",
      "name": "Manhwa & Webtoon",
      "palettes": [
        { "id": "royal-romance", "name": "Royal romance", "colors": ["#F4D6CC", "#E8A0BF", "#80FFFFFF"] }
      ]
    }
  ]
}
```

## Rules

- `format` must be `"muse-palettes"` and `version` must be `1`.
- Categories show in file order. A category with no palettes is hidden. Planned categories (370 palettes):

  | Category | Palettes |
  |---|---|
  | Basic & Essentials | 30 |
  | Grayscale & Values | 20 |
  | Skin Tones & Portraits | 30 |
  | Manhwa & Webtoon | 40 |
  | Anime & Manga | 30 |
  | Nature & Landscapes | 30 |
  | Pastel & Aesthetic | 30 |
  | Dark, Gothic & Horror | 30 |
  | Vibrant, Neon & Sci-Fi | 30 |
  | Retro & Traditional Media | 30 |
  | Ramps 1 | 35 |
  | Ramps 2 | 35 |

- `id` is optional on both categories and palettes. When it is missing, Muse makes it from the name: lower case, with every run of other characters turned into `-`.
  - A palette's full id is `builtin:<category id>/<palette id>`.
  - Ids must be unique and should stay the same between generator runs, so a user's chosen palette survives an app update.
- `colors` holds 1 to 30 entries, `#RRGGBB` or `#AARRGGBB`. The `#` and the letter case are optional.
  - 30 is the 6 × 5 grid shown in the app.
  - Fewer than 30 leaves the remaining slots empty.
- Unknown fields are ignored, so the generator may add its own fields (for example `tags` or `source`).
- Names are cut to 40 characters.

Any error stops the whole file from loading. The message names the palette and category, for example:
`Palette 'P' in 'A' has a colour 'red' that is not #RRGGBB.`
The unit test `CatalogTest.bundledPalettesLoadAndAreReadOnly` checks the bundled file, so a bad file fails the build, never the app.

## In the app

- **Mine** comes first. It always has **My Palette**, which starts empty, followed by the user's own palettes.
  - In your own palettes, the first empty slot adds the current colour, and a long press removes a colour.
  - **New** makes another palette.
  - The menu offers Import .gpl, Export .gpl and Delete. For My Palette, Delete is Clear.
  - An imported `.gpl` with more than 30 colours becomes several palettes, so no colour is lost.
- Built-in palettes are read-only. **Copy to Mine** makes an editable copy.
