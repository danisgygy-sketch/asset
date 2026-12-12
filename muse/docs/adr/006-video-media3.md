# ADR-006: Media3 Transformer for video editing and export

**Date:** 2026-12-12 · **Status:** Proposed (needs a device spike)

## Context
PRD §8.4 needs trim, split, overlays, audio and MP4 export on mid-range phones (§11).

## Decision
Use Jetpack Media3 (`Transformer` for export, `ExoPlayer` for preview) behind a `studio-video` module.
The timeline model (tracks, clips, in/out points) lives in `core` and is tested on the JVM; only
playback and export touch Media3.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| Media3 (proposed) | Official, hardware codecs, overlays and composition support | API still evolving; needs device testing |
| FFmpeg (ffmpeg-kit) | Very flexible | Large APK, licensing, slower without hardware encoders; ffmpeg-kit is retired |
| MediaCodec directly | Full control | Months of work |

## Consequences
- Phase 0 spike on the owner's phone: 1080p 30 fps export of a 15 s clip with one overlay; record time and memory.
- Video is not in the first skeleton; the command API reserves the `studio_` video tools.
