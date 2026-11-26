package com.adityamathur.treattown.feature.game

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.SessionStatus
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.anim.BoardAnimator
import com.adityamathur.treattown.feature.game.anim.CalloutKind
import com.adityamathur.treattown.feature.game.render.BoardView
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawDessert
import com.adityamathur.treattown.feature.game.render.rememberAnimationLoop
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.sin

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val StarGold = Color(0xFFFFC83D)

@Composable
fun GameScreen(
    onExit: () -> Unit,
    onNextLevel: (currentLevel: Int) -> Unit,
    viewModel: GameViewModel = hiltViewModel(),
) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val animator = remember { BoardAnimator() }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val tick = rememberAnimationLoop(animator, wake, onFinished = viewModel::onAnimationsFinished)

    LaunchedEffect(viewModel, animator) {
        animator.onEvent = { e -> if (e is BoardEvent.GoalCollected) viewModel.onGoalCollected(e) }
        fun resync() {
            val frame = viewModel.currentFrame() ?: return
            animator.reset(frame.board)
            animator.version = frame.version
            tick.longValue++
            viewModel.onAnimationsFinished(frame.version)
        }
        launch { viewModel.resets.collect { resync() } }
        viewModel.turns.collect { turn ->
            if (animator.version == turn.fromVersion) {
                animator.enqueue(turn.events)
                animator.version = turn.toVersion
                wake.trySend(Unit)
            } else {
                resync()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFFFE3EC), Color(0xFFFFF6EC), Color(0xFFE6F6FF))))
            .safeDrawingPadding(),
    ) {
        when {
            state.loadError -> CenterMessage(stringResource(R.string.game_load_error), onExit)
            state.loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Strawberry)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.game_loading), color = Cocoa)
            }
            else -> GameContent(state, animator, tick, viewModel, onExit)
        }

        AnimatedVisibility(
            visible = state.showResult,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            ResultCard(
                state = state,
                onNext = { onNextLevel(state.levelId) },
                onRetry = viewModel::retry,
                onExit = onExit,
            )
        }
    }
}

@Composable
private fun GameContent(
    state: GameUiState,
    animator: BoardAnimator,
    tick: MutableLongState,
    viewModel: GameViewModel,
    onExit: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val backLabel = stringResource(R.string.game_back)
            TextButton(onClick = onExit, modifier = Modifier.size(48.dp).semantics { contentDescription = backLabel }) {
                Text("‹", fontSize = 30.sp, color = Cocoa)
            }
            Text(
                stringResource(R.string.game_level_title, state.levelId),
                style = MaterialTheme.typography.titleLarge,
                color = Cocoa,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            MovesBadge(state.movesLeft)
        }
        Spacer(Modifier.height(8.dp))
        GoalsRow(state.goals)
        Spacer(Modifier.height(8.dp))
        ScoreBar(state.score, state.starScores)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            BoardView(
                animator = animator,
                tick = tick,
                inputEnabled = !state.inputLocked,
                onSwap = viewModel::onSwap,
                description = stringResource(R.string.game_board_description, animator.rows, animator.cols),
                modifier = Modifier.fillMaxWidth(),
            )
            CalloutText(animator, tick)
        }
        // Booster bar arrives in M5.
        Spacer(Modifier.height(56.dp))
    }
}

@Composable
private fun MovesBadge(moves: Int) {
    val label = stringResource(R.string.game_moves)
    Surface(shape = RoundedCornerShape(16.dp), color = Strawberry, modifier = Modifier.semantics { contentDescription = "$label $moves" }) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = Color.White, fontSize = 11.sp)
            Text("$moves", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GoalsRow(goals: List<GoalUi>) {
    Surface(shape = RoundedCornerShape(18.dp), color = Color.White.copy(alpha = 0.8f), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            goals.forEach { GoalChip(it) }
        }
    }
}

