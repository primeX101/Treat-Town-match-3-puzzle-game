package com.adityamathur.treattown.feature.meta.map

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.feature.meta.R
import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.sin

@Serializable
data object MapRoute

/** @param onDebugTools non-null only in debug builds (opens the level editor). */
fun NavGraphBuilder.mapScreen(onLevelSelected: (Int) -> Unit, onDebugTools: (() -> Unit)? = null) {
    composable<MapRoute> { MapScreen(onLevelSelected, onDebugTools) }
}

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val Gold = Color(0xFFFFC83D)
private val NodeRowHeight = 104.dp
private val NodeSize = 64.dp

private fun districtColors(d: District): Pair<Color, Color> = when (d) {
    District.BAKERY_STREET -> Color(0xFFFFE3EC) to Color(0xFFFFF1DA)
    District.CHOCOLATE_HARBOR -> Color(0xFFF1E0D2) to Color(0xFFE0F0FF)
    District.ICE_CREAM_PIER -> Color(0xFFE0F7F4) to Color(0xFFFFF4FB)
    District.FESTIVAL_SQUARE -> Color(0xFFFFF5CC) to Color(0xFFF3E6FF)
}

@Composable
private fun districtName(d: District): String = stringResource(
    when (d) {
        District.BAKERY_STREET -> R.string.district_bakery_street
        District.CHOCOLATE_HARBOR -> R.string.district_chocolate_harbor
        District.ICE_CREAM_PIER -> R.string.district_ice_cream_pier
        District.FESTIVAL_SQUARE -> R.string.district_festival_square
    },
)

/** Horizontal position of a level node on the winding path, 0..1. */
private fun nodeX(level: Int): Float = 0.5f + 0.27f * sin(level * 0.85f)

private sealed interface MapItem {
    data class Banner(val district: District) : MapItem
    data class Node(val node: MapNode) : MapItem
}

