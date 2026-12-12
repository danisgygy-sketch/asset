# ADR-003: Versioned JSON project format with vector strokes

**Date:** 2026-12-12 · **Status:** Proposed

## Context
Projects must reopen as editable (PRD §6.3: 100%), survive app updates, and be readable by agents.

## Decision
- Each project is one JSON file `projects/<id>.json` with `formatVersion`, written atomically
  (temp file, then rename) so a crash never leaves a half-written project.
- Drawing layers store **strokes** (points with pressure, color, size, opacity, erase flag), not bitmaps.
  The app rasterizes and caches them. Bitmaps (imported images, flattened layers) are referenced by asset ID.
- Studio layers store typed objects (text, shape, image) with position, size, rotation and opacity.
- Heavy media lives in the asset library (`assets/<id>.<ext>` + metadata), referenced by ID.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| JSON + vector strokes (chosen) | Small, diffable, fully editable, agent-readable, cheap undo | Replaying many strokes is slow without a raster cache |
| Raster layers as PNG files | Fast open for heavy paintings | Large files, undo needs bitmap copies (the web prototype hit this) |
| SQLite | Partial writes, queries | More machinery than an MVP needs |

## Consequences
- Paintings with very many strokes will need per-layer raster caches and a "flatten layer" command (P1).
- `formatVersion` plus migrations are required on every format change.
