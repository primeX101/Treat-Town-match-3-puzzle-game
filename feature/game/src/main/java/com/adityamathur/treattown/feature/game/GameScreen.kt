package com.adityamathur.treattown.feature.game

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import com.adityamathur.treattown.core.data.GameSettings
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.feel.FeelCues
import com.adityamathur.treattown.feature.game.feel.Haptic
import com.adityamathur.treattown.feature.game.feel.Sfx
import com.adityamathur.treattown.feature.game.feel.perform
import com.adityamathur.treattown.feature.game.render.DessertPainter
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawDessert
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawSpecial
import com.adityamathur.treattown.feature.game.tutorial.TutorialStep
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adityamathur.treattown.core.data.BoosterType
import com.adityamathur.treattown.core.data.Economy
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.SessionStatus
import com.adityamathur.treattown.feature.game.anim.BoardAnimator
import com.adityamathur.treattown.feature.game.anim.CalloutKind
import com.adityamathur.treattown.feature.game.render.BoardView
import com.adityamathur.treattown.feature.game.render.rememberAnimationLoop
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HINT_DELAY_MS = 5_000L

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
    val interaction = remember { mutableIntStateOf(0) }

    val view = LocalView.current
    val currentSettings by rememberUpdatedState(state.settings)
    LaunchedEffect(state.settings.reducedMotion) { animator.reducedMotion = state.settings.reducedMotion }
    // Low-end phones (Android's low-RAM flag): a smaller particle budget keeps cascades smooth.
    LaunchedEffect(animator) {
        val am = view.context.getSystemService(android.app.ActivityManager::class.java)
        if (am?.isLowRamDevice == true) animator.maxParticles = BoardAnimator.LOW_END_PARTICLES
    }
    LaunchedEffect(viewModel, animator) {
        animator.onEvent = { e ->
            if (e is BoardEvent.GoalCollected) viewModel.onGoalCollected(e)
            FeelCues.cue(e)?.let { cue ->
                viewModel.sound.play(cue.sfx, cue.rate)
                if (currentSettings.haptics) cue.haptic?.let(view::perform)
            }
        }
        fun resync() {
            val frame = viewModel.currentFrame() ?: return
            animator.reset(frame.board)
            animator.version = frame.version
            tick.longValue++
            viewModel.onAnimationsFinished(frame.version)
        }
        launch { viewModel.resets.collect { resync() } }
        viewModel.turns.collect { turn ->
            animator.clearHint()
            if (animator.version == turn.fromVersion) {
                animator.enqueue(turn.events)
                animator.version = turn.toVersion
                // Nothing to play means nothing will report "finished": do it now.
                if (animator.isIdle) viewModel.onAnimationsFinished(turn.toVersion) else wake.trySend(Unit)
            } else {
                resync()
            }
        }
    }

    // Idle hint: after 5 s without input, pulse the best move.
    LaunchedEffect(state.inputLocked, state.paused, state.status, state.intro, state.tutorial, state.boosterMode, interaction.intValue) {
        if (state.inputLocked || state.paused || state.intro != null || state.tutorial != null ||
            state.boosterMode != BoosterMode.NONE || state.status != SessionStatus.PLAYING
        ) {
            return@LaunchedEffect
        }
        delay(HINT_DELAY_MS)
        viewModel.requestHint()
    }
    LaunchedEffect(state.hintToken) {
        state.hint?.let {
            animator.showHint(it)
            wake.trySend(Unit)
        }
    }

    // Fanfare or a gentle "aww" when the result card appears.
    LaunchedEffect(state.showResult, state.status) {
        if (!state.showResult) return@LaunchedEffect
        when (state.status) {
            SessionStatus.WON -> {
                viewModel.sound.play(Sfx.WIN)
                if (state.settings.haptics) view.perform(Haptic.CONFIRM)
            }
            SessionStatus.FAILED -> viewModel.sound.play(Sfx.FAIL)
            SessionStatus.PLAYING -> Unit
        }
    }

    BackHandler(enabled = !state.showResult) { viewModel.setPaused(!state.paused) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFFFE3EC), Color(0xFFFFF6EC), Color(0xFFE6F6FF)))),
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            when {
                state.loadError -> CenterMessage(stringResource(R.string.game_load_error), onExit)
                state.loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Strawberry)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.game_loading), color = Cocoa)
                }
                else -> GameContent(
                    state = state,
                    animator = animator,
                    tick = tick,
                    onSwap = viewModel::onSwap,
                    onTouch = {
                        animator.clearHint()
                        interaction.intValue++
                    },
                    onPause = { viewModel.setPaused(true) },
                    onBooster = viewModel::selectBooster,
                    onCellTap = viewModel::onCellTap,
                )
            }
        }

        val intro = state.intro
        if (intro != null && !state.showResult && !state.loading) {
            Scrim()
            IntroCard(intro, onDismiss = viewModel::dismissIntro, modifier = Modifier.align(Alignment.Center))
        }

        val tutorial = state.tutorial
        if (tutorial != null && intro == null && !state.showResult && !state.loading && !state.paused) {
            // The swap step is not a card: its bubble replaces the booster bar and the board stays live.
            if (tutorial.isCard) {
                Scrim()
                TutorialCard(
                    tutorial,
                    onDismiss = viewModel::dismissTutorial,
                    modifier = Modifier.align(if (tutorial == TutorialStep.BOOSTERS) Alignment.BottomCenter else Alignment.Center),
                )
            }
        }

        if (state.paused && !state.showResult) {
            Scrim()
            PauseCard(
                settings = state.settings,
                onSettings = viewModel::updateSettings,
                onResume = { viewModel.setPaused(false) },
                onQuit = {
                    viewModel.quit()
                    onExit()
                },
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (state.showResult) Scrim()
        AnimatedVisibility(
            visible = state.showResult,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            if (state.status == SessionStatus.WON) {
                WinCard(
                    state,
                    onNext = {
                        viewModel.onLeaveWin()
                        onNextLevel(state.levelId)
                    },
                    onExit = {
                        viewModel.onLeaveWin()
                        onExit()
                    },
                    onStar = { viewModel.sound.play(Sfx.STAR, 1f + 0.1f * it) },
                    onDoubleCoins = viewModel::doubleCoinsFromAd,
                )
            } else {
                FailCard(
                    state = state,
                    onBuyMoves = viewModel::buyExtraMoves,
                    onMovesFromAd = viewModel::movesFromAd,
                    onRetry = viewModel::retry,
                    onRefill = viewModel::refillLives,
                    onLifeFromAd = viewModel::lifeFromAd,
                    onExit = onExit,
                )
            }
        }
    }
}

