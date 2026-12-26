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
- Star thresholds were too easy in M2 (they ignored the Treat Bonus); M4 sets them from bot scores
  that include the Treat Bonus.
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
- Levels 11–16 were temporary showcases in M3; M4 replaced them.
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

## Levels, editor and difficulty bot (M4)

- **Progression** (`tools/levelbot/.../LevelPlan.kt`, checked by `LevelFilesTest`):
  - 120 levels; levels 1–10 are hand-made, 11–120 are generated by `LevelGenerator`
    (seeded, so regeneration is repeatable), then tuned.
  - New obstacle about every 15 levels, each with a one-time tutorial card (`intro` field):
    crate 16, frosting 31, chain 46, gift box 61, cookie jar 76, syrup 91.
  - Difficulty sawtooth: SUPER_HARD at 20, 40, …, 120; HARD every 6 levels from 18
    (moved to 59 and 119 where the slot hits a SUPER_HARD level), so HARD levels are
    always 6 apart.
  - Boards grow from 7x7 to 9x9 with masks; 4 colours early, 5 later, 6 on some late
    HARD/SUPER_HARD levels. Gift-box levels never use crates, syrup or jars.
- **Difficulty bot:** `DifficultyBot` (`:core:match3`) plays the engine's best-ranked move
  each turn, the same ranking as the in-game hint. The tuner keeps moves in 15–40: it
  binary-searches the fewest moves that reach the target band (60 games per step), grows
  or shrinks the goals when moves alone cannot get there, then refines with 200 games.
- **Target bands (bot win rate):** levels 1–15 ≥ 90%; tutorial levels 75–90%; NORMAL
  55–75%; HARD 30–45%; SUPER_HARD 20–30%. All 120 levels are in band (see
  `tools/levelbot/output/difficulty.csv`, committed).
- **Star scores:** from the bot's winning scores (including the Treat Bonus): 2 stars at the
  40th percentile and 3 stars at the 75th, so the bot itself gets 3 stars only about a
  quarter of the time.
- **Run it:**
  ```powershell
  ./gradlew :tools:levelbot:run                          # play every level 200x -> CSV
  ./gradlew :tools:levelbot:run --args="tune --from=30 --to=40"
  ./gradlew :tools:levelbot:run --args="generate --from=11 --to=120"   # rewrites levels!
  ```
  A full generate + tune of 120 levels takes about 1–2 minutes on a 10-core laptop.
- **Debug level editor** (debug builds only, `app/src/debug`, DEV button on the map):
  paint holes, desserts, crates, syrup, jars, gifts, chains and frosting (tap or drag),
  set size, colours, moves, difficulty and goals, run a 60-game bot check on the device,
  test-play (no lives, coins or progress are touched), load an existing level, and export
  JSON (shared via the share sheet and saved to
  `/sdcard/Android/data/com.adityamathur.treattown.debug/files/levels/`). Release builds
  contain none of it (checked with apkanalyzer).
- **Caveat:** the bot is a strong greedy player. Real players will win less often than the
  bot numbers; the M8 analytics (`level_fail`, fail-rate overlay) give the real numbers to
  re-tune against.

## Town meta, story, streaks and boosters (M5)

- **Home screen = the town** (`feature/meta/town`): district scene, chapter progress, next
  restoration task with its star cost, Play (current level) and Map. Back on Home exits.
- **Stars:** every level win gives +1 spendable town star (`townStars`), replays included.
  Best stars per level (1–3) are separate and only decorate the map.
- **Chapters:** Bakery Street (12 tasks, 22 stars) then Chocolate Harbor (12 tasks, 30
  stars), defined in `core:data/Town.kt` (`TownCatalog`). Tasks are restored in order.
  Each task flips one part of the scene from broken to restored, with a pop-in and
  sparkle. Ice Cream Pier and Festival Square are names on the map for now; their
  chapters come in a later update.
- **Story:** intro, midpoint (after 6 tasks) and outro per chapter, shown once
  (`seenStory`). Cast: Lily, Grandma's letter, Baker Bun, Captain Cocoa.
- **Chapter chest:** fixed contents (no randomness): Bakery Street gives 300 coins, a Rocket,
  Bomb, Rainbow Swirl and Hammer, and 30 min of unlimited lives. Chocolate Harbor gives 500
  coins, 2 Hammers, Hand Swap, Shuffle, Rainbow Swirl and 60 min.
