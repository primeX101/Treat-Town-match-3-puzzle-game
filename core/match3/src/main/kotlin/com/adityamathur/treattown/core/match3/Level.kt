package com.adityamathur.treattown.core.match3

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Difficulty { NORMAL, HARD, SUPER_HARD }

/** A level goal. 1–3 per level. CLEAR_ALL and BRING_DOWN arrive with obstacles in M3. */
@Serializable
sealed interface GoalSpec {
    val target: Int

    /** Clear [count] tiles of [color]. */
    @Serializable
    @SerialName("COLLECT")
    data class Collect(val color: TileColor, val count: Int) : GoalSpec {
        override val target: Int get() = count
    }

    /** Reach a score of [points]. */
    @Serializable
    @SerialName("SCORE")
    data class Score(val points: Int) : GoalSpec {
        override val target: Int get() = points
    }
}

/**
 * One level, stored as `assets/levels/level_XXXX.json`.
 *
 * @param layout optional rows in [BoardParser] format: `#` hole, `.` random tile, or a
 *   pre-placed tile token. Without it the board is a full [rows] x [cols] rectangle.
 * @param starScores score marks for 1, 2 and 3 stars. Winning always gives 1 star.
 * @param seed fixed board seed (used for tutorial levels); otherwise every attempt differs.
 */
@Serializable
data class LevelSpec(
    val id: Int,
    val rows: Int,
    val cols: Int,
    val colors: List<TileColor>,
    val moves: Int,
    val goals: List<GoalSpec>,
    val starScores: List<Int>,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val layout: List<String>? = null,
    val spawnWeights: Map<TileColor, Int> = emptyMap(),
    val seed: Long? = null,
) {
    fun validate(): LevelSpec {
        require(rows in 1..Board.MAX_SIZE && cols in 1..Board.MAX_SIZE) { "Level $id: bad size ${rows}x$cols" }
        require(colors.size in 3..6 && colors.distinct().size == colors.size) { "Level $id: needs 3–6 distinct colours" }
        require(moves > 0) { "Level $id: moves must be positive" }
        require(goals.size in 1..3) { "Level $id: needs 1–3 goals" }
        require(goals.all { it.target > 0 }) { "Level $id: goal targets must be positive" }
        goals.filterIsInstance<GoalSpec.Collect>().forEach {
            require(it.color in colors) { "Level $id: goal colour ${it.color} is not in the level colours" }
        }
        require(starScores.size == 3 && starScores.zipWithNext().all { (a, b) -> a < b }) {
            "Level $id: starScores needs 3 increasing values"
        }
        layout?.let {
            val board = BoardParser.parse(it.joinToString("\n"))
            require(board.rows == rows && board.cols == cols) { "Level $id: layout size differs from rows/cols" }
        }
        return this
    }

    internal fun buildEngine(seed: Long): Match3Engine {
        val config = EngineConfig(colors, spawnWeights)
        if (layout == null) return Match3Engine.create(rows, cols, config, seed)
        val board = BoardParser.parse(layout.joinToString("\n"))
        val preset = board.occupiedPositions().associateWith { board[it]!! }
        return Match3Engine.create(rows, cols, config, seed, board.maskArray(), preset)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): LevelSpec = json.decodeFromString(serializer(), text).validate()

        /** Locale-independent on purpose: some locales format digits differently. */
        fun fileName(id: Int): String = "level_${id.toString().padStart(4, '0')}.json"
    }
}
