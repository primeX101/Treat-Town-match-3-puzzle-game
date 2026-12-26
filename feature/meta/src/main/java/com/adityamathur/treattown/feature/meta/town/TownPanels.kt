package com.adityamathur.treattown.feature.meta.town

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adityamathur.treattown.core.data.DailyGift
import com.adityamathur.treattown.core.data.EventTheme
import com.adityamathur.treattown.core.data.Events
import com.adityamathur.treattown.core.data.Piggy
import com.adityamathur.treattown.core.data.Purchases
import com.adityamathur.treattown.core.data.DailyChallenge
import com.adityamathur.treattown.core.data.TimeRush
import com.adityamathur.treattown.core.data.Trophies
import com.adityamathur.treattown.core.data.Trophy
import com.adityamathur.treattown.core.data.QuestState
import com.adityamathur.treattown.core.data.QuestType
import com.adityamathur.treattown.core.data.Quests
import com.adityamathur.treattown.core.data.Reward
import com.adityamathur.treattown.feature.meta.R

enum class Panel { NONE, GIFT, QUESTS, EVENT, PIGGY, TROPHIES, SHOP, SETTINGS }

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val Gold = Color(0xFFFFC83D)

/** Round shortcut buttons on the home screen, with a dot when something can be collected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeatureRow(state: TownUiState, onOpen: (Panel) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    // All shortcuts on one line if they fit (buttons shrink to 56 dp), otherwise two even rows.
    val count = if (state.event != null) 7 else 6
    val gap = 4.dp
    val oneRow = 56.dp * count + gap * (count - 1) + 32.dp <= maxWidth
    val perRow = if (oneRow) count else (count + 1) / 2
    val itemWidth = ((maxWidth - 32.dp - gap * (perRow - 1)) / perRow).coerceIn(56.dp, 76.dp) // 8 dp slack for rounding
    FlowRow(
        maxItemsInEachRow = perRow,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        FeatureButton(itemWidth, stringResource(R.string.feature_daily_gift), state.giftClaimable, { GiftIcon() }) { onOpen(Panel.GIFT) }
        FeatureButton(itemWidth, stringResource(R.string.feature_quests), state.questsClaimable > 0, { QuestIcon() }) { onOpen(Panel.QUESTS) }
        state.event?.let { e ->
            FeatureButton(itemWidth, stringResource(themeName(e.config.theme)), state.eventClaimable, { ThemeIcon(e.config.theme) }) { onOpen(Panel.EVENT) }
        }
        FeatureButton(itemWidth, stringResource(R.string.feature_piggy), state.piggyCoins >= Piggy.CAPACITY, { PiggyIcon(state.piggyCoins / Piggy.CAPACITY.toFloat()) }) { onOpen(Panel.PIGGY) }
        FeatureButton(itemWidth, stringResource(R.string.feature_trophies), state.trophiesClaimable, { TrophyIcon(tier = 3) }) { onOpen(Panel.TROPHIES) }
        FeatureButton(itemWidth, stringResource(R.string.feature_shop), state.starterPackOffer, { ShopIcon() }) { onOpen(Panel.SHOP) }
        FeatureButton(itemWidth, stringResource(R.string.feature_settings), false, { GearIcon() }) { onOpen(Panel.SETTINGS) }
    }
}

@Composable
private fun FeatureButton(width: androidx.compose.ui.unit.Dp, label: String, badge: Boolean, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = label, onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button },
    ) {
        Box {
            Surface(shape = CircleShape, color = Color.White, shadowElevation = 2.dp, modifier = Modifier.size(minOf(52.dp, width - 4.dp))) {
                Box(contentAlignment = Alignment.Center) { icon() }
            }
            if (badge) Box(Modifier.size(14.dp).align(Alignment.TopEnd).clip(CircleShape).background(Strawberry).border(2.dp, Color.White, CircleShape))
        }
        // One line that shrinks to fit, so long words (German, Russian) never break mid-word.
        BasicText(
            label,
            style = TextStyle(color = Cocoa, fontSize = 11.sp, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        )
    }
}

/** Shared frame for the home panels. */
@Composable
fun PanelFrame(title: String, onClose: () -> Unit, accent: Color = Strawberry, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))
            .clickable(interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = Modifier.safeDrawingPadding().padding(16.dp).widthIn(max = 460.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, modifier = Modifier.weight(1f))
                    val close = stringResource(R.string.panel_close)
                    TextButton(onClick = onClose, modifier = Modifier.size(48.dp).semantics { contentDescription = close }) { Text("✕", color = Cocoa, fontSize = 20.sp) }
                }
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
fun RewardText(reward: Reward) {
    val parts = buildList {
        if (reward.coins > 0) add(stringResource(R.string.town_chest_coins, reward.coins))
        reward.boosters.forEach { (t, n) -> add(stringResource(R.string.town_chest_booster, n, boosterLabelFor(t))) }
        if (reward.unlimitedLivesMinutes > 0) add(stringResource(R.string.reward_lives_short, reward.unlimitedLivesMinutes))
    }
    Text(parts.joinToString(", "), color = Cocoa, fontSize = 13.sp, textAlign = TextAlign.Center)
}

