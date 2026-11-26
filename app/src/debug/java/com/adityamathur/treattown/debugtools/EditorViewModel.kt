package com.adityamathur.treattown.debugtools

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.match3.BoardParser
import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.DifficultyBot
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.TileColor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** A paint tool: either replaces the cell's base token or changes a modifier. */
enum class EditorTool(val label: String, val base: String? = null) {
    RANDOM("Random", "."),
    HOLE("Hole", "#"),
    CUPCAKE("P", "P"), DONUT("O", "O"), MACARON("G", "G"), COOKIE("C", "C"), CHERRY("R", "R"), MUFFIN("B", "B"),
    CRATE1("Crate 1", "X1"), CRATE2("Crate 2", "X2"), CRATE3("Crate 3", "X3"),
    SYRUP("Syrup", "~"), JAR("Jar 3", "J3"), GIFT("Gift", "@"),
    CHAIN("Chain ±"),
    FROST1("Frost 1"), FROST2("Frost 2"), FROST0("No frost"),
}

data class EditorState(
    val id: Int = 999,
    val rows: Int = 8,
    val cols: Int = 8,
    val cells: List<String> = List(64) { "." },
    val colors: Set<TileColor> = TileColor.entries.take(5).toSet(),
    val moves: Int = 20,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val goals: List<GoalSpec> = listOf(GoalSpec.Collect(TileColor.CUPCAKE, 20)),
    val tool: EditorTool = EditorTool.CRATE1,
    val message: String? = null,
    val botRunning: Boolean = false,
) {
    fun token(r: Int, c: Int) = cells[r * cols + c]
}

/**
 * DEBUG-ONLY level editor: paint the mask and obstacles, set colours, moves and goals,
 * check difficulty with the bot, test-play, and export the JSON level file.
 */
