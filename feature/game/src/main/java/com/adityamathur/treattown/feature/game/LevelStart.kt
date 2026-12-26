package com.adityamathur.treattown.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.adityamathur.treattown.core.data.BoosterType
import com.adityamathur.treattown.core.data.Economy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.data.AdPlacement
import com.adityamathur.treattown.core.data.Ads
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
    /** A rewarded ad can give a life right now. */
    val adReady: Boolean = false,
    val coins: Int = 0,
    val starting: Boolean = false,
    val winStreak: Int = 0,
    /** Null until the saved counts are read (never show a wrong "0"). */
    val boosters: Map<BoosterType, Int>? = null,
    val selected: Set<BoosterType> = emptySet(),
)

@HiltViewModel
class LevelStartViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val levels: LevelRepository,
    private val player: PlayerRepository,
    private val ads: Ads,
) : ViewModel() {
    private val levelId = savedState.toRoute<LevelStartRoute>().levelId
    private val _state = MutableStateFlow(LevelStartState(levelId))
    val state: StateFlow<LevelStartState> = _state.asStateFlow()

    init {
        viewModelScope.launch { ads.rewardedReady.collect { r -> _state.update { it.copy(adReady = r) } } }
        viewModelScope.launch {
            val spec = runCatching { levels.level(levelId) }.getOrNull()
            _state.update { it.copy(spec = spec) }
        }
        viewModelScope.launch {
            player.progress.collect { p ->
                _state.update {
                    it.copy(
                        bestStars = p.stars[levelId] ?: 0,
                        lives = player.livesStatus(p),
                        coins = p.coins,
                        // A streak on hold for this level counts: winning it back is the point.
                        winStreak = if (p.streakAtRiskLevel == levelId) maxOf(p.winStreak, 0) else p.winStreak,
                        boosters = p.boosters,
                        selected = it.selected.filter { b -> (p.boosters[b] ?: 0) > 0 }.toSet(),
                    )
                }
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

    fun toggleBooster(type: BoosterType) = _state.update { s ->
        if ((s.boosters?.get(type) ?: 0) <= 0) s else s.copy(selected = if (type in s.selected) s.selected - type else s.selected + type)
    }

    /** Uses a life and the selected boosters, then starts with streak + booster specials. */
    fun play(onStarted: (levelId: Int, specials: String) -> Unit) {
        if (_state.value.starting) return
        _state.update { it.copy(starting = true) }
        viewModelScope.launch {
            val specials = player.startLevel(levelId, _state.value.selected)
            _state.update { it.copy(starting = false, selected = emptySet()) }
            if (specials != null) onStarted(levelId, specials.joinToString(",") { it.name })
        }
    }

    fun refill() {
        viewModelScope.launch { player.refillLivesWithCoins() }
    }

    /** Watch a rewarded ad for one life. */
    fun lifeFromAd() {
        ads.showRewarded(AdPlacement.EXTRA_LIFE) { viewModelScope.launch { player.addLifeFromAd() } }
    }
}

fun NavGraphBuilder.levelStartDialog(onPlay: (levelId: Int, specials: String) -> Unit, onDismiss: () -> Unit) {
    dialog<LevelStartRoute> {
        LevelStartDialog(onPlay = onPlay, onDismiss = onDismiss)
    }
}

@Composable
fun LevelStartDialog(
    onPlay: (Int, String) -> Unit,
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
        // On short screens (landscape, large fonts) the details scroll and Play stays in view.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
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
            Spacer(Modifier.height(14.dp))
            StreakBanner(state.winStreak)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.level_start_boosters), color = Cocoa, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (type in listOf(BoosterType.ROCKET, BoosterType.BOMB, BoosterType.RAINBOW)) {
                    val known = state.boosters != null
                    val count = state.boosters?.get(type) ?: 0
                    val on = type in state.selected
                    val name = boosterName(type)
                    val label = if (on) stringResource(R.string.booster_selected, name) else stringResource(R.string.booster_count, name, count)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (on) Color(0xFFFFE08A) else Color.White,
                        border = androidx.compose.foundation.BorderStroke(2.dp, if (on) StarGold else Color(0xFFEADBD0)),
                        modifier = Modifier
                            .size(64.dp)
                            .toggleable(value = on, enabled = count > 0, role = androidx.compose.ui.semantics.Role.Checkbox) { viewModel.toggleBooster(type) }
                            .semantics { contentDescription = label },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(Modifier.alpha(if (count > 0 || !known) 1f else 0.35f)) { BoosterIcon(type, 40.dp) }
                            Text(
                                if (on) "✓" else if (known) "$count" else "…",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).background(Strawberry, RoundedCornerShape(8.dp)).padding(horizontal = 5.dp),
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val lives = state.lives
            tick.longValue
            if (lives == null || lives.canPlay) {
                Button(
                    onClick = { viewModel.play(onPlay) },
                    enabled = state.spec != null && !state.starting,
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.level_start_play), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            } else {
                Text(stringResource(R.string.lives_none_title), color = Cocoa, fontWeight = FontWeight.Bold)
                lives.msToNext?.let { Text(stringResource(R.string.lives_next_in, formatCountdown(it)), color = Cocoa) }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = viewModel::refill,
                    enabled = state.coins >= Economy.REFILL_LIVES_COST,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.lives_refill, Economy.REFILL_LIVES_COST), textAlign = TextAlign.Center) }
                if (state.adReady) {
                    Spacer(Modifier.height(8.dp))
                    AdButton(stringResource(R.string.ad_extra_life), onClick = viewModel::lifeFromAd)
                }
            }
        }
        }
    }
}

@Composable
private fun StreakBanner(streak: Int) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF0C2), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (streak <= 0) {
                Text(stringResource(R.string.streak_hint), color = Cocoa, textAlign = TextAlign.Center, fontSize = 14.sp)
            } else {
                Text(stringResource(R.string.streak_title, streak), color = Cocoa, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.streak_reward), color = Cocoa, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val types = listOf(BoosterType.ROCKET, BoosterType.BOMB, BoosterType.HAMMER).take(streak.coerceAtMost(3))
                    types.forEachIndexed { i, t ->
                        // Streak gives Rocket, Bomb, then a Kite (drawn as a kite special).
                        if (i < 2) BoosterIcon(t, 30.dp) else Canvas(Modifier.size(30.dp)) {
                            with(com.adityamathur.treattown.feature.game.render.DessertPainter) {
                                drawDessert(com.adityamathur.treattown.core.match3.TileColor.MUFFIN)
                                drawSpecial(com.adityamathur.treattown.core.match3.SpecialType.KITE, com.adityamathur.treattown.core.match3.TileColor.MUFFIN)
                            }
                        }
                    }
                }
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
