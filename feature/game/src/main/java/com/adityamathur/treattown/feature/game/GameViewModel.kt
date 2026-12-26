package com.adityamathur.treattown.feature.game

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.adityamathur.treattown.core.data.Assistance
import com.adityamathur.treattown.core.data.BoosterType
import com.adityamathur.treattown.core.data.QuestStats
import com.adityamathur.treattown.core.data.RemoteConfig
import com.adityamathur.treattown.core.data.RemoteKeys
import com.adityamathur.treattown.core.data.DailyChallenge
import com.adityamathur.treattown.core.data.Economy
import com.adityamathur.treattown.core.data.GameMode
import com.adityamathur.treattown.core.data.TimeRush
import com.adityamathur.treattown.core.match3.MoveResult
import com.adityamathur.treattown.core.data.GameSettings
import com.adityamathur.treattown.core.data.AdPlacement
import com.adityamathur.treattown.core.data.Ads
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.ReviewPrompter
import com.adityamathur.treattown.core.data.Track
import kotlinx.coroutines.delay
import com.adityamathur.treattown.feature.game.feel.SoundEffects
import com.adityamathur.treattown.feature.game.tutorial.TutorialStep
import com.adityamathur.treattown.feature.game.tutorial.Tutorials
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.match3.Board
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.GameSession
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.Move
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.SessionSnapshot
import com.adityamathur.treattown.core.match3.SessionStatus
import com.adityamathur.treattown.core.match3.TurnResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject

data class GoalUi(val goal: GoalSpec, val remaining: Int, val done: Boolean)

enum class BoosterMode { NONE, HAMMER, HAND_SWAP }

data class GameUiState(
    val levelId: Int,
    val loading: Boolean = true,
    val loadError: Boolean = false,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val movesLeft: Int = 0,
    val score: Int = 0,
    val starScores: List<Int> = emptyList(),
    val goals: List<GoalUi> = emptyList(),
    val status: SessionStatus = SessionStatus.PLAYING,
    /** Win/fail overlay is visible (only after the animations finished). */
    val showResult: Boolean = false,
    val stars: Int = 0,
    val inputLocked: Boolean = true,
    val treatBonusMoves: Int = 0,
    val goalsRemainingPct: Int = 0,
    val hasNextLevel: Boolean = false,
    val coins: Int = 0,
    val rewardCoins: Int = 0,
    /** Tutorial card for a newly introduced obstacle (shown once). */
    val intro: com.adityamathur.treattown.core.match3.ObstacleType? = null,
    val testMode: Boolean = false,
    val boosters: Map<BoosterType, Int> = emptyMap(),
    val boosterMode: BoosterMode = BoosterMode.NONE,
    val handSwapFirst: Pos? = null,
    /** A win streak lost on this level that winning the next attempt restores. */
    val streakToWinBack: Int = 0,
    val lives: LivesStatus? = null,
    val paused: Boolean = false,
    /** Retry was tapped with no life left. */
    val noLivesForRetry: Boolean = false,
    val hint: Move? = null,
    val hintToken: Int = 0,
    val settings: GameSettings = GameSettings(),
    /** Guided tutorial step on screen (after any obstacle intro card). */
    val tutorial: TutorialStep? = null,
    /** The swap the SWAP step asks for. */
    val tutorialMove: Move? = null,
    /** A rewarded ad is loaded (and consent allows it). */
    val adReady: Boolean = false,
    /** "+5 moves" by ad is offered once per attempt. */
    val adMovesUsed: Boolean = false,
    /** Win coins were doubled by an ad. */
    val coinsDoubled: Boolean = false,
    /** Debug builds: this level's fail rate from local stats. */
    val debugStats: String? = null,
    val mode: GameMode = GameMode.LEVEL,
    /** Time Rush clock. */
    val timeLeftMs: Long = 0,
    /** Bumped when a move earns extra time, with the amount (for the "+2s" flash). */
    val timeBonusMs: Long = 0,
    val timeBonusToken: Int = 0,
    val rushBest: Int = 0,
    val newBest: Boolean = false,
)

/** The board the UI should show for [version] (on first draw or to resync). */
data class BoardFrame(val version: Int, val board: Board)

/** Events that turn board [fromVersion] into [toVersion]. */
data class Turn(val fromVersion: Int, val toVersion: Int, val events: List<BoardEvent>)

