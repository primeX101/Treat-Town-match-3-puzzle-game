# Development notes

## Decisions

- Package / application ID: `com.adityamathur.treattown` (confirmed by owner, M0).
- Debug builds use the `.debug` suffix so they install next to the release build.
- Engine RNG is a custom SplitMix64 (`SeededRandom`) so seeds reproduce identically on
  every JVM/Android version (needed for the level bot and replayable bug reports).
- Java/Kotlin bytecode target: 17.
- Banned words anywhere in code, UI and store text: the three words listed in the
  original brief (a sweet, a smash, a long story). Grep for them before every release.

## Engine rules (`:core:match3`, M1)

Where the brief left room for interpretation, the engine does this:

- **Matches:** 3+ in a row/column and 2x2 squares. Runs and squares sharing a cell are one
  group. Priority: Rainbow Swirl (5-line) > Bomb (L/T, a row and a column crossing) >
  Kite (square) > Rocket (4-line).
- **Rocket direction:** a horizontal 4-match makes `ROCKET_H`, which clears its **row**;
  vertical makes `ROCKET_V`, which clears its column.
- **Where specials appear:** at the swapped tile if it is in the group, otherwise the
  bomb junction / middle of the 5-line / bottom-left of the square / 2nd cell of the 4-line.
  Never on top of an existing special.
- **Valid swaps:** must make a match, swap two specials, or include a Rainbow Swirl.
  A single rocket/bomb/kite swapped with a plain tile still needs a match.
- **Bomb:** 3x3 blast, stays on the board "armed", falls with gravity, then a second
  3x3 blast after the next gravity step. Bomb+Bomb does the same at 5x5.
- **Kite:** hits its 4 neighbours, then flies to a random tile of a goal colour
  (`kiteTargetColors`), otherwise any tile. Obstacles become the first choice in M3.
  Kite+Kite: the carried kite repeats the move at the target (two flights).
  Kite+Bomb: the carried bomb blasts twice at the target.
- **Rainbow Swirl** hit by another special (not swapped) clears the most common colour.
  Rainbow+Rocket gives each converted tile a random rocket direction.
- **Combo centre** is the cell the player dragged onto.
- **Spawns:** new tiles never form a match only among themselves (no free gifts falling
  from the sky), but they may complete a match with tiles already on the board, which
  keeps cascades possible. Initial boards and shuffles have no matches at all.
- **Shuffle:** tries random rearrangements, then recolouring plain tiles, and as a last
  resort (tiny boards) turns one tile into a Rainbow Swirl so a move always exists.
- **Score:** 20 points per cleared tile x cascade depth, plus a bonus per special created
  (Rocket 60, Kite 80, Bomb 100, Rainbow 200).
- **Hammer booster** is `useHammer(pos)` in the engine; Hand Swap and Shuffle boosters
  come in M5.
- **Save/restore:** `snapshot()` gives a serializable `EngineSnapshot` (board, RNG state,
  score). Restoring and replaying the same moves gives identical results.
- **Text layout format** for tests and the level editor is documented in `BoardParser`.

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
