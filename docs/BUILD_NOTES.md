# Build notes

- **Black screen after an Android build.** A desktop (Linux) build made after an Android build can come out ~3.7 MB smaller (109 MB instead of 113 MB) and render nothing (`Render Graph Execution error` in the log). Cause: stale shader/player caches. Fix: delete `Library/PlayerDataCache/Linux*` and `Library/ShaderCache*`, then rebuild. The correct build is ~113 MB and logs no `SMOKE-ERR`.
- **`preloadedAssets` in `ProjectSettings.asset`** must stay `[]` in git. Unity adds the Input System actions asset to it *during* a build and removes it afterwards (also black screen when left in). `BuildTools.Build` clears it; never commit it while a build is running, and do not kill a build mid-way.
- **Android build in this sandbox.** Maven Central answers 429 and Gradle does not trust the proxy CA by default. The working setup lives outside the repo: `~/.gradle/gradle.properties` (trustStore + proxy) and `~/.gradle/init.d/mirror.gradle` (redirects Maven Central to Google's mirror).
- `Assets/Settings/Mobile_RPAsset.asset` is rewritten by Android builds; `git checkout` it instead of committing the change.
- Smoke player: `Build/linux/sf.x86_64 -sfsmoke` with `SF_SHOTS=<dir>` (and `SF_AIONLY=1`) under `xvfb-run`.
