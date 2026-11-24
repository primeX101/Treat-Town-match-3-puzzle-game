# Development notes

## Decisions

- Package / application ID: `com.adityamathur.treattown` (confirmed by owner, M0).
- Debug builds use the `.debug` suffix so they install next to the release build.
- Engine RNG is a custom SplitMix64 (`SeededRandom`) so seeds reproduce identically on
  every JVM/Android version (needed for the level bot and replayable bug reports).
- Java/Kotlin bytecode target: 17.
- Banned words anywhere in code, UI and store text: the two well-known franchise words
  listed in the original brief (see the M0 summary). Grep for them before every release.

## Toolchain versions (M0)

| Tool | Version |
|---|---|
| Gradle | 9.1.0 (8.14 cannot run on the JDK 25 bundled with Android Studio 2026.2) |
| Android Gradle Plugin | 8.13.0 |
| Kotlin | 2.2.20 |
| KSP | 2.2.20-2.0.3 |
| Hilt | 2.57.2 |
| Compose BOM | 2025.09.01 |
| AndroidX core-ktx | 1.17.0 |
| activity-compose | 1.11.0 |
| lifecycle | 2.9.4 |
| navigation-compose | 2.9.5 |
| DataStore | 1.1.7 |
| kotlinx.coroutines | 1.10.2 |
| kotlinx.serialization | 1.9.0 |
| core-splashscreen | 1.0.1 |
| JUnit | 5.13.4 |

Versions may be bumped when the project is first synced in Android Studio; this
table is updated each milestone.

## Milestone plan

- M1 engine · M2 playable board + 10 levels · M3 obstacles, map, lives, save/load
- M4 editor + level bot + 120 levels · M5 town meta, streaks, boosters
- M6 daily gifts, quests, piggy bank, events, notifications
- M7 game feel, tutorials, 9 languages, accessibility
- M8 billing, AdMob + UMP, Firebase, review/updates, shop · M9 release hardening

## Play Console product IDs (to be created in M8)

To be listed here in M8.