- **Win streak** (`ProgressRules`, tested): 1 / 2 / 3+ wins in a row place a Rocket /
  + Bomb / + Kite at level start. A fail or a quit breaks it, but the streak is held
  "on hold" for that level: winning it on a later attempt (before playing another
  level) restores the streak +1. The fail card says so.
- **Boosters:** pre-level Rocket, Bomb and Rainbow Swirl (toggled in the level-start popup,
  spent on Play, placed on random plain tiles). In-game Hammer (break a tile or a blocker
  layer, frees chains), Hand Swap (any two movable tiles, no match needed) and Shuffle.
  None of them uses a move, and a booster is spent only if it did something. New players
  get 2 of each. The shop to buy more arrives in M8.
- **Quitting** a level after making a move counts as a fail (streak on hold, fail counter).
- Debug tip: the progress file now also takes `townStars`, `completedTasks`,
  `seenStory`, `winStreak` and `boosters` (see `PlayerProgress`).

## Daily gifts, quests, piggy bank, events and reminders (M6)

All rules live in `core:data/Meta.kt` and are unit tested (`MetaTest`). Days follow the
device's local calendar (`Calendar.epochDay`); weeks start on Monday.

- **Daily gift:** a 7-day ladder, one claim per local day. Missing a day does not reset
  it; it just waits. Day 7 is the big chest (300 coins, a Rainbow Swirl, 60 min of
  unlimited lives), then the ladder starts again.
- **Quests:** 3 daily quests are picked from 10 types, seeded by day and scaled a little
  by player level (so everyone gets the same set on the same day and level). Each pays
  50 coins. Progress comes from game events (levels played or won, 3-star wins, boosters
  used, specials made or set off, desserts cleared, blockers hit, combos). Test-mode play
  from the editor doesn't count. 15 quests done in a week opens the weekly chest.
- **Piggy bank:** every win drops 10 + 5 x stars coins in, up to 2,500. You can only
  break it with a purchase, which arrives in M8 (the button says "shop coming soon").
- **Live events:** configured by the Remote Config key `events_json` (bundled defaults in
  `app/src/main/assets/remote_config_defaults.json`; M8 swaps in Firebase Remote Config
  behind the same `RemoteConfig` interface). 8 themes, each with its own token
  (pumpkins, snowflakes and so on). Fixed-date events come first, otherwise a recurring
  Weekend Rush runs Fri 18:00 to Mon 00:00 local. Wins give 10 + 5 x stars tokens, doubled
  on featured levels; the 5-tier reward track (50 / 150 / 300 / 500 / 800) can be
  claimed while the event runs. A new event instance resets tokens and claims.
- **Assistance:** after N fails in a row on a level (`assistance_fail_threshold`, default 3,
  switch `assistance_enabled`), the next attempt gives the spawn a gentle tilt toward
  goal colours (`assistance_weight`, collect goals only). It's invisible and gives no extra moves.
- **Reminders:** `app/notifications/Reminders.kt`. When the app goes to the background,
  WorkManager plans one reminder: lives full, daily gift ready, or event ending in 3 h,
  whichever comes first. Nothing posts between 22:00 and 09:00, at most one goes out per
  local day, and the worker re-checks before posting. The POST_NOTIFICATIONS permission
  (Android 13+) is asked only after level 5 is beaten, behind a soft prompt. There's an
  on/off switch in Settings (the full Settings screen comes in M7).
- **Back** closes an open panel on Home before it exits the app.
- Debug tip: Settings > "DEV: force a live event" (debug builds only) runs any theme now
  (`debugEvent` in the progress file).

## Game feel, tutorials, languages and accessibility (M7)

- **Juice** (`feature/game/anim/BoardAnimator.kt`): squash and stretch on swaps and
  landings, an 80 ms pause between cascade steps, combo callouts ("Yum!", "Awesome!",
  "Incredible!", "Treat-tastic!"), and new this milestone: bits that fly out of each
  cleared dessert (sprinkles, donut rings, macaron dots, cookie crumbs, cherry drops,
  berries), a screen shake for bombs, rainbows, big cascades and special + special
  combos, and stars that pop in one by one with a ding on the win card.