@HiltViewModel
class EditorViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val levels: LevelRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()

    fun selectTool(tool: EditorTool) = _state.update { it.copy(tool = tool) }

    fun paint(r: Int, c: Int) = _state.update { s ->
        val cells = s.cells.toMutableList()
        cells[r * s.cols + c] = applyTool(s.token(r, c), s.tool)
        s.copy(cells = cells, message = null)
    }

    fun resize(rows: Int, cols: Int) = _state.update { s ->
        val nr = rows.coerceIn(3, 9)
        val nc = cols.coerceIn(3, 9)
        val cells = List(nr * nc) { i ->
            val r = i / nc
            val c = i % nc
            if (r < s.rows && c < s.cols) s.token(r, c) else "."
        }
        s.copy(rows = nr, cols = nc, cells = cells)
    }

    fun toggleColor(color: TileColor) = _state.update { s ->
        val next = if (color in s.colors) s.colors - color else s.colors + color
        if (next.size in 3..6) s.copy(colors = next) else s
    }

    fun setMoves(moves: Int) = _state.update { it.copy(moves = moves.coerceIn(5, 60)) }
    fun setId(id: Int) = _state.update { it.copy(id = id.coerceIn(1, 9999)) }
    fun cycleDifficulty() = _state.update { it.copy(difficulty = Difficulty.entries[(it.difficulty.ordinal + 1) % Difficulty.entries.size]) }

    fun addGoal(goal: GoalSpec) = _state.update { s -> if (s.goals.size < 3) s.copy(goals = s.goals + goal) else s }
    fun removeGoal(index: Int) = _state.update { s -> s.copy(goals = s.goals.filterIndexed { i, _ -> i != index }) }
    fun replaceGoal(index: Int, goal: GoalSpec) = _state.update { s -> s.copy(goals = s.goals.mapIndexed { i, g -> if (i == index) goal else g }) }

    /** Builds and validates the level; on error shows the message and returns null. */
    fun build(): LevelSpec? {
        val s = _state.value
        val colorsInOrder = TileColor.entries.filter { it in s.colors }
        return runCatching {
            LevelSpec(
                id = s.id,
                rows = s.rows,
                cols = s.cols,
                colors = colorsInOrder,
                moves = s.moves,
                goals = s.goals,
                starScores = listOf(1_000, 2_000, 3_000),
                difficulty = s.difficulty,
                layout = (0 until s.rows).map { r -> (0 until s.cols).joinToString(" ") { c -> s.token(r, c) } },
            ).validate().also { spec -> GameValidation.check(spec) }
        }.onFailure { e -> _state.update { it.copy(message = "⚠ ${e.message}") } }.getOrNull()
    }

    fun testPlayJson(): String? = build()?.toJson()

    fun runBot() {
        val spec = build() ?: return
        _state.update { it.copy(botRunning = true, message = "Bot playing 60 games…") }
        viewModelScope.launch {
            val stats = withContext(Dispatchers.Default) {
                val pool = DifficultyBot.newPool()
                try {
                    DifficultyBot.evaluate(spec, games = 60, pool = pool)
                } finally {
                    pool.shutdown()
                }
            }
            _state.update {
                it.copy(
                    botRunning = false,
                    message = "Bot win rate %d%%, %.1f moves left on wins".format(
                        java.util.Locale.ROOT, (stats.winRate * 100).toInt(), stats.avgMovesLeft,
                    ),
                )
            }
        }
    }

    /** Writes the JSON to the app's external files (pull it with adb) and returns it. */
    fun export(): String? {
        val spec = build() ?: return null
        val json = spec.toJson()
        val dir = context.getExternalFilesDir("levels") ?: context.filesDir
        val file = File(dir, LevelSpec.fileName(spec.id))
        file.writeText(json)
        _state.update { it.copy(message = "Saved ${file.absolutePath}") }
        return json
    }

    fun load(id: Int) {
        viewModelScope.launch {
            val spec = runCatching { levels.level(id) }.getOrElse {
                _state.update { s -> s.copy(message = "⚠ Level $id not found") }
                return@launch
            }
            val board = spec.template()
            val cells = List(spec.rows * spec.cols) { i ->
                BoardParser.cellToken(board, com.adityamathur.treattown.core.match3.Pos(i / spec.cols, i % spec.cols))
            }
            _state.update {
                it.copy(
                    id = spec.id, rows = spec.rows, cols = spec.cols, cells = cells, colors = spec.colors.toSet(),
                    moves = spec.moves, difficulty = spec.difficulty, goals = spec.goals, message = "Loaded level $id",
                )
            }
        }
    }

    private fun applyTool(token: String, tool: EditorTool): String {
        val parts = token.split('/')
        var base = parts.first()
        var chained = "L" in parts.drop(1)
        var frost = parts.drop(1).firstOrNull { it.startsWith("F") }?.drop(1)?.toIntOrNull() ?: 0
        val isBlocker = base.startsWith("X") || base.startsWith("J") || base == "~"
        when (tool) {
            EditorTool.CHAIN -> if (base != "#" && !isBlocker && base != "@") chained = !chained
            EditorTool.FROST1 -> if (base != "#") frost = 1
            EditorTool.FROST2 -> if (base != "#") frost = 2
            EditorTool.FROST0 -> frost = 0
            else -> {
                base = tool.base!!
                if (base == "#") {
                    chained = false
                    frost = 0
                }
                if (base.startsWith("X") || base.startsWith("J") || base == "~" || base == "@") chained = false
            }
        }
        return base + (if (chained) "/L" else "") + (if (frost > 0) "/F$frost" else "")
    }
}

/** Extra checks beyond LevelSpec.validate(): the board must actually start. */
object GameValidation {
    fun check(spec: LevelSpec) {
        val board = spec.template()
        require(board.playablePositions.size >= 9) { "Board needs at least 9 playable cells" }
        if (spec.goals.any { it is GoalSpec.BringDown }) {
            val blockers = board.playablePositions.count { board.blocker(it) != null }
            require(blockers == 0) { "Gift box levels must not use crates, syrup or jars" }
        }
        require(spec.goals.none { it is GoalSpec.ClearAll && it.obstacle == ObstacleType.GIFT_BOX }) { "Use Bring down for gifts" }
    }
}
