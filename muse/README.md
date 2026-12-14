# Muse

Muse is an Android app that combines a drawing studio and a design studio. An AI agent can drive it over MCP, the same way the Godot and Blender MCP plugins work. Product spec: [docs/PRD.md](docs/PRD.md). Design: [docs/architecture.md](docs/architecture.md), [docs/data-model.md](docs/data-model.md), [docs/adr/](docs/adr).

```
android/core      pure Kotlin: project model, stores, every command (the tool catalog), undo
android/adapter   pure Kotlin: loopback TCP server (127.0.0.1:47615) with a pairing token
android/app       Jetpack Compose app: Home, Drawing, Studio (poster), Video, AI agent screens; renderer; Media3 export; foreground service
bridge            Node.js MCP stdio server that runs in Termux and forwards tools to the app
```

## Status (v1.0.8)

Drawing (about 230 brushes, blend modes, layer masks, rulers, liquify, PSD export), comics and webtoons (panels,
screentone, balloons, SFX), posters (templates, typography, curved and gradient text, looks, PDF print) and video (multi-track,
keyframes on overlays and clips, speed curves, 13 transitions, captions, beat markers and beat edits, 720p–4K export). Every
feature is also an MCP tool. Feature gap tables: [docs/specs/drawing-gap.md](docs/specs/drawing-gap.md).

For agents that illustrate, there are higher-level tools: smooth inked strokes (`smooth`, `autoWeight`),
`projects_batch`, `returnPreview`, zoomed previews with a coordinate grid, `drawing_inspect`, `drawing_auto_flat`
(flats from line art) and `drawing_shade` (form shadows and rim light from a light direction). There is also a
Claude Code skill, [skills/manhwa-development](skills/manhwa-development/SKILL.md), with reference pictures, guides and
tool recipes. Install it on the phone with **AI agent → Drawing skill**.

**Checked by tests, not yet on a real phone.** The JVM tests (core, adapter, bridge end to end) and the Robolectric pixel and
screen tests pass. Only a device can show real video decode and MP4 export, touch and stylus feel, and the R8-shrunk release.

## Try it on a phone

Panduan lengkap berbahasa Indonesia (Termux dan proot Debian): [PANDUAN-HP.md](PANDUAN-HP.md).

1. Install the APK (release build: see [docs/release.md](docs/release.md)). Allow installs from your file manager.
2. Install [Termux](https://f-droid.org/packages/com.termux/) from F-Droid, and Claude Code in it:
   `pkg install nodejs && npm install -g @anthropic-ai/claude-code`.
3. In Muse open **AI agent**, turn on **Allow AI agent**, tap **Copy setup command** and paste it in Termux. It installs
   Node, downloads the bridge from Muse itself (`127.0.0.1:47615/muse-bridge.mjs`, no repo or npm needed) and pairs it;
   it ends with `OK: connected to Muse`.
4. Tap **Copy Claude Code command** and paste it (`claude mcp add muse -- node ~/muse-bridge.mjs`), then run `claude`.
5. Put Muse and Termux side by side in split screen and ask, e.g. *"make a 4:5 poster for a night show with a drawn moon"*.

Full guide, other MCP clients and troubleshooting: [docs/mcp-setup.md](docs/mcp-setup.md).

Safety notes:
- The setup command holds the pairing token. Anyone holding it can edit your projects while the agent switch is on.
- **New token** cuts off old pairings (and copies the new pairing command).
- **Read-only** lets the agent look at projects but not change them.
- **Undo AI** reverts the agent's newest task as a whole.

## Build and test

You need JDK 17+ and the Android SDK (`ANDROID_HOME`, platform 36). Node 18+ is only needed for the bridge.

```sh
cd android
./gradlew :core:test :adapter:test        # model, commands, undo, agent server (+ bridge e2e when bridge/node_modules exists)
./gradlew :app:testDebugUnitTest          # Robolectric: renderer pixel tests and screen tests (screenshots in app/build/screenshots)
./gradlew :app:assembleDebug              # APK at app/build/outputs/apk/debug/app-debug.apk

cd ../bridge && npm install && npm test   # rebuilds the shipped single-file bridge, then tests source and bundle
```

What the automated tests do not cover:
- Real devices: touch feel, stylus pressure, performance on large canvases.
- Dialog-driven flows (New project, Add text), which Robolectric cannot settle.

Check those by hand on a phone.