@Composable
private fun Scrim() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    )
}

@Composable
private fun GameContent(
    state: GameUiState,
    animator: BoardAnimator,
    tick: MutableLongState,
    onSwap: (com.adityamathur.treattown.core.match3.Pos, com.adityamathur.treattown.core.match3.Pos) -> Unit,
    onTouch: () -> Unit,
    onPause: () -> Unit,
    onBooster: (BoosterType) -> Unit,
    onCellTap: (com.adityamathur.treattown.core.match3.Pos) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val pauseLabel = stringResource(R.string.game_pause)
            TextButton(onClick = onPause, modifier = Modifier.size(48.dp).semantics { contentDescription = pauseLabel }) {
                Text("❚❚", fontSize = 18.sp, color = Cocoa)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.testMode) stringResource(R.string.game_test_level) else stringResource(R.string.game_level_title, state.levelId),
                    style = MaterialTheme.typography.titleLarge,
                    color = Cocoa,
                    fontWeight = FontWeight.Bold,
                )
                DifficultyTag(state.difficulty)
                // Debug builds only: how often this level is failed on this device.
                state.debugStats?.let { Text(it, color = Strawberry, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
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
                inputEnabled = !state.inputLocked && !state.paused && state.intro == null && state.tutorial?.isCard != true,
                onSwap = onSwap,
                description = stringResource(R.string.game_board_description, animator.rows, animator.cols),
                modifier = Modifier.fillMaxWidth(),
                onTouch = onTouch,
                selectionMode = state.boosterMode != BoosterMode.NONE,
                onCellTap = onCellTap,
                marked = state.handSwapFirst,
                colorBlind = state.settings.colorBlind,
                reducedMotion = state.settings.reducedMotion,
                onlyMove = state.tutorialMove.takeIf { state.tutorial == TutorialStep.SWAP },
            )
            CalloutText(animator, tick, state.settings.reducedMotion)
        }
        if (state.tutorial == TutorialStep.SWAP) {
            TutorialBubble(stringResource(R.string.tutorial_swap), Modifier.padding(top = 10.dp, bottom = 10.dp))
        } else {
            BoosterBar(state, onBooster)
        }
    }
}

