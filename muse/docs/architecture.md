# Project Muse: Technical Architecture

Version 0.1 · 12 December 2026 · Status: proposed (for product-owner review)

This document answers PRD §16 steps 1–3: the review of the PRD, the architecture, and the
document data model. Decisions with lasting consequences each have an ADR in `adr/`.

## 1. PRD review: assumptions, contradictions, gaps

| # | Finding | Where | Proposed resolution |
|---|---|---|---|
| R1 | **The primary MCP setup is the same phone, not a laptop.** The product owner runs Claude Code / Antigravity inside Termux (proot Debian/Ubuntu) in split screen next to the app. §9.3 treats "client on a computer" as the main case. | §9.3 | Same-device loopback is the MVP transport; LAN pairing becomes P1. See ADR-004. |
| R2 | **Loopback is not private on Android.** Every installed app can connect to `127.0.0.1`. "Bind locally" (§9.4) alone does not protect projects. | §9.4 | Loopback **plus** a pairing token, even on the same device (ADR-004). |
| R3 | **Tool names with dots are invalid for Claude.** Claude tool names must match `^[a-zA-Z0-9_-]{1,64}$`; `projects.list` would be rejected. | §8.5 | Use underscores: `projects_list`, `studio_add_text_layer`. |
| R4 | **Undo is both MVP and Phase 2.** §8.2 lists undo/redo as P0 and acceptance criterion 7 needs agent rollback, but the roadmap puts "undo/redo and AI transaction rollback" in Phase 2. | §8.2, §12, §13 | Undo/rollback is Phase 1: the command model depends on it, and retrofitting it is expensive. |
| R5 | **MCP video is both MVP and Phase 2.** Acceptance criterion 6 needs an MCP-built video timeline; the roadmap adds the video MCP tools in Phase 2. | §12, §13 | Product decision needed (open question Q1 below). |
| R6 | **`drawing.set_brush` makes the API stateful.** A hidden "current brush" means a call's result depends on earlier calls, which agents get wrong. | §8.5 | Drop `set_brush`; `drawing_draw_stroke` carries color, size and opacity in each call. |
| R7 | **App lifecycle.** When the user leaves the app (not split screen), Android may stop it and the adapter with it. | §9 | Adapter runs in a foreground service while an agent is connected (P0 for beta, ADR-004). |
| R8 | **The app cannot write the token where Termux can read it.** Godot's bridge reads the token from disk; on Android the app's files are private. | §9.4 | The app shows a one-tap "copy pairing command"; the user pastes it into Termux once (ADR-004). |
| R9 | **Video cannot be verified in CI.** Media3 Transformer needs real codecs; emulators and JVM tests do not prove export works on mid-range phones. | §10, §11 | Video slice is tested on the owner's device; CI covers the timeline model only. |
| R10 | Asset references vs copies are left open ("asset reference or rendered copy"). | §8.1 | Projects reference assets by ID; Drawing artwork is published to the library as a rendered PNG with a back-link to its source project (data-model.md). |

### Open questions for the product owner

1. **Q1 (R5):** Is an MCP-built video timeline required for closed beta, or is the MCP poster enough?
2. **Q2:** Minimum Android version and device class? The skeleton assumes Android 8.0 (API 26) and 3 GB RAM.
3. **Q3:** Should read-only mode be the default when an agent first pairs?

## 2. System context

```
┌─────────────────────────── Android phone ───────────────────────────┐
│                                                                     │
│  Termux (proot Debian/Ubuntu)            Muse app (APK)             │
│  ┌──────────────────────┐               ┌─────────────────────────┐ │
│  │ Claude Code / other  │               │ UI (Jetpack Compose)    │ │
│  │ MCP client           │               │   Drawing · Studio      │ │
│  │        │ stdio        │               │        │ same commands  │ │
│  │ muse-bridge (Node)   │── TCP ───────▶│ MCP Adapter (loopback)  │ │
│  │  MCP server          │ 127.0.0.1     │        │                │ │
│  └──────────────────────┘ + token       │ Command API (core)      │ │
│                                          │   ├ Drawing engine      │ │
│                                          │   ├ Studio engine       │ │
│                                          │   ├ History / undo      │ │
│                                          │   └ Project store       │ │
│                                          └─────────────────────────┘ │
└─────────────────────────────────────────────────────────────────────┘
```

The pattern is the one used by Godot MCP Toolkit and Blender MCP. A plugin inside the editor
opens a localhost socket. A separate MCP server process speaks MCP to the AI client and
forwards tool calls over that socket. The editor executes them with its own domain services.

## 3. Modules

| Module | Kind | Owns | Depends on |
|---|---|---|---|
| `core` | Pure Kotlin (JVM) | Document model, commands, validation, history/undo, operation log, project store, tool catalog | kotlinx-serialization |
| `adapter` | Pure Kotlin (JVM) | Loopback TCP server, pairing token check, read-only mode, JSON-lines protocol | `core` |
| `app` | Android (Compose) | Screens, touch input, Android renderer, PNG export, foreground service | `core`, `adapter` |
| `bridge` | Node.js ≥18, plain JavaScript (ESM) | MCP stdio server; tool list fetched from the app; pairing config | `@modelcontextprotocol/sdk` |

Rules:

- **One command path.** The UI and the adapter both call `CommandApi.call(tool, args, actor)`.
  There is no agent-only shortcut, so anything the agent does a user can also do, and undo works the same.
- **The app is the source of truth for tools.** The bridge has no tool list of its own. It asks the
  app (`app_get_capabilities`) and forwards. New tools ship with the APK only.
- `core` and `adapter` have no Android imports, so they are unit-tested on the JVM in CI.
- Video (`studio-video`, Media3) is a later module behind the same command API.

## 4. Command model

- A **command** is a tool name plus JSON arguments, validated against limits before anything changes.
- Every successful write is one **history entry**: `{seq, projectId, tool, actor, before, after}`.
  Documents are immutable data classes, so `before`/`after` share structure and are cheap.
- `actor` is `user` or `agent:<sessionId>`. `projects_undo_last_agent_transaction` reverts the newest
  entry made by an agent; the user's own undo reverts the newest entry of either actor.
- Results always say what changed: `{ok, projectId, changed: [ids], result}`; errors say why and change nothing.
- Writes are serialized through one lock; the UI observes state through a listener.

## 5. Security model (MVP)

| Threat | Control |
|---|---|
| Another app on the phone connects to the port | 256-bit pairing token required as the first message; constant-time compare; connection closed after one bad token |
| Remote network access | Server binds `127.0.0.1` only, never `0.0.0.0` |
| Agent damages work | Every write is undoable; agent writes are tagged; operation log readable by user and agent |
| Agent deletes data | No delete or overwrite tool in the MVP surface |
| Arbitrary code execution | None: tools are fixed, typed operations |
| Oversized payloads | Request lines capped at 1 MiB; stroke point counts and canvas sizes capped |
| User wants it stopped | Visible "agent connected" status; disconnect and token rotation in the app |
| Read access only | Read-only toggle rejects every write tool |

## 6. Testing strategy

- `core`: unit tests for every command, validation limit, undo path and store round-trip.
- `adapter`: JVM integration test over a real loopback socket (auth, read-only, errors).
- `bridge`: Node test against a fake adapter socket (tool listing and forwarding).
- `app`: assembled in CI; manual checklist on a real device (PRD §16.7). Instrumented UI tests are P1.
