package com.adityamathur.treattown.feature.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.adityamathur.treattown.core.data.Economy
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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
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
    val lives: LivesStatus? = null,
    val paused: Boolean = false,
    /** Retry was tapped with no life left. */
    val noLivesForRetry: Boolean = false,
    val hint: Move? = null,
    val hintToken: Int = 0,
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
) : ViewModel() {

    private val route = savedState.toRoute<GameRoute>()
    private val levelId = route.levelId

    /** Debug test-play from the level editor: never touches lives, coins or progress. */
    private val testMode = route.testLevelJson != null
    private var session: GameSession? = null
    private var version = 0
    private var board: Board? = null
    private var lastTreatBonus = 0

    private val _ui = MutableStateFlow(GameUiState(levelId))
    val ui: StateFlow<GameUiState> = _ui.asStateFlow()

    /** Bumped when a new attempt starts; the UI resets its animator from [currentFrame]. */
    private val _resets = MutableStateFlow(0)
    val resets: StateFlow<Int> = _resets.asStateFlow()

    private val turnChannel = Channel<Turn>(Channel.BUFFERED)
    val turns: Flow<Turn> = turnChannel.receiveAsFlow()

    init {
        viewModelScope.launch { load(restart = false) }
        viewModelScope.launch {
            player.progress.collect { p -> _ui.update { it.copy(coins = p.coins, lives = player.livesStatus(p)) } }
        }
    }

    fun currentFrame(): BoardFrame? = board?.let { BoardFrame(version, it) }

    fun onSwap(a: Pos, b: Pos) {
        val s = session ?: return
        if (_ui.value.inputLocked || _ui.value.paused || s.status != SessionStatus.PLAYING) return
        _ui.update { it.copy(inputLocked = true, hint = null) }
        viewModelScope.launch {
            val (result, newBoard) = withContext(Dispatchers.Default) { s.swap(a, b) to s.board() }
            if (result.events.isEmpty()) {
                // Not a swap at all (e.g. onto a blocker or a chained tile): nothing to animate.
                _ui.update { it.copy(inputLocked = false) }
                return@launch
            }
            val from = version
            version++
            board = newBoard
            if (result.valid) {
                lastTreatBonus = result.treatBonusMoves
                when (result.status) {
                    SessionStatus.WON -> recordOutcome(won = true, s)
                    SessionStatus.FAILED -> recordOutcome(won = false, s)
                    SessionStatus.PLAYING -> Unit
                }
                persist(s)
                _ui.update { it.copy(movesLeft = s.movesLeft + result.treatBonusMoves) }
            }
            turnChannel.send(Turn(from, version, result.events))
        }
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
            val move = withContext(Dispatchers.Default) { s.hint() } ?: return@launch
            _ui.update { it.copy(hint = move, hintToken = it.hintToken + 1) }
        }
    }

    fun dismissIntro() {
        val type = _ui.value.intro ?: return
        _ui.update { it.copy(intro = null) }
        viewModelScope.launch { player.markIntroSeen(type) }
    }

    fun setPaused(paused: Boolean) {
        _ui.update { it.copy(paused = paused) }
    }

    /** +5 moves for coins after running out. */
    fun buyExtraMoves() {
        val s = session ?: return
        if (s.status != SessionStatus.FAILED) return
        viewModelScope.launch {
            if (!player.spendCoins(Economy.EXTRA_MOVES_COST)) return@launch
            s.addMoves(Economy.EXTRA_MOVES)
            savedState[KEY_OUTCOME_RECORDED] = false
            persist(s)
            publish()
        }
    }

    /** A new attempt costs a life (the failed one already used its life). */
    fun retry() {
        viewModelScope.launch {
            if (!testMode && !player.startLevel(levelId)) {
                _ui.update { it.copy(noLivesForRetry = true) }
                return@launch
            }
            savedState.remove<String>(KEY_SESSION)
            savedState[KEY_OUTCOME_RECORDED] = false
            _ui.update { it.copy(showResult = false, inputLocked = true, noLivesForRetry = false, rewardCoins = 0) }
            load(restart = true)
        }
    }

    fun refillLives() {
        viewModelScope.launch {
            if (player.refillLivesWithCoins()) _ui.update { it.copy(noLivesForRetry = false) }
        }
    }

    private suspend fun recordOutcome(won: Boolean, s: GameSession) {
        // Once per attempt, even across process death. Editor test-plays are never recorded.
        if (testMode || savedState.get<Boolean>(KEY_OUTCOME_RECORDED) == true) return
        savedState[KEY_OUTCOME_RECORDED] = true
        if (won) {
            val reward = player.recordWin(levelId, s.stars, s.movesLeftAtWin)
            savedState[KEY_REWARD] = reward.coins
            _ui.update { it.copy(rewardCoins = reward.coins) }
        } else {
            player.recordFail(levelId)
        }
    }

    private suspend fun load(restart: Boolean) {
        val spec = try {
            route.testLevelJson?.let { LevelSpec.parse(it) } ?: levels.level(levelId)
        } catch (e: Exception) {
            _ui.update { it.copy(loading = false, loadError = true) }
            return
        }
        val saved = if (restart) null else savedState.get<String>(KEY_SESSION)
        val s = withContext(Dispatchers.Default) {
            saved?.let { json -> runCatching { GameSession.restore(spec, Json.decodeFromString(SessionSnapshot.serializer(), json)) }.getOrNull() }
                ?: GameSession.start(spec, seed = System.nanoTime())
        }
        session = s
        version++
        board = s.board()
        lastTreatBonus = 0
        persist(s)
        val hasNext = !testMode && levels.levelCount() > levelId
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
            )
        }
        _resets.value++
        publish()
    }

    private fun publish() {
        val s = session ?: return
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
    }
}