/** In-game boosters. Hammer and Hand Swap arm a mode (tap again to cancel); Shuffle fires at once. */
@Composable
private fun BoosterBar(state: GameUiState, onBooster: (BoosterType) -> Unit) {
    val hint = when (state.boosterMode) {
        BoosterMode.HAMMER -> stringResource(R.string.booster_hammer_hint)
        BoosterMode.HAND_SWAP -> stringResource(R.string.booster_hand_swap_hint)
        BoosterMode.NONE -> null
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(hint ?: "", color = Strawberry, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            for (type in listOf(BoosterType.HAMMER, BoosterType.HAND_SWAP, BoosterType.SHUFFLE)) {
                val count = state.boosters[type] ?: 0
                val active = (type == BoosterType.HAMMER && state.boosterMode == BoosterMode.HAMMER) ||
                    (type == BoosterType.HAND_SWAP && state.boosterMode == BoosterMode.HAND_SWAP)
                val usable = (count > 0 || state.testMode) && !state.inputLocked
                val label = "${boosterName(type)}, $count"
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) Color(0xFFFFE08A) else Color.White.copy(alpha = if (usable) 0.95f else 0.5f),
                    shadowElevation = if (active) 6.dp else 1.dp,
                    modifier = Modifier
                        .size(64.dp)
                        .clickable(enabled = usable || active, onClickLabel = boosterName(type)) { onBooster(type) }
                        .semantics { contentDescription = label },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BoosterIcon(type, 40.dp)
                        Surface(shape = RoundedCornerShape(10.dp), color = Strawberry, modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp)) {
                            Text(if (state.testMode) "∞" else "$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp))
                        }
                    }
                }
            }
        }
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
    val description = goalDescription(goal.goal, goal.remaining)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        GoalIcon(goal.goal)
        Spacer(Modifier.size(6.dp))
        if (goal.done) {
            Text("✓", color = Color(0xFF3FAE60), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        } else if (goal.goal !is GoalSpec.Score) {
            Text("${goal.remaining}", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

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
                drawStar(Offset(x, size.height / 2), size.height * 0.5f, if (score >= mark) StarGold else StarEmpty)
            }
        }
    }
}

@Composable
private fun CalloutText(animator: BoardAnimator, tick: MutableLongState, reducedMotion: Boolean) {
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
    val scale = if (t < 0.2f && !reducedMotion) 0.5f + 2.5f * t else 1f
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
private fun ResultSurface(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFFFFFBF6),
        shadowElevation = 12.dp,
        modifier = Modifier.padding(24.dp).widthIn(max = 420.dp),
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun WinCard(state: GameUiState, onNext: () -> Unit, onExit: () -> Unit, onStar: (index: Int) -> Unit, onDoubleCoins: () -> Unit) {
    // Stars pop in one by one with a ding.
    val pops = remember { List(3) { Animatable(0f) } }
    LaunchedEffect(state.stars, state.settings.reducedMotion) {
        delay(350)
        for (i in 0 until state.stars) {
            if (state.settings.reducedMotion) pops[i].snapTo(1f) else launch { pops[i].animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f)) }
            onStar(i)
            delay(320)
        }
    }
    ResultSurface {
        Text(
            stringResource(R.string.win_title),
            style = MaterialTheme.typography.headlineSmall,
            color = Cocoa,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        val starsText = stringResource(R.string.win_stars_description, state.stars)
        Canvas(Modifier.size(width = 180.dp, height = 56.dp).semantics { contentDescription = starsText }) {
            for (i in 0 until 3) {
                val cx = size.width * (0.2f + i * 0.3f)
                val r = size.height * (if (i == 1) 0.5f else 0.4f)
                drawStar(Offset(cx, size.height / 2), r, StarEmpty)
                val pop = pops[i].value
                if (i < state.stars && pop > 0f) drawStar(Offset(cx, size.height / 2), r * pop, StarGold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("${stringResource(R.string.game_score)}: ${state.score}", color = Cocoa, fontSize = 18.sp)
        if (state.treatBonusMoves > 0) {
            Text(stringResource(R.string.win_treat_bonus, state.treatBonusMoves), color = Strawberry, textAlign = TextAlign.Center)
        }
        if (state.rewardCoins > 0) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.win_coins, state.rewardCoins), color = Color(0xFFB8860B), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        if (state.coinsDoubled) {
            Text(stringResource(R.string.win_coins_doubled), color = Color(0xFF3FAE60), fontWeight = FontWeight.Bold)
        } else if (state.adReady && state.rewardCoins > 0 && !state.testMode) {
            Spacer(Modifier.height(10.dp))
            AdButton(stringResource(R.string.ad_double_coins), onClick = onDoubleCoins)
        }
        Spacer(Modifier.height(20.dp))
        if (state.hasNextLevel) {
            Button(
                onClick = onNext,
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.win_next)) }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.result_levels)) }
    }
}