// ---------------------------------------------------------------- daily gift

@Composable
fun GiftPanel(state: TownUiState, onClaim: () -> Unit, onDouble: () -> Unit, onClose: () -> Unit) {
    PanelFrame(stringResource(R.string.feature_daily_gift), onClose) {
        Text(stringResource(R.string.gift_subtitle), color = Cocoa)
        Spacer(Modifier.height(12.dp))
        val claimedThisCycle = if (state.giftClaimable) state.giftIndex else (state.giftIndex + 6) % 7 + 1
        DailyGift.rewards.chunked(4).forEachIndexed { row, chunk ->
            // Every card in a row is as tall as its longest text, so nothing is cut off.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 8.dp)) {
                chunk.forEachIndexed { i, reward ->
                    val day = row * 4 + i
                    val today = state.giftClaimable && day == state.giftIndex
                    val done = day < claimedThisCycle && !(state.giftClaimable && day >= state.giftIndex)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            today -> Color(0xFFFFE08A)
                            done -> Color(0xFFDDF3E2)
                            else -> Color.White
                        },
                        border = androidx.compose.foundation.BorderStroke(2.dp, if (today) Gold else Color(0xFFEADBD0)),
                        modifier = Modifier.weight(if (day == 6) 2f else 1f).fillMaxHeight().heightIn(min = 88.dp),
                    ) {
                        Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(stringResource(R.string.gift_day, day + 1), color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            if (day == 6) GiftIcon(30.dp) else Spacer(Modifier.height(2.dp))
                            RewardText(reward)
                            if (done) Text("✓", color = Color(0xFF3FAE60), fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // The big Day 7 card takes the two free places of the second row.
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onClaim,
            enabled = state.giftClaimable,
            colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(if (state.giftClaimable) R.string.gift_claim else R.string.gift_come_back)) }
        if (state.giftDoublable && state.adReady) {
            Spacer(Modifier.height(8.dp))
            AdButton(stringResource(R.string.gift_double), onClick = onDouble)
        }
    }
}

/** A button that plays a rewarded ad (green, with a play triangle). */
@Composable
fun AdButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3FAE60)),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            val s = size.minDimension
            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(s * 0.15f, 0f); lineTo(s, s / 2); lineTo(s * 0.15f, s); close() }, Color.White)
        }
        Spacer(Modifier.size(8.dp))
        Text(text, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- trophies

@Composable
fun TrophiesPanel(state: TownUiState, onClaim: (Trophy) -> Unit, onClose: () -> Unit) {
    PanelFrame(stringResource(R.string.feature_trophies), onClose) {
        state.trophies.forEach { TrophyRow(it) { onClaim(it.trophy) } }
    }
}

@Composable
private fun TrophyRow(t: TrophyUi, onClaim: () -> Unit) {
    val tiers = t.trophy.targets.size
    val complete = t.claimed >= tiers
    // The tier being worked on: the next one to collect.
    val tier = t.claimed.coerceAtMost(tiers - 1)
    val target = t.trophy.targets[tier]
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TrophyIcon(tier = t.claimed, 40.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(trophyName(t.trophy)), color = Cocoa, fontWeight = FontWeight.Bold)
                Text(stringResource(trophyText(t.trophy), target.toInt()), color = Cocoa.copy(alpha = 0.75f), fontSize = 12.sp)
                LinearProgressIndicator(
                    progress = { (t.value / target.toFloat()).coerceIn(0f, 1f) },
                    color = Gold, trackColor = Color(0xFFF1E6DC), drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Text("${t.value.coerceAtMost(target)} / $target", color = Cocoa.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            if (complete) {
                Text("✓", color = Color(0xFF3FAE60), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            } else {
                Button(
                    onClick = onClaim, enabled = t.reached > t.claimed,
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.quests_coins, Trophies.coins[tier])) }
            }
        }
    }
}

