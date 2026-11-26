package com.adityamathur.treattown.levelbot

import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.TileColor
import kotlin.math.abs
import kotlin.random.Random

/**
 * Builds levels 11–120 from the [LevelPlan]: board size and shape, colours, obstacles and
 * goals. Deterministic (seeded per level), so re-running gives the same files. Moves and
 * star scores are placeholders here; [Tuner] sets them with the difficulty bot.
 */
class LevelGenerator {

    fun generate(id: Int): LevelSpec {
        val rng = Random(id * 7919L + 17)
        val difficulty = LevelPlan.difficulty(id)
        val intro = LevelPlan.introAt(id)
        val rows = when {
            id < 31 -> 7
            id < 61 -> 8
            else -> if (rng.nextInt(3) == 0) 8 else 9
        }
        val cols = if (id < 31) 7 else if (id < 61) 8 else 9
        val colourCount = when {
            id <= 15 -> 4
            id >= 100 && difficulty != Difficulty.NORMAL -> 6
            else -> 5
        }
        val colours = TileColor.entries.shuffled(rng).take(colourCount)

        val grid = Array(rows) { Array(cols) { "." } }
        val mask = chooseMask(id, rows, cols, rng, intro)
        for (r in 0 until rows) for (c in 0 until cols) if (!mask(r, c)) grid[r][c] = "#"

        // Which obstacles this level uses.
        val available = LevelPlan.available(id)
        val primary: ObstacleType? = when {
            intro != null -> intro
            available.isEmpty() -> null
            rng.nextInt(100) < 12 && difficulty == Difficulty.NORMAL -> null // a breather level
            rng.nextBoolean() -> available.last()
            else -> available.random(rng)
        }
        val secondary: ObstacleType? = if (primary != null && intro == null && id >= 50 && (rng.nextInt(100) < 35 || difficulty == Difficulty.SUPER_HARD)) {
            available.filter { it != primary && compatible(primary, it) }.randomOrNull(rng)
        } else {
            null
        }

        val strength = strength(id, difficulty)
        val goals = mutableListOf<GoalSpec>()
        for (type in listOfNotNull(primary, secondary)) {
            when (type) {
                ObstacleType.GIFT_BOX -> {
                    val count = (2 + strength).coerceAtMost(5)
                    // One gift box waits at the top; the rest drop in during play.
                    val top = (0 until cols).filter { grid[0][it] == "." }.let { it.getOrNull(it.size / 2) }
                    if (top != null) grid[0][top] = "@"
                    goals += GoalSpec.BringDown(count)
                }
                else -> {
                    place(type, grid, strength, rng)
                    if (type == primary || rng.nextBoolean()) goals += GoalSpec.ClearAll(type)
                }
            }
        }
        // Collect goals fill up the rest (and carry levels without obstacles).
        val wantedGoals = when {
            intro != null -> 1
            difficulty == Difficulty.SUPER_HARD -> 3
            primary == null -> if (rng.nextBoolean()) 2 else 1
            else -> 1 + if (rng.nextInt(100) < 45) 1 else 0
        }
        val freeColours = colours.shuffled(rng).toMutableList()
        while (goals.size < wantedGoals && freeColours.isNotEmpty()) {
            val colour = freeColours.removeAt(0)
            goals += GoalSpec.Collect(colour, (12 + id / 6 + rng.nextInt(6)).coerceAtMost(40))
        }
        if (goals.isEmpty()) goals += GoalSpec.Score(3_000 + id * 40)

        return LevelSpec(
            id = id,
            rows = rows,
            cols = cols,
            colors = colours,
            moves = 25,
            goals = goals.take(3),
            starScores = listOf(1_000, 2_000, 3_000),
            difficulty = difficulty,
            layout = grid.map { it.joinToString(" ") },
            intro = intro,
        ).validate()
    }

    /** 0 (gentle) .. 3 (heavy): how many obstacles and layers to use. */
    private fun strength(id: Int, difficulty: Difficulty): Int {
        val base = when {
            id < 40 -> 0
            id < 75 -> 1
            else -> 2
        }
        return (base + when (difficulty) {
            Difficulty.NORMAL -> 0
            Difficulty.HARD -> 1
            Difficulty.SUPER_HARD -> 1
        }).coerceAtMost(3)
    }