@Composable
private fun FailCard(
    state: GameUiState,
    onBuyMoves: () -> Unit,
    onMovesFromAd: () -> Unit,
    onRetry: () -> Unit,
    onRefill: () -> Unit,
    onLifeFromAd: () -> Unit,
    onExit: () -> Unit,
) {
    ResultSurface {
        Text(
            stringResource(R.string.fail_title),
            style = MaterialTheme.typography.headlineSmall,
            color = Cocoa,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        // How close the goal was.
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            state.goals.filter { !it.done }.forEach { g ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GoalIcon(g.goal, 32.dp)
                    if (g.goal !is GoalSpec.Score) Text(" ${g.remaining}", color = Cocoa, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(
                if (state.goalsRemainingPct <= 30) R.string.fail_so_close else R.string.fail_goal_left,
                state.goalsRemainingPct,
            ),
            color = Cocoa,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onBuyMoves,
            enabled = state.coins >= Economy.EXTRA_MOVES_COST,
            colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(
                stringResource(R.string.fail_extra_moves, Economy.EXTRA_MOVES, Economy.EXTRA_MOVES_COST),
                textAlign = TextAlign.Center,
            )
        }
        Text(stringResource(R.string.coins_balance, state.coins), color = Cocoa.copy(alpha = 0.7f), fontSize = 13.sp)
        if (state.adReady && !state.adMovesUsed && !state.testMode) {
            Spacer(Modifier.height(8.dp))
            AdButton(stringResource(R.string.ad_extra_moves, Economy.EXTRA_MOVES), onClick = onMovesFromAd)
        }
        if (state.streakToWinBack > 0) {
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFFF0C2)) {
                Text(
                    stringResource(R.string.streak_win_back, state.streakToWinBack),
                    color = Cocoa,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (state.noLivesForRetry && state.lives?.canPlay != true) {
            Text(stringResource(R.string.lives_none_title), color = Cocoa, fontWeight = FontWeight.Bold)
            state.lives?.msToNext?.let { Text(stringResource(R.string.lives_next_in, formatCountdown(it)), color = Cocoa) }
            OutlinedButton(
                onClick = onRefill,
                enabled = state.coins >= Economy.REFILL_LIVES_COST,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.lives_refill, Economy.REFILL_LIVES_COST)) }
            if (state.adReady) {
                Spacer(Modifier.height(8.dp))
                AdButton(stringResource(R.string.ad_extra_life), onClick = onLifeFromAd)
            }
        } else {
            OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.fail_retry))
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onExit, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(stringResource(R.string.result_levels), color = Cocoa) }
    }
}

