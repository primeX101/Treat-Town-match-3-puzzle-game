# Treat Town: Match 3 Puzzle

Offline-first match-3 puzzle game for Android (Google Play). Lily inherits her
grandmother's run-down dessert town and restores it district by district.

- Application ID: `com.adityamathur.treattown` (debug builds add `.debug`)
- Kotlin, Jetpack Compose (Material 3), single Activity, portrait and landscape, full screen
- minSdk 24, targetSdk 36, compileSdk 36

## Status

| Milestone | Scope | State |
|---|---|---|
| M0 | Project skeleton, modules, git, docs | Done |
| M1 | `:core:match3` engine: matches, specials, combos, cascades, shuffle | Done |
| M2 | Playable board, animation pipeline, goals, moves, win/fail, 10 levels | Done |
| M3 | Obstacles, hints, level-start/win/fail flow, level map, save/load, lives | Done |
| M4 | Debug level editor, difficulty bot, 120 tuned levels | Done |
| M5 | Town restoration meta, story, win streaks, boosters | Done |
| M6 | Daily gifts, quests, piggy bank, Remote Config events, notifications | Done |
| M7 | Game feel, tutorials, 9 languages, accessibility, full Settings | Done |
| M8 | Billing, AdMob + UMP, Firebase, In-App Review/Updates, Shop | Done |
| M9 | Release hardening, signing, Play Store checklist | Done |
| 1.1 | Auto-rotate, Time Rush, Daily Challenge, trophies, bug fixes | Done |

Engine rules and design decisions: `docs/NOTES.md` → "Engine rules".

## Modules

| Module | Type | Purpose |
|---|---|---|
| `:app` | Android app | Navigation, DI root, ads, billing, analytics, notifications |
| `:core:match3` | Pure Kotlin/JVM | Deterministic match-3 engine (no Android imports), JUnit 5 |
| `:core:data` | Android library | DataStore persistence (progress, currencies, inventory, timers) |
| `:feature:game` | Android library | Compose Canvas board rendering + animation |
| `:feature:meta` | Android library | Town restoration, level map, events, quests |
| `:tools:levelbot` | Kotlin/JVM app | Difficulty bot that plays levels and writes `tools/levelbot/output/difficulty.csv` |

## Requirements (one-time setup)

1. Install **Android Studio** (latest stable). It bundles a JDK (JBR 25 in 2026.2) and the SDK manager.
2. In Android Studio: *Settings → Languages & Frameworks → Android SDK*, install
   **Android 16 (API 36) SDK Platform** and **Build-Tools 36**.
3. Open the `TreatTown` folder (*File → Open*). Android Studio creates
   `local.properties` with your `sdk.dir` (this file is git-ignored).

Command-line builds need `JAVA_HOME` pointing at a JDK 17+, e.g. Android Studio's JBR at
`C:\Program Files\Android\Android Studio\jbr` on Windows. The first build downloads all
dependencies and can take 15+ minutes.

## Build and test

```powershell
./gradlew assembleDebug                 # build the debug APK
./gradlew :core:match3:test             # engine unit tests (JUnit 5)
./gradlew test                          # all JVM unit tests
./gradlew installDebug                  # install on a connected device/emulator
./gradlew :tools:levelbot:run           # difficulty bot: 200 games per level -> tools/levelbot/output/difficulty.csv
./gradlew :tools:levelbot:run --args="tune"   # re-tune moves and stars, rewrites level files
```

## Release (fully wired in M9)

```powershell
./gradlew bundleRelease                 # R8 + resource shrinking -> app/build/outputs/bundle/release/
```

Signing: keystore path and passwords will be read from `local.properties`
(never committed). M9 documents the exact keys.

## Secrets policy

Never commit: keystores (`*.jks`, `*.keystore`), passwords, `google-services.json`,
production AdMob unit IDs. They live in `local.properties` or
`~/.gradle/gradle.properties`. `.gitignore` already excludes them.

## Manual steps you will do yourself (details arrive with each milestone)

- **M8 Firebase:** create a Firebase project, add Android app `com.adityamathur.treattown`
  (and `.debug`), download `google-services.json` into `app/`.
- **M8 AdMob:** create the AdMob app + ad units; put IDs in `local.properties`.
- **M8 Play Console:** create in-app product IDs listed in `docs/NOTES.md`.
- **M9 Signing:** create an upload keystore and enroll in Play App Signing.

## Library versions

See `gradle/libs.versions.toml` (single source of truth) and `docs/NOTES.md`.

## Run on an emulator (Windows, command line)

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd TreatTown_API35 -gpu swiftshader_indirect
./gradlew installDebug
```

Or press Run in Android Studio. The app installs as "Treat Town" (`com.adityamathur.treattown.debug`).
