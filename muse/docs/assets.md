# Bundled assets: sources and licences

Every third-party file Muse ships is listed here, with its source and licence. All of them are free to use and redistribute in an app.
Each licence text that must travel with the files ships alongside them in the APK (for example `app/src/main/assets/fonts/LICENSES.txt`).

## Fonts (`app/src/main/assets/fonts/<id>.ttf`)

These fonts are used unmodified, from [google/fonts](https://github.com/google/fonts). The ids are listed in `BUNDLED_FONTS` (core `Tools.kt`).

- The same fonts serve poster text in Creative Studio, video titles and comic balloons.
- The AI reaches them through the `font` argument.

| Id | File | Licence |
|---|---|---|
| `bangers` | Bangers-Regular.ttf | SIL OFL 1.1 |
| `comic-neue` | ComicNeue-Regular.ttf | SIL OFL 1.1 |
| `patrick-hand` | PatrickHand-Regular.ttf | SIL OFL 1.1 |
| `permanent-marker` | PermanentMarker-Regular.ttf | Apache 2.0 |
| `luckiest-guy` | LuckiestGuy-Regular.ttf | Apache 2.0 |
| `gochi-hand` | GochiHand-Regular.ttf | SIL OFL 1.1 |
| `caveat` | Caveat[wght].ttf | SIL OFL 1.1 |
| `bubblegum` | BubblegumSans-Regular.ttf | SIL OFL 1.1 |
| `architects-daughter` | ArchitectsDaughter-Regular.ttf | SIL OFL 1.1 |
| `bebas-neue` | BebasNeue-Regular.ttf | SIL OFL 1.1 |
| `anton` | Anton-Regular.ttf | SIL OFL 1.1 |
| `oswald` | Oswald[wght].ttf | SIL OFL 1.1 |
| `montserrat` | Montserrat[wght].ttf | SIL OFL 1.1 |
| `poppins` | Poppins-Regular.ttf | SIL OFL 1.1 |
| `playfair` | PlayfairDisplay[wght].ttf | SIL OFL 1.1 |
| `lobster` | Lobster-Regular.ttf | SIL OFL 1.1 |
| `pacifico` | Pacifico-Regular.ttf | SIL OFL 1.1 |
| `dancing-script` | DancingScript[wght].ttf | SIL OFL 1.1 |
| `righteous` | Righteous-Regular.ttf | SIL OFL 1.1 |
| `bungee` | Bungee-Regular.ttf | SIL OFL 1.1 |
| `abril-fatface` | AbrilFatface-Regular.ttf | SIL OFL 1.1 |
| `creepster` | Creepster-Regular.ttf | SIL OFL 1.1 |
| `press-start` | PressStart2P-Regular.ttf | SIL OFL 1.1 |
| `special-elite` | SpecialElite-Regular.ttf | Apache 2.0 |
| `lora` | Lora[wght].ttf | SIL OFL 1.1 |
| `archivo-black` | ArchivoBlack-Regular.ttf | SIL OFL 1.1 |
| `fredoka` | Fredoka[wdth,wght].ttf | SIL OFL 1.1 |
| `do-hyeon` | DoHyeon-Regular.ttf | SIL OFL 1.1 |
| `black-han-sans` | BlackHanSans-Regular.ttf | SIL OFL 1.1 |
| `nanum-pen` | NanumPenScript-Regular.ttf | SIL OFL 1.1 |
| `jua` | Jua-Regular.ttf | SIL OFL 1.1 |

## Brush textures (`app/src/main/assets/textures/<name>.jpg`)

These are seamless grey tiles, 512 px each. Light parts take paint.

- **Source:** [ambientCG](https://ambientcg.com), CC0 1.0 (public domain), so no attribution is required. They are credited here anyway.
- **How they were made:** each tile is the material's displacement (height) map, made seamless, with a high-pass filter applied and its contrast stretched.
- **Paper, canvas and linen** are softened, so paint still covers their darkest parts by about 40%.
- **Code fallback:** `builtin:<name>` uses the file when the app has one. Otherwise it uses the code-drawn texture.

| File | ambientCG asset |
|---|---|
| paper | Paper001 |
| cold-press | Paper002 |
| crumpled | Paper003 |
| kraft | Paper004 |
| canvas | Fabric019 |
| linen | Fabric045 |
| burlap | Fabric061 |
| mottled | Concrete034 |
| rough | Concrete047A |
| plaster | Plaster001 |
| stone | Plaster004 |
| wood | Wood049 |
| leather | Leather026 |
| marble | Marble012 |

## Library packs (`app/src/main/assets/library/`)

`library/index.json` lists every file as a `BundledAsset`: id, name, pack, path, type and size.

- **Copying into the Library:** `MuseApplication.seedPacks()` copies the files in on a background thread when the app starts.
  - Ids are stable, so this happens once per file, and a project that uses a sticker keeps working after a restore.
  - A file that fails to copy is tried again on the next start.
- **Where they show:** the files carry `Asset.pack`. The Library and the picture picker show them under their own chips (Stickers, Comic, Backgrounds), not among the user's files.
- **Backups:** the files are left out of backups, because every install has them.
- **AI:** `assets_search` filters them with `pack`.

| Pack | Files | Source | Licence |
|---|---|---|---|
| `stickers` | 429 emoji, 256 px PNG | [Twemoji](https://github.com/jdecked/twemoji) 15, rendered from SVG | CC-BY 4.0: credit shown in Settings → Credits & licences; licence text in `library/LICENSE-TWEMOJI.txt` |
| `comic` | 25 marks: focus/speed lines, bursts, anger vein, sweat drops, blush, gloom, glints, !/?, screentones, panel frames | Made for Muse (drawn by a script, then shipped as files) | Muse's own |
| `backgrounds` | 31 colour surfaces, 1024 px JPEG: paper, kraft, marble, onyx, travertine, wood, parquet, concrete, plaster, linen, canvas, felt, velvet, leather, cardboard | [ambientCG](https://ambientcg.com) colour maps | CC0 1.0 |
| `doodles` | 28 hand-drawn people, 640 px transparent PNG (also used on Home's empty screens) | [Open Doodles](https://www.opendoodles.com) by Pablo Stanley, rendered from SVG | CC0 1.0 |

The credits and licence texts are in the app under Settings → **Credits & licences** (`assets/licenses/CREDITS.txt`, together with the fonts' and Twemoji's licences).

## Manhwa Development skill (`skills/manhwa-development/`, packed into `assets/bridge/manhwa-development.tgz` at build)

| Files | Source | Licence |
|---|---|---|
| `images/*.png` | Drawn for Muse by `tools/make_figures.py` | CC0 1.0 |
| `images/bridgman/*.jpg` | G. B. Bridgman, *Constructive Anatomy* (1920), Cornell scan, https://archive.org/details/cu31924014504371 | Public domain |
| `SKILL.md`, `references/*.md` | Written for Muse; video and article links only | CC0 1.0 |