- **Sound** (`feature/game/feel/Feel.kt`): 12 short effects through SoundPool. The match
  sound plays higher with every cascade step. `FeelCues` maps board events to sounds and
  haptics (unit tested). **Music** (`app/audio/MusicPlayer.kt`): one calm loop through
  MediaPlayer, played only while the app is on screen. It asks for audio focus (Android 8+)
  and pauses for calls and other audio. All sounds are original and generated by
  `tools/audio/make_audio.py` (`python -I tools/audio/make_audio.py .` rebuilds them).
  To use studio sounds instead, drop WAV or OGG files with the same names into the `raw`
  folders.
- **Haptics**: through `View.performHapticFeedback` (no VIBRATE permission), so they
  also follow the phone's touch-feedback setting.
- **Tutorials** (`feature/game/tutorial/Tutorials.kt`, tested): level 1 shows a glowing
  pair and a sliding fingertip, and only that swap is accepted. After it comes a card
  about goals and moves, then a card the first time each special is made (Rocket, Bomb,
  Kite, Rainbow Swirl), and the booster bar is explained on level 3. Each card is shown
  once (`seenTutorials`), with obstacle intro cards first. They never appear in editor
  test-play.
- **Settings screen** (`feature/meta/settings`): sound effects, music, vibration,
  notifications, language, colour-blind mode, reduce motion, privacy policy, contact
  support and the version. The pause card has the sound, music and vibration switches
  too. Privacy options and Restore purchases appear in M8 (their rows are hidden until
  the app passes those actions in).
- **Languages**: English, Spanish, Portuguese (Brazil), Hindi, Indonesian (`values-in`),
  Russian, German, French and Turkish, for every string in the app. The picker uses
  AppCompat's per-app language API (that's why `MainActivity` is an AppCompatActivity), so
  the choice also shows in Android 13+'s system settings (`res/xml/locales_config.xml`).
  "Phone language" follows the system. Counts are written as "Stars: 3" where a language
  would need plural forms. `StringResourcesTest` (in `:app`) fails the build if a
  language is missing a string, a format argument differs from English, an apostrophe is
  unescaped or a banned word slips in. French uses ’ so nothing needs escaping.
- **Accessibility**: colour-blind mode draws a symbol on every dessert (heart, ring,
  triangle, square, star, diamond) on top of the distinct shapes. Reduce motion turns
  off shake, particles, squash, pulsing and pop-ins and plays the board 1.6x faster.
  Buttons are at least 48 dp and grow when text wraps. Switch rows are single
  toggleable targets with the switch role, headings are marked, and the tutorial bubble
  is a polite live region.
- **You need to do (before release):** set `treattown.privacyPolicyUrl` and
  `treattown.supportEmail` in `gradle.properties` (public values, they are fine in git)
  to your real privacy policy page and support address. The placeholders point to
  example.com.

## Monetization, Firebase and Play services (M8)

The features only see interfaces in `core:data/Monetization.kt` (`Store`, `Ads`,
`Analytics`, `ReviewPrompter`); `:app` provides them (`app/platform`). Everything works
without Firebase, without Google Play and offline: it just does less.

- **Billing** (`BillingManager`, Play Billing 8.3.0). Products are in `Catalog`, and every
  one shows exactly what it contains (no random rewards). Each purchase is granted once
  (its token is remembered in the progress file), then consumed, or acknowledged for
  `remove_ads` and `starter_pack`. Pending purchases (cash, bank transfer) are granted
  when they complete. On every app start the app re-checks all purchases: it grants
  anything missed and mirrors `remove_ads` (a refund turns ads back on, a new phone gets
  it back). Settings > Restore purchases runs the same check. Signatures are checked when
  `play.licenseKey` is set. The piggy bank can be broken from 500 coins; the starter pack
  is offered once level 10 is beaten. The Shop also sells single boosters for coins.
  Debug builds show "DEV grant" next to products when Google Play has no price, to test
  the grant path.
