package com.adityamathur.treattown.feature.meta.town

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.adityamathur.treattown.core.data.BoosterType
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import com.adityamathur.treattown.core.data.Reward
import com.adityamathur.treattown.feature.meta.R
import com.adityamathur.treattown.feature.meta.map.TopBar
import kotlinx.serialization.Serializable

/** Home: the town being restored. Start destination of the app. */
@Serializable
data object TownRoute

/** @param onDaily opens today's challenge, given its level. */
fun NavGraphBuilder.townScreen(onPlay: (Int) -> Unit, onMap: () -> Unit, onSettings: () -> Unit, onShop: () -> Unit, onDaily: (Int) -> Unit, onRush: () -> Unit) {
    composable<TownRoute> { TownScreen(onPlay, onMap, onSettings, onShop, onDaily, onRush) }
}

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val Gold = Color(0xFFFFC83D)

@Composable
fun TownScreen(onPlay: (Int) -> Unit, onMap: () -> Unit, onSettings: () -> Unit, onShop: () -> Unit, onDaily: (Int) -> Unit, onRush: () -> Unit, viewModel: TownViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var panel by remember { mutableStateOf(Panel.NONE) }
    BackHandler(enabled = panel != Panel.NONE) { panel = Panel.NONE }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.notificationPromptDone(granted)
    }
    val justRestored by viewModel.justRestored.collectAsStateWithLifecycle()
    val chest by viewModel.openedChest.collectAsStateWithLifecycle()
    val pop = remember { Animatable(1f) }
    LaunchedEffect(justRestored) {
        if (justRestored != null) {
            pop.snapTo(0f)
            pop.animateTo(1f, tween(900))
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFFFFF6EC))) {
        if (state.loading) {
            CircularProgressIndicator(color = Strawberry, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        val chapterName = stringResource(TownContent.chapterName(state.chapter))
        val header: @Composable () -> Unit = {
            TopBar(lives = state.lives, coins = state.coins, stars = state.stars)
            FeatureRow(state) { p ->
                when (p) {
                    Panel.SETTINGS -> onSettings()
                    Panel.SHOP -> onShop()
                    Panel.QUESTS -> {
                        viewModel.openQuests()
                        panel = p
                    }
                    else -> panel = p
                }
            }
        }
        val chapter: @Composable () -> Unit = {
            Text(chapterName, color = Cocoa, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, textAlign = TextAlign.Center)
            Text(stringResource(R.string.town_progress, state.chapterDone, state.chapterTasks), color = Cocoa.copy(alpha = 0.75f))
            LinearProgressIndicator(
                progress = { state.chapterDone / state.chapterTasks.toFloat() },
                color = Strawberry,
                trackColor = Color.White,
                drawStopIndicator = {},
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            )
        }
        val sceneDescription = stringResource(R.string.town_scene_description, chapterName, state.chapterDone, state.chapterTasks)
        val scene: @Composable (Modifier) -> Unit = { modifier ->
            Surface(
                shape = RoundedCornerShape(24.dp),
                shadowElevation = 4.dp,
                modifier = modifier.aspectRatio(4f / 3f).semantics { contentDescription = sceneDescription },
            ) {
                TownScene(state.chapter, state.done, justRestored, pop.value, Modifier.fillMaxSize())
            }
        }
        val actions: @Composable () -> Unit = {
            when {
                state.chestReady -> ChestPrompt(chapterName, viewModel::openChest)
                state.allRestored -> Text(
                    stringResource(R.string.town_coming_soon),
                    color = Cocoa, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
                else -> state.nextTask?.let { task -> TaskCard(task.id, task.cost, state.stars) { viewModel.restore(task) } }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onPlay(state.currentLevel) },
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 60.dp),
            ) { Text(stringResource(R.string.town_play_level, state.currentLevel), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(10.dp))
            ModeCards(state, onDaily = { viewModel.openDaily(onDaily) }, onRush = onRush, modifier = Modifier.padding(horizontal = 16.dp))
            OutlinedButton(
                onClick = onMap,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.town_map), color = Cocoa) }
        }

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (maxWidth > maxHeight) {
                // Landscape: the town on the left, everything to tap on the right.
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp, top = 6.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        chapter()
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { scene(Modifier) }
                    }
                    Column(
                        Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        header()
                        actions()
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    header()
                    chapter()
                    scene(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 640.dp).fillMaxWidth())
                    actions()
                }
            }
        }
        when (panel) {
            Panel.NONE -> Unit
            Panel.GIFT -> GiftPanel(state, onClaim = viewModel::claimGift, onDouble = viewModel::doubleGift, onClose = { panel = Panel.NONE })
            Panel.QUESTS -> QuestsPanel(state, onClaim = viewModel::claimQuest, onClaimWeekly = viewModel::claimWeekly, onClose = { panel = Panel.NONE })
            Panel.EVENT -> if (state.event != null) {
                EventPanel(state, System.currentTimeMillis(), onClaim = viewModel::claimEventTier, onPlay = {
                    panel = Panel.NONE
                    onPlay(state.currentLevel)
                }, onClose = { panel = Panel.NONE })
            } else {
                panel = Panel.NONE
            }
            Panel.PIGGY -> PiggyPanel(state, onBreak = viewModel::breakPiggy, onClose = { panel = Panel.NONE })
            Panel.TROPHIES -> TrophiesPanel(state, onClaim = viewModel::claimTrophy, onClose = { panel = Panel.NONE })
            Panel.SETTINGS, Panel.SHOP -> Unit // their own screens
        }

        // Ask for notifications at a natural moment (after a few levels), not on first launch.
        if (state.askNotifications && state.story == null && panel == Panel.NONE && chest == null) {
            NotificationPrompt(
                onAllow = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.notificationPromptDone(true)
                    }
                },
                onLater = { viewModel.notificationPromptDone(false) },
            )
        }

        state.story?.let { beat -> StoryDialog(beat, onDone = { viewModel.storySeen(beat.id) }) }
        chest?.let { ChestDialog(it, onDone = viewModel::dismissChest) }
    }
}

