# Phase 2: closed beta quality

Source: PRD §13 Phase 2 and the README status table. The goal is for a beta tester's drawing, poster and video work to feel solid, and for an agent's multi-step work to be safe to undo.

**Primary metric:** a tester completes the three PRD §8.5 demo tasks (poster, 15 s video, emblem drawing) on their own phone with no crash and no lost work.
**Baseline:** not measured yet. Nothing has run on a real device so far (see "Blocked" below).

## Impact / effort

| | Low effort | High effort |
|---|---|---|
| **High impact** | 1. Agent transactions (undo a whole multi-step AI task) · 2. Incremental drawing render · 3. Pinch to resize/rotate in Studio | 4. Real-time video playback with sound · Export reliability on many devices (needs devices) |
| **Low impact** | Free color picker, more fonts | Cloud sync, tablet layouts (Phase 3) |

## Sequence

Each step ships on its own.

### 1. Agent transactions (brief): done, JVM test
- **Context:** PRD §8.5 says to "keep an undo/rollback boundary around a sequence of agent changes". Today "Undo last AI change" reverts only one tool call, while a poster task takes 5 to 10 calls.
- **Task:** add `projects_begin_agent_transaction(label)` and `projects_end_agent_transaction`.
  - Every change an agent makes between the two belongs to that transaction.
  - `projects_undo_last_agent_transaction` and the app's button revert the whole transaction, newest change first.
  - A transaction left open ends when the agent disconnects.
- **Constraints:**
  - Calls without a transaction behave exactly as today.
  - The user's own edits are never undone by this.
  - Refuse the undo if the user changed any touched project after the transaction.
- **Verify** with a JVM test:
  1. Begin, then make 3 changes across 2 projects, then end.
  2. One undo restores both projects.
  3. If a user edit happened afterwards, the undo is refused and nothing changes.

### 2. Incremental drawing render (brief): done, Robolectric equivalence test
- **Context:** every new stroke re-renders the whole painting (`shortcut:` in DrawingScreen). Large paintings get slower with each stroke.
- **Task:**
  - Keep one raster per drawing layer.
  - When the only change is strokes appended to a layer, draw just the new strokes onto that raster.
  - Anything else (undo, erase, reorder, opacity) rebuilds the layer.
- **Constraints:** the output must be pixel-identical to a full render.
- **Verify:**
  - A Robolectric test compares the cached composite with a full render after append, undo and erase.
  - Count the strokes actually drawn: it must be 1 per appended stroke.

### 3. Pinch to resize and rotate in Studio (brief): done, math test (gesture feel needs a device)
- **Context:** resizing is only possible with the Bigger/Smaller chips. Every design app on a phone uses two fingers for this (mobile-design skill: native gestures).
- **Task:**
  - With a layer selected, a two-finger gesture scales it around its centre and rotates it.
  - The layer previews live and commits once, when the fingers lift.
- **Constraints:**
  - One finger keeps today's behaviour: tap selects, drag moves with snapping.
  - Text scales its font size too.
- **Verify:**
  - Unit test of the pure transform math: scale and rotation around the centre.
  - The screen test still passes.

### 4. Real-time video preview (brief): done, builds; untested on a device
- **Context:** the preview is stills without sound.
- **Task:** play the timeline with Media3 `CompositionPlayer`, the same composition the exporter builds, so preview and export cannot disagree.
- **Constraints:**
  - Scrubbing still works.
  - Overlays come from the same `Overlays` class.
- **Verify:** on a device only, since Robolectric cannot decode video. The build must pass and the screen test must stay green.

## Blocked: device testing

There is no Android emulator in the cloud session: no `/dev/kvm`, and no virtualization in the CPU. Real-device verification needs one of these:
- **The user's phone:** install the debug APK from CI and report what breaks.
- **A computer with Android Studio**, attached to the session through Remote Control. Claude can then run `adb`, an emulator and instrumented tests there.

## Out of scope for Phase 2

- Cloud sync.
- Templates.
- Keyframes.
- Tablet layouts.
- Phone-to-PC MCP connection.