private fun trophyName(t: Trophy): Int = when (t) {
    Trophy.EXPLORER -> R.string.trophy_explorer
    Trophy.STAR_COLLECTOR -> R.string.trophy_stars
    Trophy.SWEET_TOOTH -> R.string.trophy_desserts
    Trophy.FIREWORKS -> R.string.trophy_specials
    Trophy.COMBO_CHEF -> R.string.trophy_combos
    Trophy.CLEANER -> R.string.trophy_obstacles
    Trophy.TOWN_BUILDER -> R.string.trophy_town
    Trophy.DAILY_HERO -> R.string.trophy_daily
    Trophy.SPEEDSTER -> R.string.trophy_rush
}

private fun trophyText(t: Trophy): Int = when (t) {
    Trophy.EXPLORER -> R.string.trophy_explorer_text
    Trophy.STAR_COLLECTOR -> R.string.trophy_stars_text
    Trophy.SWEET_TOOTH -> R.string.trophy_desserts_text
    Trophy.FIREWORKS -> R.string.trophy_specials_text
    Trophy.COMBO_CHEF -> R.string.trophy_combos_text
    Trophy.CLEANER -> R.string.trophy_obstacles_text
    Trophy.TOWN_BUILDER -> R.string.trophy_town_text
    Trophy.DAILY_HERO -> R.string.trophy_daily_text
    Trophy.SPEEDSTER -> R.string.trophy_rush_text
}

/** A cup: grey until the first tier is collected, then bronze, silver and gold. */
@Composable
fun TrophyIcon(tier: Int, size: androidx.compose.ui.unit.Dp = 32.dp) {
    val color = when (tier) {
        0 -> Color(0xFFD9CEC6)
        1 -> Color(0xFFC98A4B)
        2 -> Color(0xFFA9B4C2)
        else -> Gold
    }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val line = androidx.compose.ui.graphics.drawscope.Stroke(s * 0.07f)
        drawArc(color, 90f, 180f, false, topLeft = Offset(s * 0.08f, s * 0.18f), size = Size(s * 0.3f, s * 0.3f), style = line)
        drawArc(color, -90f, 180f, false, topLeft = Offset(s * 0.62f, s * 0.18f), size = Size(s * 0.3f, s * 0.3f), style = line)
        drawPath(
            Path().apply {
                moveTo(s * 0.24f, s * 0.1f)
                lineTo(s * 0.76f, s * 0.1f)
                cubicTo(s * 0.76f, s * 0.5f, s * 0.62f, s * 0.6f, s * 0.5f, s * 0.62f)
                cubicTo(s * 0.38f, s * 0.6f, s * 0.24f, s * 0.5f, s * 0.24f, s * 0.1f)
                close()
            },
            color,
        )
        drawRect(color, topLeft = Offset(s * 0.45f, s * 0.6f), size = Size(s * 0.1f, s * 0.16f))
        drawRoundRect(Cocoa, topLeft = Offset(s * 0.3f, s * 0.75f), size = Size(s * 0.4f, s * 0.15f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.04f))
    }
}