@Composable
private fun TaskCard(id: String, cost: Int, stars: Int, onRestore: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 2.dp, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.town_next_task), color = Cocoa.copy(alpha = 0.6f), fontSize = 13.sp)
                Text(stringResource(TownContent.taskTitle(id)), color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (stars < cost) Text(stringResource(R.string.town_need_stars), color = Strawberry, fontSize = 13.sp)
            }
            val costLabel = stringResource(R.string.town_cost_description, cost)
            Button(
                onClick = onRestore,
                enabled = stars >= cost,
                colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                modifier = Modifier.height(52.dp).semantics { contentDescription = costLabel },
            ) {
                Text("★ $cost  ", color = Gold, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.town_restore))
            }
        }
    }
}

@Composable
private fun ChestPrompt(chapterName: String, onOpen: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.town_chapter_done, chapterName), color = Cocoa, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onOpen, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8860B)), modifier = Modifier.fillMaxWidth().height(56.dp)) {
            ChestIcon()
            Text("  " + stringResource(R.string.town_open_chest), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ChestIcon() {
    Canvas(Modifier.size(28.dp)) {
        val s = size.minDimension
        drawRoundRect(Color(0xFF8A5528), topLeft = androidx.compose.ui.geometry.Offset(0f, s * 0.35f), size = androidx.compose.ui.geometry.Size(s, s * 0.6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.1f))
        drawRoundRect(Color(0xFFB9783F), topLeft = androidx.compose.ui.geometry.Offset(0f, s * 0.1f), size = androidx.compose.ui.geometry.Size(s, s * 0.32f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.12f))
        drawRect(Gold, topLeft = androidx.compose.ui.geometry.Offset(s * 0.42f, s * 0.3f), size = androidx.compose.ui.geometry.Size(s * 0.16f, s * 0.22f))
    }
}

/** Story dialogue: one line at a time, tap Next. Shown once per beat. */
@Composable
private fun StoryDialog(beat: StoryBeat, onDone: () -> Unit) {
    var index by remember(beat.id) { mutableIntStateOf(0) }
    val line = beat.lines[index.coerceAtMost(beat.lines.lastIndex)]
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = Modifier.safeDrawingPadding().padding(16.dp).fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val name = stringResource(line.speaker.nameRes)
                    Box(Modifier.size(48.dp).clip(CircleShape).background(line.speaker.color), contentAlignment = Alignment.Center) {
                        Text(name.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(name, color = line.speaker.color, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text(stringResource(line.text), color = Cocoa, fontSize = 17.sp)
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { if (index < beat.lines.lastIndex) index++ else onDone() },
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.align(Alignment.End).height(48.dp),
                ) { Text(stringResource(R.string.town_next)) }
            }
        }
    }
}

@Composable
private fun ChestDialog(reward: Reward, onDone: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = Modifier.padding(24.dp).widthIn(max = 400.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.reward_title), color = Cocoa, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Spacer(Modifier.height(12.dp))
                if (reward.coins > 0) Text(stringResource(R.string.town_chest_coins, reward.coins), color = Color(0xFFB8860B), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                reward.boosters.forEach { (type, n) ->
                    Text(stringResource(R.string.town_chest_booster, n, boosterLabel(type)), color = Cocoa, fontSize = 17.sp)
                }
                if (reward.unlimitedLivesMinutes > 0) {
                    Text(stringResource(R.string.town_chest_lives, reward.unlimitedLivesMinutes), color = Strawberry, fontSize = 17.sp)
                }
                Spacer(Modifier.height(20.dp))
                Button(onClick = onDone, colors = ButtonDefaults.buttonColors(containerColor = Strawberry), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(stringResource(R.string.town_collect))
                }
            }
        }
    }
}

@Composable
private fun boosterLabel(type: BoosterType): String = stringResource(
    when (type) {
        BoosterType.ROCKET -> R.string.booster_name_rocket
        BoosterType.BOMB -> R.string.booster_name_bomb
        BoosterType.RAINBOW -> R.string.booster_name_rainbow
        BoosterType.HAMMER -> R.string.booster_name_hammer
        BoosterType.HAND_SWAP -> R.string.booster_name_hand_swap
        BoosterType.SHUFFLE -> R.string.booster_name_shuffle
    },
)