- **Ads** (`AdsManager`, Google Mobile Ads 24.9.0 + UMP 3.2.0). UMP's consent check runs on
  every start, and nothing is requested before it allows ads. Rewarded ads: +5 moves on
  the fail card (once per attempt), +1 life (fail card and level start when out of lives),
  double today's gift, and double the win coins. Interstitials appear only when leaving a
  won level's card, from level 15, at least 180 s apart, never after a fail, never for
  remove_ads buyers. All three limits are Remote Config keys (`interstitials_enabled`,
  `interstitial_min_level`, `interstitial_interval_s`). No banners. Ads are capped at
  teen (T) content for the 13+ audience. Settings shows "Privacy options" when UMP says the
  player must be able to change consent. Debug builds pretend to be in the EEA
  (`AdsManager.DEBUG_EEA`) so the consent form shows on the emulator.
- **Firebase** (BoM 34.19.0: Analytics, Crashlytics, Remote Config). The Google Services and
  Crashlytics Gradle plugins are applied only when `app/google-services.json` exists.
  Analytics events (all from the spec): tutorial_step, level_start, level_complete,
  level_fail, extra_moves, booster_used, life_empty, town_task_complete, quest_complete,
  event_progress, ad_reward, ad_interstitial_shown, iap_purchase, notification_open.
  Debug builds also print each one to Logcat (tag `Analytics`). Crashlytics collects from
  release builds only. Remote Config fetches in the background and applies on the next
  launch; the bundled `remote_config_defaults.json` stays the default.
- **In-App Review** after a 3-star win, at most once every 30 days (Google adds its own
  limits). **In-App Updates** are flexible: the update downloads in the background, then a
  banner offers "Restart". Both only work in builds installed from Google Play.
- **DEBUG fail-rate overlay**: debug builds show "DEV fail rate x% (fails/attempts)" under
  the level title, from this device's stats.

### You need to do these yourself (once)