/** The two extra modes on the home screen. Locked ones say which level opens them. */
@Composable
fun ModeCards(state: TownUiState, onDaily: () -> Unit, onRush: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ModeCard(
            title = stringResource(R.string.mode_daily),
            text = when {
                !state.dailyUnlocked -> stringResource(R.string.mode_locked, DailyChallenge.UNLOCK_LEVEL)
                state.dailyDone -> stringResource(R.string.mode_daily_done, state.dailyStreak)
                else -> stringResource(R.string.mode_daily_reward, state.dailyCoins)
            },
            color = Color(0xFF8E6BBF), enabled = state.dailyUnlocked, badge = state.dailyUnlocked && !state.dailyDone,
            onClick = onDaily, modifier = Modifier.weight(1f),
        )
        ModeCard(
            title = stringResource(R.string.mode_rush),
            text = when {
                !state.rushUnlocked -> stringResource(R.string.mode_locked, TimeRush.UNLOCK_LEVEL)
                state.rushBest > 0 -> stringResource(R.string.mode_rush_best, state.rushBest)
                else -> stringResource(R.string.mode_rush_text)
            },
            color = Color(0xFF1F8F93), enabled = state.rushUnlocked, badge = false,
            onClick = onRush, modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeCard(title: String, text: String, color: Color, enabled: Boolean, badge: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (enabled) color else Color(0xFFB9ADA5),
        shadowElevation = if (enabled) 3.dp else 0.dp,
        modifier = modifier.fillMaxHeight().heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp)).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.padding(12.dp)) {
            Column(Modifier.align(Alignment.CenterStart)) {
                Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(text, color = Color.White, fontSize = 12.sp)
            }
            if (badge) Box(Modifier.size(12.dp).align(Alignment.TopEnd).clip(CircleShape).background(Gold))
        }
    }
}

// ---------------------------------------------------------------- quests

@Composable
fun QuestsPanel(state: TownUiState, onClaim: (Int) -> Unit, onClaimWeekly: () -> Unit, onClose: () -> Unit) {
    PanelFrame(stringResource(R.string.feature_quests), onClose) {
        Text(stringResource(R.string.quests_daily), color = Cocoa, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        state.quests.forEachIndexed { i, q -> QuestRow(q) { onClaim(i) } }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.quests_weekly, state.weeklyDone.coerceAtMost(Quests.WEEKLY_GOAL), Quests.WEEKLY_GOAL), color = Cocoa, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(
            progress = { state.weeklyDone.coerceAtMost(Quests.WEEKLY_GOAL) / Quests.WEEKLY_GOAL.toFloat() },
            color = Gold, trackColor = Color(0xFFF1E6DC),
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).height(10.dp).clip(RoundedCornerShape(5.dp)),
        )
        RewardText(Quests.weeklyChest)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onClaimWeekly,
            enabled = state.weeklyDone >= Quests.WEEKLY_GOAL && !state.weeklyClaimed,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB8860B)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(stringResource(if (state.weeklyClaimed) R.string.quests_weekly_done else R.string.quests_weekly_open)) }
    }
}

@Composable
private fun QuestRow(q: QuestState, onClaim: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(questText(q), color = Cocoa, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(
                    progress = { q.progress / q.target.toFloat() },
                    color = Strawberry, trackColor = Color(0xFFF1E6DC),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                )
                Text("${q.progress} / ${q.target}", color = Cocoa.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            when {
                q.claimed -> Text("✓", color = Color(0xFF3FAE60), fontWeight = FontWeight.Bold, fontSize = 22.sp)
                else -> Button(
                    onClick = onClaim, enabled = q.done,
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.quests_coins, Quests.COINS_PER_QUEST)) }
            }
        }
    }
}