@Composable
fun MapScreen(onLevelSelected: (Int) -> Unit, onDebugTools: (() -> Unit)? = null, viewModel: MapViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFFF6EC)),
    ) {
        if (state.loading) {
            CircularProgressIndicator(color = Strawberry, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        val items = remember(state.nodes) {
            buildList {
                for (node in state.nodes) {
                    if (node.id == District.of(node.id).firstLevel) add(MapItem.Banner(District.of(node.id)))
                    add(MapItem.Node(node))
                }
            }
        }
        val currentIndex = items.indexOfFirst { it is MapItem.Node && it.node.id == state.currentLevel }.coerceAtLeast(0)
        val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
        var scrolledTo by remember { mutableStateOf(state.currentLevel) }
        LaunchedEffect(state.currentLevel) {
            if (scrolledTo != state.currentLevel) {
                scrolledTo = state.currentLevel
                listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
            }
        }

        // Level 1 at the bottom: the path climbs up through the districts.
        LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.fillMaxSize()) {
            item { Spacer(Modifier.height(120.dp)) }
            items(items.size, key = { i -> items[i].let { if (it is MapItem.Node) "n${it.node.id}" else "b${(it as MapItem.Banner).district}" } }) { i ->
                when (val item = items[i]) {
                    is MapItem.Banner -> DistrictBanner(item.district)
                    is MapItem.Node -> {
                        val next = items.getOrNull(i + 1) as? MapItem.Node
                        val prev = items.getOrNull(i - 1) as? MapItem.Node
                        NodeRow(item.node, next?.node, prev?.node, onLevelSelected)
                    }
                }
            }
            item { Spacer(Modifier.height(140.dp)) }
        }

        TopBar(state.lives, state.coins, state.totalStars, Modifier.align(Alignment.TopCenter))
        if (onDebugTools != null) {
            Button(
                onClick = onDebugTools,
                colors = ButtonDefaults.buttonColors(containerColor = Cocoa),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            ) { Text("DEV", fontWeight = FontWeight.Bold) }
        }

        Button(
            onClick = { onLevelSelected(state.currentLevel) },
            colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .height(60.dp),
        ) {
            Text(stringResource(R.string.map_play_level, state.currentLevel), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Lives, coins and spendable stars; shared by the map and the town home. */
@Composable
internal fun TopBar(lives: LivesStatus?, coins: Int, stars: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFFFFF6EC), Color(0x00FFF6EC))))
            .safeDrawingPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LivesChip(lives, Modifier.weight(1.3f))
        val coinsLabel = stringResource(R.string.map_coins, coins)
        Chip(Modifier.weight(1f).semantics { contentDescription = coinsLabel }) {
            CoinIcon(22.dp)
            Text(" $coins", color = Cocoa, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        val starsLabel = stringResource(R.string.map_stars, stars)
        Chip(Modifier.weight(1f).semantics { contentDescription = starsLabel }) {
            Text("★", color = Gold, fontSize = 20.sp)
            Text(" $stars", color = Cocoa, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        // Shop, settings, events and the daily gift arrive with the Home/Town view (M5–M8).
    }
}

@Composable
private fun LivesChip(lives: LivesStatus?, modifier: Modifier) {
    val count = lives?.lives ?: 0
    val text = when {
        lives?.unlimitedMsLeft != null -> "∞"
        lives?.msToNext != null -> formatTime(lives.msToNext!!)
        else -> stringResource(R.string.map_lives_full)
    }
    val description = stringResource(R.string.map_lives_description, count, text)
    Chip(modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        Text("♥", color = Strawberry, fontSize = 20.sp)
        Text(" $count  ", color = Cocoa, fontWeight = FontWeight.Bold)
        Text(text, color = Cocoa, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Chip(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 2.dp, modifier = modifier.height(40.dp)) {
        Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            content()
        }
    }
}

@Composable
private fun CoinIcon(size: Dp) {
    Canvas(Modifier.size(size)) {
        drawCircle(Color(0xFFE8A317))
        drawCircle(Gold, radius = this.size.minDimension * 0.4f)
        drawCircle(Color(0xFFE8A317), radius = this.size.minDimension * 0.22f, style = Stroke(this.size.minDimension * 0.06f))
    }
}

@Composable
private fun DistrictBanner(district: District) {
    val (top, _) = districtColors(district)
    Box(
        Modifier
            .fillMaxWidth()
            .height(88.dp)
            .background(top),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(16.dp), color = Cocoa, shadowElevation = 4.dp) {
            Text(
                districtName(district),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun NodeRow(node: MapNode, next: MapNode?, prev: MapNode?, onSelect: (Int) -> Unit) {
    val (top, bottom) = districtColors(District.of(node.id))
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(NodeRowHeight)
            .background(Brush.verticalGradient(listOf(top, bottom))),
    ) {
        val width = maxWidth
        // Each row draws both curves touching its node, clipped to the row, so rows never
        // paint over each other's paths or nodes. Level n+1 sits one row above level n.
        Canvas(Modifier.fillMaxSize().clipToBounds()) {
            fun segment(lower: MapNode, upper: MapNode, lowerY: Float) {
                val from = Offset(size.width * nodeX(lower.id), lowerY)
                val to = Offset(size.width * nodeX(upper.id), lowerY - size.height)
                val path = Path().apply {
                    moveTo(from.x, from.y)
                    cubicTo(from.x, from.y - size.height * 0.5f, to.x, to.y + size.height * 0.5f, to.x, to.y)
                }
                drawPath(path, Color.White, style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round))
                drawPath(
                    path, if (lower.state == NodeState.DONE) Strawberry.copy(alpha = 0.6f) else Color(0xFFE6D5C8),
                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f))),
                )
            }
            if (next != null) segment(node, next, size.height / 2)
            if (prev != null) segment(prev, node, size.height * 1.5f)
        }
        val x = width * nodeX(node.id) - NodeSize / 2
        LevelNode(node, Modifier.offset(x = x, y = (NodeRowHeight - NodeSize) / 2 - 8.dp), onSelect)
    }
}

@Composable
private fun LevelNode(node: MapNode, modifier: Modifier, onSelect: (Int) -> Unit) {
    val pulse = if (node.state == NodeState.CURRENT) {
        val t = rememberInfiniteTransition(label = "current")
        t.animateFloat(1f, 1.1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse").value
    } else {
        1f
    }
    val fill = when {
        node.state == NodeState.LOCKED -> Color(0xFFCFC4BC)
        node.difficulty == Difficulty.SUPER_HARD -> Color(0xFFD7263D)
        node.difficulty == Difficulty.HARD -> Color(0xFF8E3FD1)
        else -> Strawberry
    }
    val description = when (node.state) {
        NodeState.LOCKED -> stringResource(R.string.map_node_locked, node.id)
        else -> stringResource(R.string.map_node, node.id, node.stars) + when (node.difficulty) {
            Difficulty.HARD -> ", " + stringResource(R.string.map_hard)
            Difficulty.SUPER_HARD -> ", " + stringResource(R.string.map_super_hard)
            Difficulty.NORMAL -> ""
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(NodeSize)
                .scale(pulse)
                .clip(CircleShape)
                .background(fill)
                .border(4.dp, Color.White, CircleShape)
                .clickable(enabled = node.state != NodeState.LOCKED) { onSelect(node.id) }
                .semantics {
                    contentDescription = description
                    role = Role.Button
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("${node.id}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
        }
        if (node.difficulty != Difficulty.NORMAL && node.state != NodeState.LOCKED) {
            Text(
                stringResource(if (node.difficulty == Difficulty.HARD) R.string.map_hard else R.string.map_super_hard),
                color = fill,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
            )
        } else if (node.stars > 0) {
            NodeStars(node.stars)
        }
    }
}

@Composable
private fun NodeStars(stars: Int) {
    Canvas(Modifier.size(width = 54.dp, height = 16.dp)) {
        for (i in 0 until 3) {
            val c = Offset(size.width * (0.18f + i * 0.32f), size.height / 2)
            val r = size.height * 0.5f
            val path = Path()
            for (k in 0 until 10) {
                val rr = if (k % 2 == 0) r else r * 0.45f
                val a = Math.toRadians(-90.0 + k * 36.0)
                val p = Offset(c.x + (rr * cos(a)).toFloat(), c.y + (rr * sin(a)).toFloat())
                if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, if (i < stars) Gold else Color(0xFFE0D2C8))
        }
    }
}

private fun formatTime(ms: Long): String {
    val total = (ms + 999) / 1000
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}