1. **Firebase:** create a project at console.firebase.google.com, add an Android app with
   package `com.adityamathur.treattown`, download `google-services.json` into `app/`
   (it's git-ignored). Optionally add `com.adityamathur.treattown.debug` too. Rebuild:
   Analytics, Crashlytics and Remote Config switch on by themselves. To change values
   remotely, create Remote Config parameters with the same keys as
   `app/src/main/assets/remote_config_defaults.json`.
2. **AdMob:** create the app and two ad units (Rewarded, Interstitial) at admob.google.com.
   In Privacy & messaging, create a GDPR message (and a US states message if you want);
   that's the form UMP shows. Then put the IDs in `local.properties` (never committed):
   ```
   admob.appId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
   admob.rewardedId=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
   admob.interstitialId=ca-app-pub-XXXXXXXXXXXXXXXX/WWWWWWWWWW
   ```
   Debug builds always use Google's test IDs. A release build without these warns and
   falls back to test ads, so don't publish without setting them.
3. **Play Console products** (Monetize > Products > In-app products), with these IDs,
   all "managed product": `coins_500`, `coins_1200`, `coins_2800`, `coins_6500`,
   `starter_pack`, `lives_1h`, `lives_3h`, `boosters_small`, `boosters_large`,
   `piggy_bank`, `remove_ads`. Prices are yours to choose; the app shows Google Play's
   localised prices. Products appear only for builds uploaded to a testing track and
   installed by a tester account.
4. **Licence key:** Play Console > Monetize > Monetization setup > Licensing. Copy the
   base64 key into `local.properties` as `play.licenseKey=...` to switch on signature checks.

## Release hardening (M9)

- **Signing:** the upload key comes from `local.properties` (`release.storeFile`,
  `release.storePassword`, `release.keyAlias`, `release.keyPassword`). Without it, release
  builds are unsigned. A signed `bundleRelease`/`assembleRelease` refuses to build without
  the three AdMob IDs, so Google's test ads can't reach production. All steps are in
  `docs/PLAY_STORE_CHECKLIST.md`.
- **R8:** minify and resource shrinking on. Every library ships its own rules; the app keeps
  only line numbers (Crashlytics) and the `SpecialType` enum names (passed through the
  level-start route). Checked by installing the signed, minified build and playing through
  story, level 1, pause/quit, Shop, Settings and the map, then backgrounding the app:
  no crashes, no missing classes, the reminder job scheduled, and no DEV options in release.
- **Baseline Profile:** the `:baselineprofile` module (Macrobenchmark 1.4.1) drives cold start,
  the story, level start, swipes on the board, pause/quit and the map, and writes
  `app/src/release/generated/baselineProfiles/` (about 35,800 rules, 2,569 for our own code,
  also used as the startup profile). `profileinstaller` applies it on sideloaded installs too.
  Regenerate after big UI changes, with an English-language emulator (API 33+) running:
  `./gradlew :app:generateReleaseBaselineProfile`. It needs a few GB of free RAM: close
  other apps first (the emulator crashed once here when the PC ran out of memory).
- **Low-end devices:** on phones that report Android's low-RAM flag, cascades throw at most
  80 particles instead of 260. Debug builds run StrictMode (disk and network on the main
  thread, leaked closeables and activities, logged to Logcat) to catch ANR risks early.
  Level loading, the engine and DataStore all run off the main thread.
- **Measured on the API 35 emulator** (software-rendered, so frame times there are not
  meaningful): cold start about 1.9 s, total memory about 163 MB PSS while playing (Java heap
  16 MB). Real frame timing needs a physical low-end phone: run a release build with
  Developer options > Profile HWUI rendering, or Android Studio's profiler.
- **Size:** release APK 6.7 MB, AAB 11.4 MB (all ABIs + native symbols; Play serves less).
  The 1.3 MB music WAV is the largest asset; an OGG version would halve it.
- **16 KB page sizes:** the only native code is two tiny AndroidX libraries
  (graphics-path, DataStore). Both have 16 KB-aligned LOAD segments, are stored uncompressed
  and pass `zipalign -c -P 16`. To re-check after adding a library with native code, run
  `zipalign -c -P 16 -v 4 app-release.apk` (build-tools 36) and check every `.so`.
- **Version:** `versionName` 1.0.0, `versionCode` 1; raise `versionCode` for every upload.
- **Store:** `docs/PLAY_STORE_CHECKLIST.md` (setup, build, Play Console app content, Data
  safety table, content rating, target audience, store listing in all 9 languages with
  short descriptions checked under 80 characters, screenshot and feature graphic ideas,
  internal → closed (12 testers, 14 days) → production) and `docs/PRIVACY_POLICY.md`
  (template matching the Data safety answers).

## Version 1.1: rotation, new modes, trophies and fixes

- **Rotation and full screen:** the app turns with the phone (`MainActivity`, "Screen
  rotation" in Settings: turn with the phone, always upright, always sideways). "Turn with
  the phone" also works when the phone's own rotation lock is on. The activity handles the
  rotation itself (`configChanges`), so a move keeps animating and the Time Rush clock keeps
  its time. System bars are hidden; a swipe from the edge shows them. The game and the town
  have their own landscape layouts, and the board takes the largest size that fits.
- **Time Rush** (from level 5, `TimeRush` in `core:data/Modes.kt`): 60 seconds, no move
  limit, no lives. The clock starts with the first move and stops while paused or in the
  background. Each special made adds 1.5 s, a cascade of 3 or more adds 1 s, never above 60 s.
  The first 3 runs a day pay coins (score / 200, at most 80).
- **Daily Challenge** (from level 8, `DailyChallenge`): one tuned level a day with a fixed
  board and 3 extra moves, picked from levels the player has reached. No lives needed. The
  first win pays 80 coins, +20 per day in a row, up to 200.
- **Trophies** (`Trophies`): 9 trophies with 3 tiers each (50 / 150 / 400 coins), fed by
  lifetime counters that start at 0 with this version (levels, stars and town tasks count
  from the beginning).
- **Playing feel:** tap a special twice to set it off (costs a move); a swipe made while
  treats are still falling plays when the board is still, if the two treats are still
  neighbours and the swap is valid; score pop-ups; the score counts up; the moves badge turns
  red at 5; the pressed treat grows.
- **Analytics:** new event `mode_end` (mode, won, score, stars).
- **Fixed:** quitting a level could lose the result because saving was cancelled with the
  screen; a double tap on Try again could use two lives; a double tap on Map or Next could
  leave a blank screen or open a popup twice; the hint search could run at the same time as a
  move on the engine; Hand Swap putting a gift box on the bottom row did not deliver it; syrup
  could cover every treat; tall boards and cards were cut off on short screens; the Day 7
  gift text was cut off; boosters showed "0" while loading and flashed grey on every move.
- **Tests:** `AllLevelsStressTest` plays all 120 levels with random swaps, taps and boosters
  and compares the animation with the engine after every turn.