@Composable
private fun questText(q: QuestState): String = stringResource(
    when (q.type) {
        QuestType.WIN_LEVELS -> R.string.quest_win_levels
        QuestType.PLAY_LEVELS -> R.string.quest_play_levels
        QuestType.USE_ROCKETS -> R.string.quest_use_rockets
        QuestType.USE_BOMBS -> R.string.quest_use_bombs
        QuestType.MAKE_RAINBOWS -> R.string.quest_make_rainbows
        QuestType.CLEAR_DESSERTS -> R.string.quest_clear_desserts
        QuestType.BREAK_OBSTACLES -> R.string.quest_break_obstacles
        QuestType.USE_BOOSTERS -> R.string.quest_use_boosters
        QuestType.EARN_THREE_STARS -> R.string.quest_three_stars
        QuestType.MAKE_COMBOS -> R.string.quest_make_combos
    },
    q.target,
)

// ---------------------------------------------------------------- live event

@Composable
fun EventPanel(state: TownUiState, nowMs: Long, onClaim: (Int) -> Unit, onPlay: () -> Unit, onClose: () -> Unit) {
    val event = state.event ?: return
    val theme = event.config.theme
    val (main, soft) = themeColors(theme)
    PanelFrame(stringResource(themeName(theme)), onClose, accent = main) {
        Surface(shape = RoundedCornerShape(18.dp), color = soft, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ThemeIcon(theme, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.event_ends_in, formatDuration(event.endMs - nowMs)), color = Cocoa, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.event_how, stringResource(tokenName(theme))), color = Cocoa, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.event_tokens, state.eventTokens, stringResource(tokenName(theme))), color = main, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        if (event.config.featuredLevels.isNotEmpty()) {
            Text(stringResource(R.string.event_featured, event.config.featuredLevels.joinToString(", ")), color = Cocoa, fontSize = 13.sp)
        }
        Spacer(Modifier.height(8.dp))
        Events.tiers.forEachIndexed { i, tier ->
            val reached = state.eventTokens >= tier.tokens
            val claimed = i in state.eventClaimed
            Surface(shape = RoundedCornerShape(14.dp), color = if (reached) soft else Color.White, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${tier.tokens}", color = main, fontWeight = FontWeight.Bold, modifier = Modifier.width(48.dp))
                    Box(Modifier.weight(1f)) { RewardText(tier.reward) }
                    when {
                        claimed -> Text("✓", color = Color(0xFF3FAE60), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        else -> Button(
                            onClick = { onClaim(i) }, enabled = reached,
                            colors = ButtonDefaults.buttonColors(containerColor = main),
                            modifier = Modifier.height(44.dp),
                        ) { Text(stringResource(R.string.town_collect)) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onPlay, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.event_play), color = Cocoa) }
    }
}

fun formatDuration(ms: Long): String {
    val m = (ms.coerceAtLeast(0) / 60_000)
    val d = m / (60 * 24)
    val h = (m / 60) % 24
    val min = m % 60
    return if (d > 0) "${d}d ${h}h" else "${h}h ${min}m"
}

fun themeName(t: EventTheme): Int = when (t) {
    EventTheme.HALLOWEEN -> R.string.event_halloween
    EventTheme.CHRISTMAS -> R.string.event_christmas
    EventTheme.VALENTINES -> R.string.event_valentines
    EventTheme.EASTER -> R.string.event_easter
    EventTheme.SUMMER_FAIR -> R.string.event_summer_fair
    EventTheme.DIWALI -> R.string.event_diwali
    EventTheme.LUNAR_NEW_YEAR -> R.string.event_lunar_new_year
    EventTheme.WEEKEND_RUSH -> R.string.event_weekend_rush
}

fun tokenName(t: EventTheme): Int = when (t) {
    EventTheme.HALLOWEEN -> R.string.token_pumpkins
    EventTheme.CHRISTMAS -> R.string.token_gingerbread
    EventTheme.VALENTINES -> R.string.token_hearts
    EventTheme.EASTER -> R.string.token_eggs
    EventTheme.SUMMER_FAIR -> R.string.token_tickets
    EventTheme.DIWALI -> R.string.token_lamps
    EventTheme.LUNAR_NEW_YEAR -> R.string.token_lanterns
    EventTheme.WEEKEND_RUSH -> R.string.token_bolts
}

fun themeColors(t: EventTheme): Pair<Color, Color> = when (t) {
    EventTheme.HALLOWEEN -> Color(0xFFE5751F) to Color(0xFFFFE4CC)
    EventTheme.CHRISTMAS -> Color(0xFF2E8B57) to Color(0xFFE1F4E8)
    EventTheme.VALENTINES -> Color(0xFFE0315B) to Color(0xFFFFE0E8)
    EventTheme.EASTER -> Color(0xFF8E6BBF) to Color(0xFFF1E8FF)
    EventTheme.SUMMER_FAIR -> Color(0xFF1FA4A8) to Color(0xFFDDF6F6)
    EventTheme.DIWALI -> Color(0xFFD4880F) to Color(0xFFFFF0CC)
    EventTheme.LUNAR_NEW_YEAR -> Color(0xFFC8102E) to Color(0xFFFFE3DF)
    EventTheme.WEEKEND_RUSH -> Color(0xFF4F7FE8) to Color(0xFFE3ECFF)
}

/** Simple theme emblem drawn with shapes. */
@Composable
fun ThemeIcon(theme: EventTheme, size: androidx.compose.ui.unit.Dp = 34.dp) {
    val (main, _) = themeColors(theme)
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        when (theme) {
            EventTheme.HALLOWEEN -> {
                drawOval(main, topLeft = Offset(s * 0.1f, s * 0.25f), size = Size(s * 0.8f, s * 0.65f))
                drawRect(Color(0xFF3F8F3A), topLeft = Offset(s * 0.45f, s * 0.12f), size = Size(s * 0.1f, s * 0.16f))
            }
            EventTheme.CHRISTMAS -> {
                drawPath(Path().apply { moveTo(s * 0.5f, s * 0.08f); lineTo(s * 0.88f, s * 0.8f); lineTo(s * 0.12f, s * 0.8f); close() }, main)
                drawRect(Color(0xFF8A5528), topLeft = Offset(s * 0.43f, s * 0.8f), size = Size(s * 0.14f, s * 0.14f))
                drawCircle(Gold, radius = s * 0.07f, center = Offset(s * 0.5f, s * 0.1f))
            }
            EventTheme.VALENTINES -> drawHeart(main, s)
            EventTheme.EASTER -> {
                drawOval(main, topLeft = Offset(s * 0.2f, s * 0.08f), size = Size(s * 0.6f, s * 0.84f))
                drawLine(Color.White, Offset(s * 0.22f, s * 0.45f), Offset(s * 0.78f, s * 0.45f), s * 0.07f)
                drawLine(Gold, Offset(s * 0.24f, s * 0.6f), Offset(s * 0.76f, s * 0.6f), s * 0.06f)
            }
            EventTheme.SUMMER_FAIR -> {
                drawCircle(Gold, radius = s * 0.24f, center = Offset(s / 2, s / 2))
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    drawLine(Gold, Offset((s / 2 + kotlin.math.cos(a) * s * 0.32f).toFloat(), (s / 2 + kotlin.math.sin(a) * s * 0.32f).toFloat()),
                        Offset((s / 2 + kotlin.math.cos(a) * s * 0.46f).toFloat(), (s / 2 + kotlin.math.sin(a) * s * 0.46f).toFloat()), s * 0.06f)
                }
            }
            EventTheme.DIWALI -> {
                drawArc(main, 0f, 180f, true, topLeft = Offset(s * 0.12f, s * 0.35f), size = Size(s * 0.76f, s * 0.5f))
                drawOval(Gold, topLeft = Offset(s * 0.4f, s * 0.12f), size = Size(s * 0.2f, s * 0.36f))
                drawOval(Color(0xFFFF7A1A), topLeft = Offset(s * 0.45f, s * 0.25f), size = Size(s * 0.1f, s * 0.2f))
            }
            EventTheme.LUNAR_NEW_YEAR -> {
                drawRoundRect(main, topLeft = Offset(s * 0.18f, s * 0.2f), size = Size(s * 0.64f, s * 0.62f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.3f))
                drawRect(Gold, topLeft = Offset(s * 0.3f, s * 0.12f), size = Size(s * 0.4f, s * 0.08f))
                drawRect(Gold, topLeft = Offset(s * 0.3f, s * 0.82f), size = Size(s * 0.4f, s * 0.08f))
            }
            EventTheme.WEEKEND_RUSH -> drawPath(
                Path().apply {
                    moveTo(s * 0.58f, s * 0.05f); lineTo(s * 0.2f, s * 0.55f); lineTo(s * 0.48f, s * 0.55f)
                    lineTo(s * 0.38f, s * 0.95f); lineTo(s * 0.8f, s * 0.4f); lineTo(s * 0.52f, s * 0.4f); close()
                },
                Gold,
            )
        }
    }
}