@HiltViewModel
class GameViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val levels: LevelRepository,
    private val player: PlayerRepository,
    private val remote: RemoteConfig,
    val sound: SoundEffects,
    private val ads: Ads,
    private val analytics: Analytics,
    private val review: ReviewPrompter,
) : ViewModel() {

    /** Tutorial ids already shown (kept in step with the saved progress). */
    private var seenTutorials: Set<String> = emptySet()

    /** Tutorial cards waiting for the current turn's animations to finish, then for each other. */
    private val pendingTutorials = ArrayDeque<TutorialStep>()

    private val route = savedState.toRoute<GameRoute>()
    private val levelId = route.levelId

    /** Debug test-play from the level editor: never touches lives, coins or progress. */
    private val testMode = route.testLevelJson != null

    private val routeSpecials: List<SpecialType> =
        route.startSpecials.split(',').filter { it.isNotBlank() }.mapNotNull { runCatching { SpecialType.valueOf(it) }.getOrNull() }
    private var retrySpecials: List<SpecialType> = emptyList()
    private var session: GameSession? = null
    private var version = 0
    private var board: Board? = null
    private var lastTreatBonus = 0

    private val mode: GameMode = runCatching { GameMode.valueOf(route.mode) }.getOrDefault(GameMode.LEVEL)

    /** The engine is not thread-safe: moves and hint searches take turns on this dispatcher. */
    private val engineDispatcher = Dispatchers.Default.limitedParallelism(1)

    // Guards against double taps on buttons that start something once.
    private var restarting = false
    private var buyingMoves = false

    // Time Rush.
    private var timeLeftMs = TimeRush.START_MS
    private var timeUp = false
    private var finishingRush = false

    private val _ui = MutableStateFlow(GameUiState(levelId, mode = mode))
    val ui: StateFlow<GameUiState> = _ui.asStateFlow()

    /** Bumped when a new attempt starts; the UI resets its animator from [currentFrame]. */
    private val _resets = MutableStateFlow(0)
    val resets: StateFlow<Int> = _resets.asStateFlow()

    private val turnChannel = Channel<Turn>(Channel.BUFFERED)
    val turns: Flow<Turn> = turnChannel.receiveAsFlow()

    init {
        sound.load()
        _ui.update {
            it.copy(
                adMovesUsed = savedState.get<Boolean>(KEY_AD_MOVES) == true,
                coinsDoubled = savedState.get<Boolean>(KEY_COINS_DOUBLED) == true,
            )
        }
        viewModelScope.launch { ads.rewardedReady.collect { r -> _ui.update { it.copy(adReady = r) } } }
        viewModelScope.launch { load(restart = false) }
        if (mode == GameMode.RUSH) viewModelScope.launch { runClock() }
        viewModelScope.launch {
            player.progress.collect { p ->
                sound.enabled = p.settings.sound
                seenTutorials = seenTutorials + p.seenTutorials
                _ui.update {
                    it.copy(
                        coins = p.coins,
                        lives = player.livesStatus(p),
                        boosters = p.boosters,
                        streakToWinBack = if (p.streakAtRiskLevel == levelId) p.streakAtRisk else 0,
                        settings = p.settings,
                        debugStats = if (BuildConfig.DEBUG && !testMode && mode == GameMode.LEVEL) debugStats(p.attempts[levelId] ?: 0, p.wins[levelId] ?: 0) else null,
                    )
                }
            }
        }
    }

    fun currentFrame(): BoardFrame? = board?.let { BoardFrame(version, it) }

    fun onSwap(a: Pos, b: Pos) {
        if (_ui.value.boosterMode != BoosterMode.NONE) return
        runTurn { swap(a, b) }
    }

    /** A special was tapped twice: set it off where it stands. */
    fun onActivate(p: Pos) {
        if (_ui.value.boosterMode != BoosterMode.NONE || _ui.value.tutorial != null) return
        runTurn { activateSpecial(p) }
    }

    /**
     * A swipe made while the last move was still playing. The two treats are found by id where
     * they came to rest; if they are still neighbours and it is a good swap, it plays now.
     */
    fun onQueuedSwap(tileA: Int, tileB: Int) {
        val state = _ui.value
        if (state.boosterMode != BoosterMode.NONE || state.tutorial != null) return
        val a = board?.positionOf(tileA) ?: return
        val b = board?.positionOf(tileB) ?: return
        if (!a.isAdjacentTo(b)) return
        runTurn { if (isValidSwap(a, b)) swap(a, b) else TurnResult(false, emptyList(), status, null, 0) }
    }

    /** The score counts up while treats vanish; [publish] sets the exact value at the end. */
    fun onPoints(points: Int) = _ui.update { it.copy(score = it.score + points) }

    // ------------------------------------------------------------ time rush

    /** The clock starts with the first move and stands still while the game is paused. */
    private suspend fun runClock() {
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(CLOCK_STEP_MS)
            val now = SystemClock.elapsedRealtime()
            val dt = now - last
            last = now
            val s = session ?: continue
            val state = _ui.value
            if (state.paused || state.showResult || timeUp || s.movesUsed == 0) continue
            timeLeftMs = (timeLeftMs - dt).coerceAtLeast(0)
            savedState[KEY_TIME_LEFT] = timeLeftMs
            _ui.update { it.copy(timeLeftMs = timeLeftMs) }
            if (timeLeftMs == 0L) {
                timeUp = true
                // Mid-cascade the move still counts: publish() ends the run when it has played.
                if (!state.inputLocked) finishRush(s)
            }
        }
    }

    private fun finishRush(s: GameSession) {
        if (finishingRush) return
        finishingRush = true
        _ui.update { it.copy(inputLocked = true, hint = null) }
        s.finishTimed()
        viewModelScope.launch {
            withContext(NonCancellable) { recordOutcome(won = true, s) }
            persist(s)
            publish()
        }
    }

    /** Booster bar: Hammer and Hand Swap wait for taps on the board; Shuffle fires at once. */
    fun selectBooster(type: BoosterType) {
        val state = _ui.value
        if (state.inputLocked || state.paused || state.tutorial != null || session?.status != SessionStatus.PLAYING) return
        if (!testMode && (state.boosters[type] ?: 0) <= 0) return
        when (type) {
            BoosterType.HAMMER -> toggleMode(BoosterMode.HAMMER)
            BoosterType.HAND_SWAP -> toggleMode(BoosterMode.HAND_SWAP)
            BoosterType.SHUFFLE -> spendBoosterThen(type) { shuffleBooster() }
            else -> Unit
        }
    }

    private fun toggleMode(mode: BoosterMode) = _ui.update {
        it.copy(boosterMode = if (it.boosterMode == mode) BoosterMode.NONE else mode, handSwapFirst = null, hint = null)
    }

    /** A board tap while a booster is armed. */
    fun onCellTap(p: Pos) {
        val state = _ui.value
        when (state.boosterMode) {
            BoosterMode.NONE -> Unit
            BoosterMode.HAMMER -> {
                _ui.update { it.copy(boosterMode = BoosterMode.NONE) }
                spendBoosterThen(BoosterType.HAMMER) { useHammer(p) }
            }
            BoosterMode.HAND_SWAP -> {
                val first = state.handSwapFirst
                when {
                    first == null -> _ui.update { it.copy(handSwapFirst = p) }
                    first == p -> _ui.update { it.copy(handSwapFirst = null) }
                    else -> {
                        _ui.update { it.copy(boosterMode = BoosterMode.NONE, handSwapFirst = null) }
                        spendBoosterThen(BoosterType.HAND_SWAP) { handSwap(first, p) }
                    }
                }
            }
        }
    }

    /** Runs the booster; the booster is only spent if it actually did something. */
    private fun spendBoosterThen(type: BoosterType, action: GameSession.() -> TurnResult) {
        runTurn(onValid = { if (!testMode) player.useBooster(type, levelId) }, block = action)
    }

    // ------------------------------------------------------------ rewarded ads

    /** Fail card: +5 moves for watching an ad, once per attempt. */
    fun movesFromAd() {
        val s = session ?: return
        if (s.status != SessionStatus.FAILED || _ui.value.adMovesUsed || testMode) return
        ads.showRewarded(AdPlacement.EXTRA_MOVES) {
            savedState[KEY_AD_MOVES] = true
            _ui.update { it.copy(adMovesUsed = true) }
            continueWithExtraMoves(s, source = "ad")
        }
    }

    /** Out of lives on the fail card: one life for an ad. */
    fun lifeFromAd() {
        ads.showRewarded(AdPlacement.EXTRA_LIFE) {
            viewModelScope.launch {
                player.addLifeFromAd()
                _ui.update { it.copy(noLivesForRetry = false) }
            }
        }
    }

    /** Win card: the level's coins again for an ad. */
    fun doubleCoinsFromAd() {
        val coins = _ui.value.rewardCoins
        if (coins <= 0 || _ui.value.coinsDoubled || testMode || mode != GameMode.LEVEL) return
        ads.showRewarded(AdPlacement.DOUBLE_COINS) {
            savedState[KEY_COINS_DOUBLED] = true
            _ui.update { it.copy(coinsDoubled = true) }
            viewModelScope.launch { player.addCoins(coins) }
        }
    }

    /** Leaving the win card (Next or Map): the only place an interstitial may show. */
    fun onLeaveWin() {
        if (!testMode && mode == GameMode.LEVEL && session?.status == SessionStatus.WON) ads.maybeShowInterstitial(levelId)
    }

    private fun debugStats(attempts: Int, wins: Int): String {
        val fails = (attempts - wins).coerceAtLeast(0)
        val rate = if (attempts == 0) 0 else fails * 100 / attempts
        return "DEV fail rate $rate% ($fails/$attempts)"
    }

    /** Quitting a level in progress counts as a fail (life already used, streak broken). */
    fun quit() {
        val s = session ?: return
        if (mode == GameMode.LEVEL && s.status == SessionStatus.PLAYING && s.movesUsed > 0) {
            // The screen closes right after this: the save must not be cancelled with it.
            viewModelScope.launch { withContext(NonCancellable) { recordOutcome(won = false, s) } }
        }
    }

    private fun runTurn(onValid: suspend () -> Unit = {}, block: GameSession.() -> TurnResult) {
        val s = session ?: return
        if (_ui.value.inputLocked || _ui.value.paused || s.status != SessionStatus.PLAYING) return
        _ui.update { it.copy(inputLocked = true, hint = null) }
        viewModelScope.launch {
            val (result, newBoard) = withContext(engineDispatcher) { s.block() to s.board() }
            if (result.valid) onValid()
            if (result.events.isEmpty()) {
                // Not a swap at all (e.g. onto a blocker or a chained tile): nothing to animate.
                _ui.update { it.copy(inputLocked = false) }
                return@launch
            }
            val from = version
            version++
            board = newBoard
            if (result.valid) {
                if (!testMode) result.move?.let { player.recordQuestStats(questStats(it)) }
                if (mode == GameMode.RUSH) result.move?.let(::addBonusTime)
                if (!testMode && mode == GameMode.LEVEL && result.status == SessionStatus.PLAYING) {
                    val active = _ui.value.tutorial
                    Tutorials.afterTurn(result.events, seenTutorials, active).forEach { if (it !in pendingTutorials) pendingTutorials += it }
                    if (active == TutorialStep.SWAP) {
                        markTutorial(TutorialStep.SWAP)
                        _ui.update { it.copy(tutorial = null, tutorialMove = null) }
                    }
                }
                lastTreatBonus = result.treatBonusMoves
                when (result.status) {
                    SessionStatus.WON -> withContext(NonCancellable) { recordOutcome(won = true, s) }
                    SessionStatus.FAILED -> withContext(NonCancellable) { recordOutcome(won = false, s) }
                    SessionStatus.PLAYING -> Unit
                }
                persist(s)
                _ui.update { it.copy(movesLeft = s.movesLeft + result.treatBonusMoves) }
            }
            turnChannel.send(Turn(from, version, result.events))
        }
    }

    private fun addBonusTime(move: MoveResult) {
        if (timeUp) return
        val before = timeLeftMs
        timeLeftMs = TimeRush.addTime(before, TimeRush.bonusMs(move.specialsCreated.values.sum(), move.cascadeDepth))
        val gained = timeLeftMs - before
        if (gained > 0) _ui.update { it.copy(timeLeftMs = timeLeftMs, timeBonusMs = gained, timeBonusToken = it.timeBonusToken + 1) }
    }

    /** The UI finished animating up to [shownVersion]. */
    fun onAnimationsFinished(shownVersion: Int) {
        if (shownVersion != version) return
        publish()
    }

    /** Counters tick while animations play. */
    fun onGoalCollected(event: BoardEvent.GoalCollected) {
        _ui.update { state ->
            val goals = state.goals.toMutableList()
            goals.getOrNull(event.goalIndex)?.let { goals[event.goalIndex] = it.copy(remaining = event.remaining, done = event.remaining == 0) }
            state.copy(goals = goals)
        }
    }

    /** 5 s without input: show the best move. */
    fun requestHint() {
        val s = session ?: return
        val state = _ui.value
        if (state.inputLocked || state.paused || s.status != SessionStatus.PLAYING) return
        viewModelScope.launch {
            val asked = version
            // Skipped if a move got in first; a late answer for an old board is thrown away.
            val move = withContext(engineDispatcher) { if (_ui.value.inputLocked) null else s.hint() } ?: return@launch
            if (asked != version || _ui.value.inputLocked) return@launch
            _ui.update { it.copy(hint = move, hintToken = it.hintToken + 1) }
        }
    }

    fun dismissIntro() {
        val type = _ui.value.intro ?: return
        _ui.update { it.copy(intro = null) }
        viewModelScope.launch {
            player.markIntroSeen(type)
            session?.let { showStartTutorial(it) }
        }
    }

    /** "Got it" on a tutorial card. */
    fun dismissTutorial() {
        val step = _ui.value.tutorial ?: return
        if (!step.isCard) return
        markTutorial(step)
        _ui.update { it.copy(tutorial = null) }
        if (_ui.value.status == SessionStatus.PLAYING) showNextCard()
    }

    private fun showNextCard() {
        while (pendingTutorials.isNotEmpty()) {
            val next = pendingTutorials.removeFirst()
            if (next.id !in seenTutorials) {
                _ui.update { it.copy(tutorial = next) }
                Track.tutorialStep(analytics, next.number)
                return
            }
        }
    }

    private fun markTutorial(step: TutorialStep) {
        seenTutorials = seenTutorials + step.id
        viewModelScope.launch { player.markTutorialSeen(step.id) }
    }

    private suspend fun showStartTutorial(s: GameSession) {
        if (mode != GameMode.LEVEL) return
        val step = Tutorials.atLevelStart(levelId, seenTutorials, s.movesUsed, testMode) ?: return
        val move = if (step == TutorialStep.SWAP) withContext(engineDispatcher) { s.hint() } else null
        if (step == TutorialStep.SWAP && move == null) return
        _ui.update { it.copy(tutorial = step, tutorialMove = move) }
        Track.tutorialStep(analytics, step.number)
    }

    fun setPaused(paused: Boolean) {
        _ui.update { it.copy(paused = paused) }
    }

    /** Sound, music and haptics switches on the pause card. */
    fun updateSettings(change: (GameSettings) -> GameSettings) {
        viewModelScope.launch { player.updateSettings(change) }
    }

    /** +5 moves for coins after running out. */
    fun buyExtraMoves() {
        val s = session ?: return
        if (s.status != SessionStatus.FAILED || buyingMoves) return
        buyingMoves = true
        viewModelScope.launch {
            if (player.spendCoins(Economy.EXTRA_MOVES_COST)) continueWithExtraMoves(s, source = "coins")
            buyingMoves = false
        }
    }

    private fun continueWithExtraMoves(s: GameSession, source: String) {
        s.addMoves(Economy.EXTRA_MOVES)
        savedState[KEY_OUTCOME_RECORDED] = false
        persist(s)
        publish()
        Track.extraMoves(analytics, source)
    }

    /** A new attempt costs a life (the failed one already used its life). */
    fun retry() {
        if (restarting) return // a double tap must not cost two lives
        restarting = true
        viewModelScope.launch {
            // Any win streak left over (none after a fail) is placed on the new board.
            val specials = if (testMode || mode != GameMode.LEVEL) emptyList() else player.startLevel(levelId, emptySet())
            if (specials == null) {
                restarting = false
                _ui.update { it.copy(noLivesForRetry = true) }
                return@launch
            }
            retrySpecials = specials
            savedState.remove<String>(KEY_SESSION)
            savedState.remove<Long>(KEY_STARTED_MS)
            savedState[KEY_OUTCOME_RECORDED] = false
            savedState[KEY_AD_MOVES] = false
            savedState[KEY_COINS_DOUBLED] = false
            savedState.remove<Int>(KEY_REWARD)
            savedState.remove<Long>(KEY_TIME_LEFT)
            timeLeftMs = TimeRush.START_MS
            timeUp = false
            finishingRush = false
            pendingTutorials.clear()
            _ui.update {
                it.copy(
                    showResult = false, inputLocked = true, noLivesForRetry = false, rewardCoins = 0,
                    tutorial = null, tutorialMove = null, adMovesUsed = false, coinsDoubled = false, newBest = false,
                )
            }
            load(restart = true)
            restarting = false
        }
    }

    fun refillLives() {
        viewModelScope.launch {
            if (player.refillLivesWithCoins()) _ui.update { it.copy(noLivesForRetry = false) }
        }
    }

    /** What a move did, for the daily quests. */
    private fun questStats(move: com.adityamathur.treattown.core.match3.MoveResult) = QuestStats(
        rocketsUsed = (move.specialsActivated[SpecialType.ROCKET_H] ?: 0) + (move.specialsActivated[SpecialType.ROCKET_V] ?: 0),
        bombsUsed = move.specialsActivated[SpecialType.BOMB] ?: 0,
        rainbowsMade = move.specialsCreated[SpecialType.RAINBOW] ?: 0,
        dessertsCleared = move.clearedByColor.values.sum(),
        obstaclesBroken = move.events.count { it is BoardEvent.ObstacleHit },
        combos = if (move.events.any { it is BoardEvent.SpecialActivated && it.comboWith != null && it.tileId != null }) 1 else 0,
    )

    private suspend fun recordOutcome(won: Boolean, s: GameSession) {
        // Once per attempt, even across process death. Editor test-plays are never recorded.
        if (testMode || savedState.get<Boolean>(KEY_OUTCOME_RECORDED) == true) return
        savedState[KEY_OUTCOME_RECORDED] = true
        if (mode != GameMode.LEVEL) {
            recordModeOutcome(won, s)
            return
        }
        val attempt = player.current().attempts[levelId] ?: 1
        if (won) {
            val reward = player.recordWin(levelId, s.stars, s.movesLeftAtWin)
            savedState[KEY_REWARD] = reward.coins
            _ui.update { it.copy(rewardCoins = reward.coins) }
            val durationS = (System.currentTimeMillis() - (savedState.get<Long>(KEY_STARTED_MS) ?: System.currentTimeMillis())) / 1000
            Track.levelComplete(analytics, levelId, attempt, s.movesLeftAtWin, s.stars, durationS)
            // In-App Review after a 3-star win, at most once per 30 days, once the win card is up.
            if (player.claimReviewSlot(s.stars)) {
                viewModelScope.launch {
                    delay(REVIEW_DELAY_MS)
                    review.maybeAsk()
                }
            }
        } else {
            player.recordFail(levelId)
            Track.levelFail(analytics, levelId, attempt, s.goalsRemainingPct)
        }
    }

    /** Daily Challenge and Time Rush never touch lives, streaks or the level map. */
    private suspend fun recordModeOutcome(won: Boolean, s: GameSession) {
        val coins = when {
            mode == GameMode.RUSH -> {
                val r = player.recordRush(s.score)
                savedState[KEY_NEW_BEST] = r.newBest
                _ui.update { it.copy(newBest = r.newBest, rushBest = r.best) }
                r.coins
            }
            won -> player.recordDailyWin(dailyDay())
            else -> 0
        }
        savedState[KEY_REWARD] = coins
        _ui.update { it.copy(rewardCoins = coins) }
        Track.modeEnd(analytics, mode, won, s.score, s.stars)
    }

    /** The day this challenge belongs to, even if midnight passes while playing. */
    private fun dailyDay(): Long = savedState.get<Long>(KEY_DAY) ?: player.today().also { savedState[KEY_DAY] = it }

    private suspend fun load(restart: Boolean) {
        val spec = try {
            when {
                route.testLevelJson != null -> LevelSpec.parse(route.testLevelJson)
                mode == GameMode.RUSH -> TimeRush.spec
                mode == GameMode.DAILY -> DailyChallenge.spec(levels.level(levelId), dailyDay())
                else -> assisted(levels.level(levelId))
            }
        } catch (e: Exception) {
            _ui.update { it.copy(loading = false, loadError = true) }
            return
        }
        val saved = if (restart) null else savedState.get<String>(KEY_SESSION)
        val s = withContext(engineDispatcher) {
            saved?.let { json -> runCatching { GameSession.restore(spec, Json.decodeFromString(SessionSnapshot.serializer(), json)) }.getOrNull() }
                ?: GameSession.start(spec, seed = System.nanoTime(), startSpecials = if (restart) retrySpecials else routeSpecials)
        }
        session = s
        if (savedState.get<Long>(KEY_STARTED_MS) == null) savedState[KEY_STARTED_MS] = System.currentTimeMillis()
        version++
        board = s.board()
        lastTreatBonus = 0
        persist(s)
        if (mode == GameMode.RUSH) timeLeftMs = savedState.get<Long>(KEY_TIME_LEFT) ?: TimeRush.START_MS
        val hasNext = !testMode && mode == GameMode.LEVEL && levels.levelCount() > levelId
        val intro = spec.intro?.takeIf { type ->
            !testMode && s.movesUsed == 0 && type !in player.current().seenIntros
        }
        _ui.update {
            it.copy(
                loading = false,
                hasNextLevel = hasNext,
                starScores = spec.starScores,
                difficulty = spec.difficulty,
                rewardCoins = savedState.get<Int>(KEY_REWARD) ?: 0,
                intro = intro,
                testMode = testMode,
                timeLeftMs = timeLeftMs,
                rushBest = player.current().stats.bestRush,
                newBest = savedState.get<Boolean>(KEY_NEW_BEST) == true && s.status == SessionStatus.WON,
                // Back after the system closed the app mid-run: wait for the player.
                paused = it.paused || (mode == GameMode.RUSH && s.movesUsed > 0 && s.status == SessionStatus.PLAYING),
            )
        }
        _resets.value++
        publish()
        seenTutorials = seenTutorials + player.current().seenTutorials
        if (intro == null) showStartTutorial(s)
    }

    /** After repeated fails, spawns lean a little towards the goal colours (Remote Config). */
    private suspend fun assisted(spec: LevelSpec): LevelSpec = Assistance.apply(
        spec,
        consecutiveFails = player.current().consecutiveFails[levelId] ?: 0,
        enabled = remote.bool(RemoteKeys.ASSISTANCE_ENABLED, true),
        threshold = remote.long(RemoteKeys.ASSISTANCE_FAIL_THRESHOLD, 3).toInt(),
        weight = remote.long(RemoteKeys.ASSISTANCE_WEIGHT, 2).toInt(),
    )

    private fun publish() {
        val s = session ?: return
        if (mode == GameMode.RUSH && timeUp && s.status == SessionStatus.PLAYING) {
            finishRush(s)
            return
        }
        if (s.status != SessionStatus.PLAYING) pendingTutorials.clear() else if (_ui.value.tutorial == null) showNextCard()
        _ui.update {
            it.copy(
                movesLeft = s.movesLeft,
                score = s.score,
                goals = s.goals.map { g -> GoalUi(g.goal, g.remaining, g.done) },
                status = s.status,
                showResult = s.status != SessionStatus.PLAYING,
                stars = s.stars,
                inputLocked = s.status != SessionStatus.PLAYING,
                treatBonusMoves = maxOf(lastTreatBonus, s.movesLeftAtWin),
                goalsRemainingPct = s.goalsRemainingPct,
            )
        }
    }

    private fun persist(s: GameSession) {
        // Survives process death: the attempt resumes exactly where it was.
        savedState[KEY_SESSION] = Json.encodeToString(SessionSnapshot.serializer(), s.snapshot())
    }

    private companion object {
        const val KEY_SESSION = "session"
        const val KEY_OUTCOME_RECORDED = "outcomeRecorded"
        const val KEY_REWARD = "rewardCoins"
        const val KEY_STARTED_MS = "attemptStartedMs"
        const val KEY_AD_MOVES = "adMovesUsed"
        const val KEY_COINS_DOUBLED = "coinsDoubled"
        const val KEY_TIME_LEFT = "timeLeftMs"
        const val KEY_NEW_BEST = "newBest"
        const val KEY_DAY = "dailyDay"
        const val REVIEW_DELAY_MS = 1_500L
        const val CLOCK_STEP_MS = 100L
    }
}
