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

## Playable board (M2)

- **Level files:** `app/src/main/assets/levels/level_XXXX.json`, parsed by `LevelSpec`
  (`:core:match3`). Fields: `id, rows, cols, colors, moves, goals, starScores[3],
  difficulty, layout (optional BoardParser rows: # hole, . random, or a pre-placed tile),
  spawnWeights, seed`. Goals so far: `COLLECT {color,count}` and `SCORE {points}`;
  `CLEAR_ALL` and `BRING_DOWN` arrive with obstacles in M3.
- `LevelFilesTest` validates every shipped level and requires a simple greedy bot to win
  the first 10 levels at least 90% of the time (currently 96–100%).
- **GameSession** wraps the engine: moves, goal counting (emits `GoalCollected` right after
  each `TilesCleared`), win/fail, stars, `addMoves` for the +5 offer, and the Treat Bonus
  (`TreatBonus` event, then one random rocket per leftover move, each fired).
- **Animation pipeline:** `BoardAnimator` (pure Kotlin, unit-tested) turns events into
  phases (swap, bounce, match, activation effect, clear, create, fall+spawn, shuffle,
  callout) driven by `withFrameNanos`. The Canvas reads plain visuals and redraws on a
  frame tick, with no recomposition per frame. Tile art is pre-rendered once per cell size.
  Cascade steps are separated by an 80 ms pause. The Treat Bonus plays at 3x and a tap skips it.
- **Sync rule:** the ViewModel versions the board. Each `Turn` carries from/to versions;
  if the UI's animator is on another version (rotation, process death), it resyncs to the
  current board instead of replaying. Input is locked until the UI reports the version
  it finished.
- **Process death:** the session snapshot (JSON, a few KB) is stored in `SavedStateHandle`
  after every move. Verified on an emulator with `am kill`.
- **To tune in M4:** star thresholds ignore the Treat Bonus, so 3 stars come too easily
  (level 1 scored 11k against a 3-star mark of 2k).
- **Emulator note:** the Android 16.1 (API 36.1) emulator image crashes in SurfaceFlinger
  on this PC. Use the `TreatTown_API35` AVD with `-gpu swiftshader_indirect`.

## Obstacles, flow, map, save/load, lives (M3)

- **Obstacle rules** (`:core:match3`, see `ObstacleTest`):
  - CRATE 1–3 layers, SYRUP, COOKIE JAR (default 3 layers) fill a cell (`Blocker`). They
    lose one layer per step when a match touches them or a special/hammer hits them.
  - CHAIN locks a tile: it cannot be swapped and does not fall. Matching it or hitting it
    breaks the chain and the tile stays.
  - FROSTING (1–2) sits under a tile and melts one layer each time a tile there is cleared.
  - SYRUP spreads onto one neighbouring plain tile after every player swap that did not
    damage any syrup. Invalid swaps and boosters never spread it.
  - GIFT BOX is a tile that never matches, cannot be hammered, falls normally and leaves
    the board when it reaches the lowest playable cell of its column. BRING_DOWN levels
    drop more boxes in from the top (at most 2 on the board at once).
  - Kites target obstacles first, then goal colours, then any tile.
- **Gravity with blockers:** each column is split into segments by blockers and chained
  tiles. Tiles fall straight down inside a segment, and new tiles drop in at the top of
  each segment (they appear to come out from under the blocker above). Level designers
  should keep this in mind.
- **Goals:** `CLEAR_ALL {obstacle}` counts the remaining layers of that obstacle (syrup can
  grow). `BRING_DOWN {count}` counts gift boxes that left the board.
- **Layout tokens** for obstacles: `X1..X3` crate, `~` syrup, `J1..J5` jar, `@` gift box,
  plus `/L` chain and `/F1` or `/F2` frosting modifiers (e.g. `P/L/F2`). See `BoardParser`.
- **Hints:** `GameSession.hint()` returns the engine's best-ranked move (combos, specials,
  goal colours, obstacles, gifts). The game pulses it after 5 s without input. The test bot
  uses the same ranking.
- **Lives** (`core:data/Lives.kt`, tested): max 5, +1 every 30 min. While the phone stays
  on, time comes from the boot clock, so changing the wall clock gives nothing. After a
  reboot wall time is used; a clock set backwards restarts the timer instead of freezing
  it. A life is used when a level starts and given back on a win, so fails and quits cost
  one. Unlimited lives (timed) are supported for rewards.
- **Save/load:** `PlayerProgress` (JSON in DataStore: unlocked level, best stars, coins,
  lives, attempts, consecutive fails, wins). Corrupt files fall back to a fresh profile.
- **Economy (placeholder, tuned later):** start 300 coins, win = 20 + 10 per extra star +
  2 per Treat Bonus rocket, +5 moves = 100 coins, refill lives = 120 coins.
- **Flow:** map → level-start popup (goals, difficulty, best stars, lives / refill) →
  game (pause menu on the button or Back; quitting costs the life) → win card (stars,
  Treat Bonus, coins, Next level opens the next popup) or fail card (how close, +5 moves for
  coins, retry using a life, or refill when out of lives).
- **Map:** 4 districts of 30 levels (Bakery Street, Chocolate Harbor, Ice Cream Pier,
  Festival Square), winding path, stars per level, HARD (purple) and SUPER HARD (red) nodes.
- **Levels 11–16** are temporary showcases, one per obstacle. M4 regenerates and tunes all 120.
- **Debug tip:** unlock levels on a debug build by pushing a progress file:
  `adb push progress.json /data/local/tmp/` then
  `adb shell run-as com.adityamathur.treattown.debug cp /data/local/tmp/progress.json files/datastore/player_progress.json`.
- **Bug found on device and fixed:** a swipe onto a cookie jar produced no events, and the
  game waited forever for an animation. Empty turns now unlock input immediately.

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
| androidx.hilt (lifecycle-viewmodel-compose) | 1.3.0 (replaces the deprecated hilt-navigation-compose) |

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