private fun DrawScope.drawHeart(color: Color, s: Float) {
    drawCircle(color, radius = s * 0.22f, center = Offset(s * 0.32f, s * 0.36f))
    drawCircle(color, radius = s * 0.22f, center = Offset(s * 0.68f, s * 0.36f))
    drawPath(Path().apply { moveTo(s * 0.12f, s * 0.42f); lineTo(s * 0.5f, s * 0.9f); lineTo(s * 0.88f, s * 0.42f); close() }, color)
}

// ---------------------------------------------------------------- piggy bank

@Composable
fun PiggyPanel(state: TownUiState, onBreak: () -> Unit, onClose: () -> Unit) {
    PanelFrame(stringResource(R.string.feature_piggy), onClose) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { PiggyIcon(state.piggyCoins / Piggy.CAPACITY.toFloat(), 96.dp) }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.piggy_amount, state.piggyCoins, Piggy.CAPACITY), color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        LinearProgressIndicator(
            progress = { state.piggyCoins / Piggy.CAPACITY.toFloat() },
            color = Color(0xFFFF9CC3), trackColor = Color(0xFFF1E6DC),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(10.dp).clip(RoundedCornerShape(5.dp)),
        )
        Text(stringResource(R.string.piggy_how), color = Cocoa, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        // Breaking the piggy bank is an in-app purchase (product "piggy_bank").
        val price = state.piggyPrice
        val canBreak = state.piggyCoins >= Purchases.PIGGY_MIN_BREAK && price != null
        Button(
            onClick = onBreak,
            enabled = canBreak,
            colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Text(
                when {
                    state.piggyCoins < Purchases.PIGGY_MIN_BREAK -> stringResource(R.string.piggy_need_more, Purchases.PIGGY_MIN_BREAK)
                    price == null -> stringResource(R.string.shop_unavailable)
                    else -> stringResource(R.string.piggy_break, price)
                },
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------- settings

/** Soft prompt before the system permission dialog (Android 13+), shown once. */
@Composable
fun NotificationPrompt(onAllow: () -> Unit, onLater: () -> Unit) {
    PanelFrame(stringResource(R.string.notif_prompt_title), onLater) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { GiftIcon(64.dp) }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.notif_prompt_body), color = Cocoa, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAllow, colors = ButtonDefaults.buttonColors(containerColor = Strawberry), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.notif_prompt_yes))
        }
        TextButton(onClick = onLater, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.notif_prompt_no), color = Cocoa) }
    }
}