    /** Gift boxes must reach the bottom, so they never share a level with cell blockers. */
    private fun compatible(a: ObstacleType, b: ObstacleType): Boolean {
        val blockers = setOf(ObstacleType.CRATE, ObstacleType.SYRUP, ObstacleType.COOKIE_JAR)
        return !((a == ObstacleType.GIFT_BOX && b in blockers) || (b == ObstacleType.GIFT_BOX && a in blockers))
    }

    private fun place(type: ObstacleType, g: Array<Array<String>>, strength: Int, rng: Random) {
        val rows = g.size
        val cols = g[0].size
        fun open(r: Int, c: Int) = r in 0 until rows && c in 0 until cols && g[r][c] == "."
        fun mirror(r: Int, c: Int, token: String) {
            if (open(r, c)) g[r][c] = token
            if (open(r, cols - 1 - c)) g[r][cols - 1 - c] = token
        }
        when (type) {
            ObstacleType.CRATE -> {
                val layers = (1 + strength).coerceAtMost(3)
                if (rng.nextBoolean()) {
                    // A band across the middle with a gap in the centre.
                    val r = rows / 2
                    for (c in 1 until cols - 1) if (c != cols / 2) mirror(r, c, "X${if (c == 1 || c == cols - 2) layers else maxOf(1, layers - 1)}")
                } else {
                    // Two blocks low on the board.
                    for (r in rows - 3 until rows - 1) for (c in 1..2) mirror(r, c, "X$layers")
                }
            }
            ObstacleType.FROSTING -> {
                val layers = if (strength >= 2) 2 else 1
                val r0 = rows / 2 - 1 - (strength + 1) / 2
                val r1 = rows / 2 + 1
                for (r in r0..r1) for (c in 1 until cols - 1) {
                    if (open(r, c) && (strength >= 1 || (r + c) % 2 == 0)) g[r][c] = "./F$layers"
                }
            }
            ObstacleType.CHAIN -> {
                val count = 3 + strength * 2
                repeat(count) {
                    val r = rng.nextInt(1, rows - 1)
                    val c = rng.nextInt(0, (cols + 1) / 2)
                    mirror(r, c, "./L")
                }
            }
            ObstacleType.COOKIE_JAR -> {
                val layers = 3 + (strength / 2)
                val r1 = rows / 3
                val r2 = rows - 1 - rows / 3
                mirror(r1, cols / 4, "J$layers")
                if (strength >= 1) mirror(r2, cols / 4, "J$layers")
            }
            ObstacleType.SYRUP -> {
                val depth = 1 + (strength + 1) / 2
                for (r in rows - depth until rows) {
                    for (c in 0..1) mirror(r, c, "~")
                }
            }
            ObstacleType.GIFT_BOX -> Unit
        }
    }

    private fun chooseMask(id: Int, rows: Int, cols: Int, rng: Random, intro: ObstacleType?): (Int, Int) -> Boolean {
        val cr = (rows - 1) / 2.0
        val cc = (cols - 1) / 2.0
        val shapes = listOf<(Int, Int) -> Boolean>(
            { _, _ -> true },
            { r, c -> !((r == 0 || r == rows - 1) && (c == 0 || c == cols - 1)) },
            { r, c -> abs(r - cr) + abs(c - cc) <= (rows + cols) / 2.0 - 1.5 },
            { r, c -> !(abs(r - cr) < 1 && abs(c - cc) < 1) },
            { r, c -> !((r == 0 || r == rows - 1) && abs(c - cc) < 1) },
            { r, c -> !(abs(r - cr) < 1.5 && (c == 0 || c == cols - 1)) },
        )
        // Tutorial and early levels use the plain rectangle so the new idea stands out.
        if (intro != null || id <= 15) return shapes[0]
        val shape = shapes[rng.nextInt(shapes.size)]
        return { r, c -> shape(r, c) }
    }
}
