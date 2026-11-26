package com.adityamathur.treattown.debugtools

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.GoalIcon
import com.adityamathur.treattown.feature.game.render.DessertPainter
import com.adityamathur.treattown.feature.game.render.ObstaclePainter
import kotlinx.serialization.Serializable
import kotlin.math.floor

@Serializable
data object LevelEditorRoute

private val Cocoa = Color(0xFF4A2E22)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LevelEditorScreen(
    onTestPlay: (json: String) -> Unit,
    onBack: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFFFF6EC))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ Back") }
            Text("Level editor (debug)", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Cocoa, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Stepper("Level", s.id, viewModel::setId)
            OutlinedButton(onClick = { viewModel.load(s.id) }) { Text("Load") }
        }

        EditorBoard(s, onPaint = viewModel::paint)

        Text("Tool", fontWeight = FontWeight.SemiBold, color = Cocoa)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EditorTool.entries.forEach { tool ->
                FilterChip(selected = s.tool == tool, onClick = { viewModel.selectTool(tool) }, label = { Text(tool.label) })
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Stepper("Rows", s.rows) { viewModel.resize(it, s.cols) }
            Stepper("Cols", s.cols) { viewModel.resize(s.rows, it) }
            Stepper("Moves", s.moves, viewModel::setMoves)
            OutlinedButton(onClick = viewModel::cycleDifficulty) { Text(s.difficulty.name) }
        }

        Text("Colours (3–6)", fontWeight = FontWeight.SemiBold, color = Cocoa)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TileColor.entries.forEach { color ->
                FilterChip(
                    selected = color in s.colors,
                    onClick = { viewModel.toggleColor(color) },
                    label = { Canvas(Modifier.size(28.dp)) { with(DessertPainter) { drawDessert(color) } } },
                )
            }
        }

        Text("Goals (1–3)", fontWeight = FontWeight.SemiBold, color = Cocoa)
        s.goals.forEachIndexed { i, goal -> GoalRow(i, goal, s, viewModel) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val firstColor = TileColor.entries.first { it in s.colors }
            OutlinedButton(onClick = { viewModel.addGoal(GoalSpec.Collect(firstColor, 20)) }) { Text("+ Collect") }
            OutlinedButton(onClick = { viewModel.addGoal(GoalSpec.Score(5_000)) }) { Text("+ Score") }
            OutlinedButton(onClick = { viewModel.addGoal(GoalSpec.ClearAll(ObstacleType.CRATE)) }) { Text("+ Clear all") }
            OutlinedButton(onClick = { viewModel.addGoal(GoalSpec.BringDown(3)) }) { Text("+ Bring down") }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.testPlayJson()?.let(onTestPlay) }) { Text("Test play") }
            OutlinedButton(onClick = viewModel::runBot, enabled = !s.botRunning) { Text("Bot check") }
            OutlinedButton(onClick = {
                viewModel.export()?.let { json ->
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_TEXT, json)
                    }
                    context.startActivity(Intent.createChooser(send, "Export level"))
                }
            }) { Text("Export JSON") }
        }
        s.message?.let { Text(it, color = Cocoa) }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$label ", color = Cocoa)
        TextButton(onClick = { onChange(value - 1) }, modifier = Modifier.size(48.dp)) { Text("−", fontSize = 20.sp) }
        Text("$value", fontWeight = FontWeight.Bold, color = Cocoa, modifier = Modifier.width(36.dp))
        TextButton(onClick = { onChange(value + 1) }, modifier = Modifier.size(48.dp)) { Text("+", fontSize = 20.sp) }
    }
}

@Composable
private fun GoalRow(index: Int, goal: GoalSpec, s: EditorState, vm: EditorViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GoalIcon(goal, 32.dp)
        when (goal) {
            is GoalSpec.Collect -> {
                val colours = TileColor.entries.filter { it in s.colors }
                TextButton(onClick = {
                    val next = colours[(colours.indexOf(goal.color) + 1).mod(colours.size)]
                    vm.replaceGoal(index, goal.copy(color = next))
                }) { Text("colour") }
                Stepper("count", goal.count) { vm.replaceGoal(index, goal.copy(count = it.coerceAtLeast(1))) }
            }
            is GoalSpec.Score -> Stepper("×100", goal.points / 100) { vm.replaceGoal(index, GoalSpec.Score(it.coerceAtLeast(1) * 100)) }
            is GoalSpec.ClearAll -> TextButton(onClick = {
                val types = ObstacleType.entries.filter { it != ObstacleType.GIFT_BOX }
                vm.replaceGoal(index, GoalSpec.ClearAll(types[(types.indexOf(goal.obstacle) + 1) % types.size]))
            }) { Text(goal.obstacle.name) }
            is GoalSpec.BringDown -> Stepper("gifts", goal.count) { vm.replaceGoal(index, GoalSpec.BringDown(it.coerceIn(1, 8))) }
        }
        TextButton(onClick = { vm.removeGoal(index) }) { Text("✕") }
    }
}

