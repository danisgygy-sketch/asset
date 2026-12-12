# Muse

Muse is an Android app that combines a drawing studio and a design studio. An AI agent can drive it over MCP, the same way the Godot and Blender MCP plugins work. Product spec: [docs/PRD.md](docs/PRD.md). Design: [docs/architecture.md](docs/architecture.md), [docs/data-model.md](docs/data-model.md), [docs/adr/](docs/adr).

```
android/core      pure Kotlin: project model, stores, every command (the tool catalog), undo
android/adapter   pure Kotlin: loopback TCP server (127.0.0.1:47615) with a pairing token
android/app       Jetpack Compose app: Home, Drawing, Studio, AI agent screens; renderer; foreground service
bridge            Node.js MCP stdio server that runs in Termux and forwards tools to the app
```

## Try it on a phone

1. Get the APK:
   - Download the `muse-debug-apk` artifact from the latest **Muse** run in the repo's GitHub Actions tab, or
   - Build it yourself (see below).
2. Install it. Allow installs from your browser or file manager.
   - Each CI run signs with a fresh debug key. If Android refuses an update, uninstall Muse first. That deletes its projects, so export anything you want to keep.
3. In Muse, open **AI agent** and turn on **Allow AI agent**. Then tap **Copy pairing command**.
4. In Termux, or inside proot Debian/Ubuntu:
   ```sh
   pkg install nodejs git        # in proot: apt install nodejs npm git
   git clone <this repo> && cd <repo>/muse/bridge
   npm install && npm install -g .
   muse-bridge pair <token>      # paste the copied command; prints OK when Muse answers
   muse-bridge doctor            # checks the connection at any time
   claude mcp add muse -- muse-bridge
   ```
5. Put Muse and Termux side by side in split screen, then ask the agent something like *"make a 4:5 poster for a night show with a drawn moon"*.

Safety notes:
- The token is a secret. Anyone holding it can edit your projects while the agent switch is on.
- **New token** cuts off old pairings.
- **Read-only** lets the agent look at projects but not change them.
- **Undo last AI change** reverts the agent's newest change.

## Build and test

You need JDK 17+ and the Android SDK (`ANDROID_HOME`, platform 36). Node 18+ is only needed for the bridge.

```sh
cd android
./gradlew :core:test :adapter:test        # model, commands, undo, agent server (+ bridge e2e when bridge/node_modules exists)
./gradlew :app:testDebugUnitTest          # Robolectric: renderer pixel tests and screen tests (screenshots in app/build/screenshots)
./gradlew :app:assembleDebug              # APK at app/build/outputs/apk/debug/app-debug.apk

cd ../bridge && npm install && npm test   # bridge unit tests
```

What the automated tests do not cover:
- Real devices: touch feel, stylus pressure, performance on large canvases.
- Dialog-driven flows (New project, Add text), which Robolectric cannot settle.

Check those by hand on a phone.
