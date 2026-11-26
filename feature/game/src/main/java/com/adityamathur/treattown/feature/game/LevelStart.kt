package com.adityamathur.treattown.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.dialog
import androidx.navigation.toRoute
import com.adityamathur.treattown.core.data.Economy
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data class LevelStartRoute(val levelId: Int)

data class LevelStartState(
    val levelId: Int,
    val spec: LevelSpec? = null,
    val bestStars: Int = 0,
    val lives: LivesStatus? = null,
    val coins: Int = 0,
    val starting: Boolean = false,
)

@HiltViewModel
class LevelStartViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val levels: LevelRepository,
    private val player: PlayerRepository,
) : ViewModel() {
    private val levelId = savedState.toRoute<LevelStartRoute>().levelId
    private val _state = MutableStateFlow(LevelStartState(levelId))
    val state: StateFlow<LevelStartState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val spec = runCatching { levels.level(levelId) }.getOrNull()
            _state.update { it.copy(spec = spec) }
        }
        viewModelScope.launch {
            player.progress.collect { p ->
                _state.update { it.copy(bestStars = p.stars[levelId] ?: 0, lives = player.livesStatus(p), coins = p.coins) }
            }
        }
    }

    /** Re-reads the timers (lives regenerate while the popup is open). */
    fun refreshLives() {
        viewModelScope.launch {
            val p = player.current()
            _state.update { it.copy(lives = player.livesStatus(p)) }
        }
    }

    fun play(onStarted: (Int) -> Unit) {
        if (_state.value.starting) return
        _state.update { it.copy(starting = true) }
        viewModelScope.launch {
            val ok = player.startLevel(levelId)
            _state.update { it.copy(starting = false) }
            if (ok) onStarted(levelId)
        }
    }

    fun refill() {
        viewModelScope.launch { player.refillLivesWithCoins() }
    }
}

fun NavGraphBuilder.levelStartDialog(onPlay: (levelId: Int) -> Unit, onDismiss: () -> Unit) {
    dialog<LevelStartRoute> {
        LevelStartDialog(onPlay = onPlay, onDismiss = onDismiss)
    }
}

@Composable
fun LevelStartDialog(
    onPlay: (Int) -> Unit,
    onDismiss: () -> Unit,
    viewModel: LevelStartViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val tick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            viewModel.refreshLives()
            tick.longValue++
        }
    }
    Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = Modifier.widthIn(max = 420.dp)) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.game_level_title, state.levelId),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Cocoa,
                    modifier = Modifier.weight(1f),
                )
                val close = stringResource(R.string.action_close)
                TextButton(onClick = onDismiss, modifier = Modifier.size(48.dp).semantics { contentDescription = close }) {
                    Text("✕", fontSize = 20.sp, color = Cocoa)
                }
            }
            state.spec?.difficulty?.let { DifficultyTag(it) }
            Spacer(Modifier.height(8.dp))
            BestStars(state.bestStars)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.level_start_goals), color = Cocoa, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                val template = remember(state.spec) { state.spec?.template() }
                state.spec?.goals?.forEach { goal ->
                    val target = when (goal) {
                        is GoalSpec.Collect -> goal.count
                        is GoalSpec.BringDown -> goal.count
                        is GoalSpec.ClearAll -> template?.obstacleLayers(goal.obstacle)
                        is GoalSpec.Score -> null
                    }
                    val description = goalDescription(goal, target ?: 0)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
                        GoalIcon(goal, 44.dp)
                        if (target != null) Text("$target", color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
            }
            state.spec?.let {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.level_start_moves, it.moves), color = Cocoa.copy(alpha = 0.7f))
            }
            // Boosters and the win-streak reward appear here in M5.
            Spacer(Modifier.height(20.dp))
            val lives = state.lives
            tick.longValue
            if (lives == null || lives.canPlay) {
                Button(
                    onClick = { viewModel.play(onPlay) },
                    enabled = state.spec != null && !state.starting,
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text(stringResource(R.string.level_start_play), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            } else {
                Text(stringResource(R.string.lives_none_title), color = Cocoa, fontWeight = FontWeight.Bold)
                lives.msToNext?.let { Text(stringResource(R.string.lives_next_in, formatCountdown(it)), color = Cocoa) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = viewModel::refill,
                    enabled = state.coins >= Economy.REFILL_LIVES_COST,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(stringResource(R.string.lives_refill, Economy.REFILL_LIVES_COST), textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
fun DifficultyTag(difficulty: Difficulty) {
    if (difficulty == Difficulty.NORMAL) return
    val (label, color) = when (difficulty) {
        Difficulty.HARD -> stringResource(R.string.difficulty_hard) to HardPurple
        else -> stringResource(R.string.difficulty_super_hard) to SuperHardRed
    }
    Surface(shape = RoundedCornerShape(10.dp), color = color) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
private fun BestStars(stars: Int) {
    val description = stringResource(R.string.win_stars_description, stars)
    Canvas(Modifier.size(width = 120.dp, height = 36.dp).semantics { contentDescription = description }) {
        for (i in 0 until 3) {
            drawStar(Offset(size.width * (0.2f + i * 0.3f), size.height / 2), size.height * 0.45f, if (i < stars) StarGold else StarEmpty)
        }
    }
}