@Composable
private fun EditorBoard(s: EditorState, onPaint: (Int, Int) -> Unit) {
    fun cellAt(x: Float, y: Float, w: Float): Pair<Int, Int>? {
        val cell = w / s.cols
        val r = floor(y / cell).toInt()
        val c = floor(x / cell).toInt()
        return if (r in 0 until s.rows && c in 0 until s.cols) r to c else null
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(s.cols.toFloat() / s.rows)
            .pointerInput(s.rows, s.cols, s.tool) {
                detectTapGestures { o -> cellAt(o.x, o.y, size.width.toFloat())?.let { onPaint(it.first, it.second) } }
            }
            .pointerInput(s.rows, s.cols, s.tool) {
                var last: Pair<Int, Int>? = null
                detectDragGestures(onDragStart = { last = null }) { change, _ ->
                    val cell = cellAt(change.position.x, change.position.y, size.width.toFloat())
                    // Toggle tools (chain) would flicker on drag: only paint when entering a new cell.
                    if (cell != null && cell != last) {
                        last = cell
                        onPaint(cell.first, cell.second)
                    }
                }
            },
    ) {
        val cell = size.width / s.cols
        for (r in 0 until s.rows) for (c in 0 until s.cols) {
            translate(c * cell, r * cell) { drawCell(s.token(r, c), cell) }
        }
    }
}

private fun DrawScope.drawCell(token: String, cell: Float) {
    val parts = token.split('/')
    val base = parts.first()
    if (base == "#") {
        drawRoundRect(Color(0xFF5E4A40), size = Size(cell, cell), alpha = 0.25f)
        return
    }
    drawRoundRect(Color.White, topLeft = Offset(cell * 0.03f, cell * 0.03f), size = Size(cell * 0.94f, cell * 0.94f), cornerRadius = CornerRadius(cell * 0.15f))
    val frost = parts.drop(1).firstOrNull { it.startsWith("F") }?.drop(1)?.toIntOrNull() ?: 0
    // Painters size themselves from size.minDimension, so each draws into a one-cell area.
    fun sub(block: DrawScope.() -> Unit) = drawIntoCell(cell, block)
    if (frost > 0) sub { with(ObstaclePainter) { drawObstacle(ObstacleType.FROSTING, frost) } }
    when {
        base == "." -> drawCircle(Color(0xFFE6D5C8), radius = cell * 0.12f, center = Offset(cell / 2, cell / 2))
        base == "@" -> sub { with(ObstaclePainter) { drawObstacle(ObstacleType.GIFT_BOX, 1) } }
        base == "~" -> sub { with(ObstaclePainter) { drawObstacle(ObstacleType.SYRUP, 1) } }
        base.startsWith("X") -> sub { with(ObstaclePainter) { drawObstacle(ObstacleType.CRATE, base.drop(1).toIntOrNull() ?: 1) } }
        base.startsWith("J") -> sub { with(ObstaclePainter) { drawObstacle(ObstacleType.COOKIE_JAR, base.drop(1).toIntOrNull() ?: 3) } }
        else -> TileColor.fromSymbol(base.first())?.let { color -> sub { with(DessertPainter) { drawDessert(color) } } }
    }
    if ("L" in parts.drop(1)) sub { with(ObstaclePainter) { drawObstacle(ObstacleType.CHAIN, 1) } }
}

/** Runs [block] with the draw area clipped to one cell so painters size themselves to it. */
private fun DrawScope.drawIntoCell(cell: Float, block: DrawScope.() -> Unit) {
    val ctx = drawContext
    val old = ctx.size
    ctx.size = Size(cell, cell)
    try {
        block()
    } finally {
        ctx.size = old
    }
}