// ---------------------------------------------------------------- icons

/** A shopping bag. */
@Composable
fun ShopIcon(size: androidx.compose.ui.unit.Dp = 32.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(Strawberry, topLeft = Offset(s * 0.14f, s * 0.32f), size = Size(s * 0.72f, s * 0.6f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.08f))
        drawArc(
            Cocoa, startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(s * 0.32f, s * 0.12f), size = Size(s * 0.36f, s * 0.4f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(s * 0.07f),
        )
        drawCircle(Gold, radius = s * 0.1f, center = Offset(s * 0.5f, s * 0.6f))
    }
}

@Composable
private fun GiftIcon(size: androidx.compose.ui.unit.Dp = 32.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        drawRect(Strawberry, topLeft = Offset(s * 0.12f, s * 0.38f), size = Size(s * 0.76f, s * 0.54f))
        drawRect(Color(0xFFFF9CC3), topLeft = Offset(s * 0.08f, s * 0.28f), size = Size(s * 0.84f, s * 0.14f))
        drawRect(Gold, topLeft = Offset(s * 0.45f, s * 0.28f), size = Size(s * 0.1f, s * 0.64f))
        drawOval(Gold, topLeft = Offset(s * 0.26f, s * 0.08f), size = Size(s * 0.24f, s * 0.2f), style = Stroke(s * 0.06f))
        drawOval(Gold, topLeft = Offset(s * 0.5f, s * 0.08f), size = Size(s * 0.24f, s * 0.2f), style = Stroke(s * 0.06f))
    }
}