@Composable
private fun IntroCard(type: ObstacleType, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val (title, body) = when (type) {
        ObstacleType.CRATE -> R.string.intro_crate_title to R.string.intro_crate_body
        ObstacleType.FROSTING -> R.string.intro_frosting_title to R.string.intro_frosting_body
        ObstacleType.CHAIN -> R.string.intro_chain_title to R.string.intro_chain_body
        ObstacleType.GIFT_BOX -> R.string.intro_gift_title to R.string.intro_gift_body
        ObstacleType.COOKIE_JAR -> R.string.intro_jar_title to R.string.intro_jar_body
        ObstacleType.SYRUP -> R.string.intro_syrup_title to R.string.intro_syrup_body
    }
    Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = modifier.padding(24.dp).widthIn(max = 400.dp)) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.intro_new), color = Strawberry, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, color = Cocoa, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            val goal = if (type == ObstacleType.GIFT_BOX) GoalSpec.BringDown(1) else GoalSpec.ClearAll(type)
            GoalIcon(goal, 72.dp)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(body), color = Cocoa, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.intro_got_it)) }
        }
    }
}

@Composable
private fun TutorialCard(step: TutorialStep, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val (title, body) = when (step) {
        TutorialStep.SWAP, TutorialStep.GOALS -> R.string.tutorial_goals_title to R.string.tutorial_goals_body
        TutorialStep.ROCKET -> R.string.tutorial_rocket_title to R.string.tutorial_rocket_body
        TutorialStep.BOMB -> R.string.tutorial_bomb_title to R.string.tutorial_bomb_body
        TutorialStep.KITE -> R.string.tutorial_kite_title to R.string.tutorial_kite_body
        TutorialStep.RAINBOW -> R.string.tutorial_rainbow_title to R.string.tutorial_rainbow_body
        TutorialStep.BOOSTERS -> R.string.tutorial_boosters_title to R.string.tutorial_boosters_body
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFFFFFBF6),
        modifier = modifier.padding(horizontal = 24.dp, vertical = if (step == TutorialStep.BOOSTERS) 110.dp else 24.dp).widthIn(max = 400.dp),
    ) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, color = Cocoa, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            when (step) {
                TutorialStep.ROCKET -> SpecialIcon(SpecialType.ROCKET_H, TileColor.DONUT)
                TutorialStep.BOMB -> SpecialIcon(SpecialType.BOMB, TileColor.MACARON)
                TutorialStep.KITE -> SpecialIcon(SpecialType.KITE, TileColor.CUPCAKE)
                TutorialStep.RAINBOW -> SpecialIcon(SpecialType.RAINBOW, null)
                TutorialStep.BOOSTERS -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BoosterIcon(BoosterType.HAMMER, 48.dp)
                    BoosterIcon(BoosterType.HAND_SWAP, 48.dp)
                    BoosterIcon(BoosterType.SHUFFLE, 48.dp)
                }
                TutorialStep.SWAP, TutorialStep.GOALS -> Unit
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(body), color = Cocoa, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.intro_got_it), textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun SpecialIcon(type: SpecialType, color: TileColor?) {
    Canvas(Modifier.size(72.dp)) {
        with(DessertPainter) {
            if (color != null && type != SpecialType.RAINBOW) drawDessert(color)
            drawSpecial(type, color)
        }
    }
}

@Composable
private fun TutorialBubble(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFFFFFBF6),
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(max = 420.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(text, color = Cocoa, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(label, color = Cocoa, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PauseCard(
    settings: GameSettings,
    onSettings: ((GameSettings) -> GameSettings) -> Unit,
    onResume: () -> Unit,
    onQuit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = modifier.padding(24.dp).widthIn(max = 380.dp)) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.pause_title), style = MaterialTheme.typography.headlineSmall, color = Cocoa, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            SettingSwitch(stringResource(R.string.pause_sound), settings.sound) { on -> onSettings { it.copy(sound = on) } }
            SettingSwitch(stringResource(R.string.pause_music), settings.music) { on -> onSettings { it.copy(music = on) } }
            SettingSwitch(stringResource(R.string.pause_haptics), settings.haptics) { on -> onSettings { it.copy(haptics = on) } }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.pause_resume)) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onQuit, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.pause_quit)) }
            Text(stringResource(R.string.pause_quit_warning), color = Cocoa.copy(alpha = 0.7f), fontSize = 13.sp, textAlign = TextAlign.Center)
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