@Composable
private fun GoalChip(goal: GoalUi) {
    val description = when (val g = goal.goal) {
        is GoalSpec.Collect -> stringResource(R.string.game_goal_collect_description, goal.remaining, dessertName(g.color))
        is GoalSpec.Score -> stringResource(R.string.game_goal_score_description, g.points)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        when (val g = goal.goal) {
            is GoalSpec.Collect -> Canvas(Modifier.size(36.dp)) { drawDessert(g.color) }
            is GoalSpec.Score -> Text(stringResource(R.string.game_goal_score, g.points), color = Cocoa, fontSize = 14.sp)
        }
        Spacer(Modifier.size(6.dp))
        if (goal.done) {
            Text("✓", color = Color(0xFF3FAE60), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        } else if (goal.goal is GoalSpec.Collect) {
            Text("${goal.remaining}", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun dessertName(color: TileColor): String = stringResource(
    when (color) {
        TileColor.CUPCAKE -> R.string.dessert_cupcake
        TileColor.DONUT -> R.string.dessert_donut
        TileColor.MACARON -> R.string.dessert_macaron
        TileColor.COOKIE -> R.string.dessert_cookie
        TileColor.CHERRY -> R.string.dessert_cherry
        TileColor.MUFFIN -> R.string.dessert_muffin
    },
)

/** Score bar with marks for 1, 2 and 3 stars. */
@Composable
private fun ScoreBar(score: Int, starScores: List<Int>) {
    if (starScores.size != 3) return
    val max = starScores[2] * 1.15f
    val label = stringResource(R.string.game_score)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label $score" }) {
        Text("$label  $score", color = Cocoa, fontSize = 13.sp)
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val barH = size.height * 0.5f
            val top = (size.height - barH) / 2
            drawRoundRect(Color.White, topLeft = Offset(0f, top), size = Size(size.width, barH), cornerRadius = CornerRadius(barH / 2))
            val fill = (score / max).coerceIn(0f, 1f) * size.width
            if (fill > 0f) {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(0xFFFF9CC3), Strawberry)),
                    topLeft = Offset(0f, top), size = Size(fill, barH), cornerRadius = CornerRadius(barH / 2),
                )
            }
            starScores.forEach { mark ->
                val x = (mark / max) * size.width
                drawStar(Offset(x, size.height / 2), size.height * 0.5f, if (score >= mark) StarGold else Color(0xFFE0D2C8))
            }
        }
    }
}

private fun DrawScope.drawStar(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = Math.toRadians(-90.0 + i * 36.0)
        val p = Offset(center.x + (r * kotlin.math.cos(angle)).toFloat(), center.y + (r * sin(angle)).toFloat())
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color)
}

@Composable
private fun CalloutText(animator: BoardAnimator, tick: MutableLongState) {
    tick.longValue // recompose with the animation frames while a callout shows
    val callout = animator.callout ?: return
    val text = stringResource(
        when (callout.kind) {
            CalloutKind.YUM -> R.string.callout_yum
            CalloutKind.AWESOME -> R.string.callout_awesome
            CalloutKind.INCREDIBLE -> R.string.callout_incredible
            CalloutKind.TREAT_TASTIC -> R.string.callout_treat_tastic
            CalloutKind.TREAT_BONUS -> R.string.callout_treat_bonus
        },
    )
    val t = callout.progress
    val scale = if (t < 0.2f) 0.5f + 2.5f * t else 1f
    val alpha = if (t > 0.75f) (1f - t) / 0.25f else 1f
    Text(
        text,
        fontSize = 40.sp,
        fontWeight = FontWeight.ExtraBold,
        color = Color.White.copy(alpha = alpha),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .background(Strawberry.copy(alpha = 0.85f * alpha))
            .padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

@Composable
private fun ResultCard(state: GameUiState, onNext: () -> Unit, onRetry: () -> Unit, onExit: () -> Unit) {
    val won = state.status == SessionStatus.WON
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFFFFFBF6),
        shadowElevation = 12.dp,
        modifier = Modifier.padding(24.dp).widthIn(max = 420.dp),
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(if (won) R.string.win_title else R.string.fail_title),
                style = MaterialTheme.typography.headlineSmall,
                color = Cocoa,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            if (won) {
                val starsText = stringResource(R.string.win_stars_description, state.stars)
                Canvas(Modifier.size(width = 180.dp, height = 56.dp).semantics { contentDescription = starsText }) {
                    for (i in 0 until 3) {
                        val cx = size.width * (0.2f + i * 0.3f)
                        val r = size.height * (if (i == 1) 0.5f else 0.4f)
                        drawStar(Offset(cx, size.height / 2), r, if (i < state.stars) StarGold else Color(0xFFE0D2C8))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("${stringResource(R.string.game_score)}: ${state.score}", color = Cocoa, fontSize = 18.sp)
                if (state.treatBonusMoves > 0) {
                    Text(stringResource(R.string.win_treat_bonus, state.treatBonusMoves), color = Strawberry, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(20.dp))
                if (state.hasNextLevel) {
                    Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.win_next)) }
                }
            } else {
                Text(stringResource(R.string.fail_so_close, state.goalsRemainingPct), color = Cocoa, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.fail_retry)) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.result_levels)) }
        }
    }
}

@Composable
private fun CenterMessage(text: String, onExit: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = Cocoa, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onExit) { Text(stringResource(R.string.game_back)) }
    }
}