@Composable
private fun QuestIcon() {
    Canvas(Modifier.size(32.dp)) {
        val s = size.minDimension
        drawRoundRect(Color(0xFFF7E3C4), topLeft = Offset(s * 0.18f, s * 0.08f), size = Size(s * 0.64f, s * 0.84f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.08f))
        for (i in 0 until 3) {
            drawCircle(Color(0xFF3FAE60), radius = s * 0.05f, center = Offset(s * 0.32f, s * (0.3f + i * 0.2f)))
            drawLine(Cocoa, Offset(s * 0.42f, s * (0.3f + i * 0.2f)), Offset(s * 0.72f, s * (0.3f + i * 0.2f)), s * 0.05f)
        }
    }
}

@Composable
private fun PiggyIcon(fill: Float, size: androidx.compose.ui.unit.Dp = 34.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        drawOval(Color(0xFFFFB3CC), topLeft = Offset(s * 0.1f, s * 0.25f), size = Size(s * 0.8f, s * 0.6f))
        // Coins showing through, rising with the fill level.
        val h = s * 0.5f * fill.coerceIn(0f, 1f)
        drawRect(Gold.copy(alpha = 0.8f), topLeft = Offset(s * 0.3f, s * 0.78f - h), size = Size(s * 0.4f, h))
        drawCircle(Color(0xFFFF8FB4), radius = s * 0.12f, center = Offset(s * 0.86f, s * 0.52f))
        drawRect(Color(0xFF8A5560), topLeft = Offset(s * 0.4f, s * 0.24f), size = Size(s * 0.2f, s * 0.05f))
        drawCircle(Cocoa, radius = s * 0.03f, center = Offset(s * 0.7f, s * 0.45f))
        drawRect(Color(0xFFFFB3CC), topLeft = Offset(s * 0.25f, s * 0.8f), size = Size(s * 0.1f, s * 0.12f))
        drawRect(Color(0xFFFFB3CC), topLeft = Offset(s * 0.62f, s * 0.8f), size = Size(s * 0.1f, s * 0.12f))
    }
}

@Composable
private fun GearIcon() {
    Canvas(Modifier.size(30.dp)) {
        val s = size.minDimension
        val c = Offset(s / 2, s / 2)
        for (i in 0 until 8) {
            val a = i * Math.PI / 4
            drawLine(Color(0xFF8A8F9C), c, Offset((c.x + kotlin.math.cos(a) * s * 0.44f).toFloat(), (c.y + kotlin.math.sin(a) * s * 0.44f).toFloat()), s * 0.14f)
        }
        drawCircle(Color(0xFF8A8F9C), radius = s * 0.3f, center = c)
        drawCircle(Color.White, radius = s * 0.12f, center = c)
    }
}

@Composable
fun boosterLabelFor(type: com.adityamathur.treattown.core.data.BoosterType): String = stringResource(
    when (type) {
        com.adityamathur.treattown.core.data.BoosterType.ROCKET -> R.string.booster_name_rocket
        com.adityamathur.treattown.core.data.BoosterType.BOMB -> R.string.booster_name_bomb
        com.adityamathur.treattown.core.data.BoosterType.RAINBOW -> R.string.booster_name_rainbow
        com.adityamathur.treattown.core.data.BoosterType.HAMMER -> R.string.booster_name_hammer
        com.adityamathur.treattown.core.data.BoosterType.HAND_SWAP -> R.string.booster_name_hand_swap
        com.adityamathur.treattown.core.data.BoosterType.SHUFFLE -> R.string.booster_name_shuffle
    },
)
