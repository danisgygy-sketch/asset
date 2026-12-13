# Release builds

`./gradlew :app:assembleRelease` gives `app/build/outputs/apk/release/app-release.apk`: R8-shrunk (Muse's own classes are
kept whole, see `app/proguard-rules.pro`), version 1.0.0 (versionCode 100).

## Signing key

The key never goes in the repo (`*.jks`, `*.keystore` and `keystore.properties` are git-ignored). Make one once, for
example in Termux (`pkg install openjdk-17`) or on a computer:

```sh
mkdir -p ~/.muse
keytool -genkeypair -v -keystore ~/.muse/muse-release.jks -alias muse -keyalg RSA -keysize 4096 -validity 10000
```

Then write `~/.muse/keystore.properties` (or point `MUSE_KEYSTORE_PROPERTIES` at another file):

```properties
storeFile=/home/you/.muse/muse-release.jks
storePassword=...
keyAlias=muse
keyPassword=...
```

Without it the release is signed with the machine's debug key (Gradle logs a warning): fine for personal sideloading,
but every machine has a different debug key, so Android refuses to update across machines.

**Back the keystore and passwords up.** An installed app can only be updated with the same key; losing it means
uninstalling (and losing projects that were not backed up with Home → Back up).

## Checklist

1. `./gradlew :core:test :adapter:test :app:verifyRoborazziDebug` and `cd bridge && npm test` (rebuilds the bridge bundle).
2. Bump `versionCode`/`versionName` in `app/build.gradle.kts` and `version` in `bridge/package.json`.
3. `./gradlew :app:assembleRelease`, install over the previous version, and try: open a project, export a PNG and an
   MP4, run the Termux setup command and one agent call.
