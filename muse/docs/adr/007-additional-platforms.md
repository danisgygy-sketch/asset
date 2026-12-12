# ADR-007: Additional platforms (deferred until there is usage data)

**Date:** 2026-12-12 · **Status:** Proposed. Revisit after the closed beta.

## Context
PRD §13 Phase 3 lists "additional platforms based on usage data". There is no usage data yet: nothing has shipped, and the PRD keeps data on the device with no telemetry.

What could be reused today:
- `core` (model, tools, undo, templates, effects math, backup format) and `adapter` (the MCP socket server) are pure Kotlin/JVM (ADR-002).
- `app` is Android-only. It covers Compose UI, the `android.graphics` renderer and Media3 video.

## Decision
Build nothing for other platforms now. If the beta shows real demand, the order is:

1. **Desktop (Windows/macOS/Linux) with Compose Multiplatform.** It reuses `core` and `adapter` unchanged, and the agent can run on the same machine with a stdio bridge (the original Godot/Blender pattern). Two things are new:
   - a renderer on Skia/Skiko, the same engine as `android.graphics`;
   - video export (FFmpeg or the JavaCV bindings).
2. **iPad with Compose Multiplatform for iOS.** This only makes sense if desktop works and the beta asks for Apple Pencil. It needs:
   - `core` moved from JVM to Kotlin Multiplatform (replace `java.io.File`, `java.util.zip` and `UUID`);
   - AVFoundation for video;
   - an on-device agent story. Termux has no equivalent on iOS, so the agent would be remote.

A web version is not planned. Kanvas, the browser prototype, already showed the idea. A real web app would need a backend for the agent connection, which the PRD rules out.

## Alternatives Considered
| Option | Pros | Cons |
|---|---|---|
| Wait for data (chosen) | No speculative work; the beta decides | Slower if demand is high |
| Desktop now | Big screens, keyboard, the agent nearby | No evidence anyone needs it; a second renderer to keep pixel-identical |
| Flutter/React Native rewrite | One UI codebase | Throws away the working Compose app and the JVM core |

## Consequences
- Keep `core` free of Android imports (already enforced by the module setup), so a later move to Multiplatform stays cheap.
- The `.muse.zip` backup (Phase 3) is the cross-platform file format. A future desktop app should read it first.
- Signal to watch in the beta survey: "Would you use Muse on a computer or a tablet?" Count it alongside the device each tester used.
