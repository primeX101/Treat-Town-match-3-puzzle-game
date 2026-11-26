package com.adityamathur.treattown.feature.game

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.adityamathur.treattown.core.match3.Board
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.GameSession
import com.adityamathur.treattown.core.match3.GoalSpec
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
)

/** The board the UI should show for [version] (on first draw or to resync). */
data class BoardFrame(val version: Int, val board: Board)

/** Events that turn board [fromVersion] into [toVersion]. */
data class Turn(val fromVersion: Int, val toVersion: Int, val events: List<BoardEvent>)

@HiltViewModel
class GameViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val levels: LevelRepository,
) : ViewModel() {

    private val levelId = savedState.toRoute<GameRoute>().levelId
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
    }

    fun currentFrame(): BoardFrame? = board?.let { BoardFrame(version, it) }

    fun onSwap(a: Pos, b: Pos) {
        val s = session ?: return
        if (_ui.value.inputLocked || s.status != SessionStatus.PLAYING) return
        _ui.update { it.copy(inputLocked = true) }
        viewModelScope.launch {
            val turn = withContext(Dispatchers.Default) { s.swap(a, b) to s.board() }
            val (result, newBoard) = turn
            val from = version
            version++
            board = newBoard
            if (result.valid) {
                lastTreatBonus = result.treatBonusMoves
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

    fun retry() {
        savedState.remove<String>(KEY_SESSION)
        _ui.update { it.copy(showResult = false, inputLocked = true) }
        viewModelScope.launch { load(restart = true) }
    }

    private suspend fun load(restart: Boolean) {
        val spec = try {
            levels.level(levelId)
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
        val hasNext = levels.levelCount() > levelId
        _ui.update { it.copy(loading = false, hasNextLevel = hasNext, starScores = spec.starScores) }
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
    }
}
