package com.adityamathur.treattown.core.match3

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Difficulty { NORMAL, HARD, SUPER_HARD }

/** A level goal. 1–3 per level. */
@Serializable
sealed interface GoalSpec {

    /** Clear [count] tiles of [color]. */
    @Serializable
    @SerialName("COLLECT")
    data class Collect(val color: TileColor, val count: Int) : GoalSpec

    /** Reach a score of [points]. */
    @Serializable
    @SerialName("SCORE")
    data class Score(val points: Int) : GoalSpec

    /** Remove every layer of [obstacle] (crates, chains, frosting, syrup or cookie jars). */
    @Serializable
    @SerialName("CLEAR_ALL")
    data class ClearAll(val obstacle: ObstacleType) : GoalSpec

    /** Bring [count] gift boxes down to the bottom row. */
    @Serializable
    @SerialName("BRING_DOWN")
    data class BringDown(val count: Int) : GoalSpec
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
    /** First level with this obstacle: the game shows a short tutorial card. */
    val intro: ObstacleType? = null,
) {
    fun validate(): LevelSpec {
        require(rows in 1..Board.MAX_SIZE && cols in 1..Board.MAX_SIZE) { "Level $id: bad size ${rows}x$cols" }
        require(colors.size in 3..6 && colors.distinct().size == colors.size) { "Level $id: needs 3–6 distinct colours" }
        require(moves > 0) { "Level $id: moves must be positive" }
        require(goals.size in 1..3) { "Level $id: needs 1–3 goals" }
        val template = template()
        require(template.rows == rows && template.cols == cols) { "Level $id: layout size differs from rows/cols" }
        for (goal in goals) {
            when (goal) {
                is GoalSpec.Collect -> {
                    require(goal.count > 0) { "Level $id: collect count must be positive" }
                    require(goal.color in colors) { "Level $id: goal colour ${goal.color} is not in the level colours" }
                }
                is GoalSpec.Score -> require(goal.points > 0) { "Level $id: score goal must be positive" }
                is GoalSpec.BringDown -> require(goal.count > 0) { "Level $id: bring-down count must be positive" }
                is GoalSpec.ClearAll -> {
                    require(goal.obstacle != ObstacleType.GIFT_BOX) { "Level $id: use BRING_DOWN for gift boxes" }
                    require(template.obstacleLayers(goal.obstacle) > 0) { "Level $id: no ${goal.obstacle} to clear" }
                }
            }
        }
        require(starScores.size == 3 && starScores.zipWithNext().all { (a, b) -> a < b }) {
            "Level $id: starScores needs 3 increasing values"
        }
        return this
    }

    /** Obstacles that appear in this level (for tutorials and the map). */
    fun obstacles(): Set<ObstacleType> {
        val board = template()
        return ObstacleType.entries.filter { board.obstacleLayers(it) > 0 }.toSet() +
            if (goals.any { it is GoalSpec.BringDown }) setOf(ObstacleType.GIFT_BOX) else emptySet()
    }

    /** Mask, obstacles and pre-placed tiles; `.` cells are empty here and get random desserts. */
    fun template(): Board = if (layout == null) Board(rows, cols) else BoardParser.parse(layout.joinToString("\n"))

    internal fun buildEngine(seed: Long): Match3Engine {
        val template = template()
        val wanted = goals.filterIsInstance<GoalSpec.BringDown>().sumOf { it.count }
        val gifts = (wanted - template.obstacleLayers(ObstacleType.GIFT_BOX)).coerceAtLeast(0)
        return Match3Engine.create(template, EngineConfig(colors, spawnWeights, giftsToSpawn = gifts), seed)
    }

    /** Pretty JSON for `assets/levels` (defaults left out to keep files short). */
    fun toJson(): String = writer.encodeToString(serializer(), this) + "\n"

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        private val writer = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
            encodeDefaults = false
            explicitNulls = false
        }

        fun parse(text: String): LevelSpec = json.decodeFromString(serializer(), text).validate()

        /** Locale-independent on purpose: some locales format digits differently. */
        fun fileName(id: Int): String = "level_${id.toString().padStart(4, '0')}.json"
    }
}
