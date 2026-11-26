package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File

/**
 * Validates the shipped level files in app/src/main/assets/levels. Full difficulty tuning
 * (200 games per level) is the job of `tools/levelbot`; these checks are quick guards.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LevelFilesTest {

    private val dir = File(requireNotNull(System.getProperty("treattown.levelsDir")) { "levelsDir not set" })
    private val pool = DifficultyBot.newPool()

    private val levels: List<LevelSpec> by lazy {
        dir.listFiles { f -> f.name.matches(Regex("level_\\d{4}\\.json")) }!!
            .sortedBy { it.name }
            .map { LevelSpec.parse(it.readText()) }
    }

    @AfterAll
    fun shutdown() = pool.shutdown()

    @Test
    fun `120 levels parse, validate and are numbered without gaps`() {
        assertEquals(120, levels.size)
        levels.forEachIndexed { i, level ->
            assertEquals(i + 1, level.id)
            assertTrue(level.colors.size in 4..6, "level ${level.id} uses 4–6 colours")
            assertTrue(level.moves in 15..45, "level ${level.id} has ${level.moves} moves")
        }
    }

    @Test
    fun `every level builds a playable board`() {
        for (level in levels) {
            val session = GameSession.start(level, seed = 1)
            assertTrue(MatchFinder.findGroups(session.board()).isEmpty(), "level ${level.id}")
            assertTrue(session.findValidMoves().isNotEmpty(), "level ${level.id}")
        }
    }

    @Test
    fun `difficulty sawtooth - HARD every 5 to 8 levels, SUPER_HARD every 20`() {
        val hard = levels.filter { it.difficulty == Difficulty.HARD }.map { it.id }
        assertTrue(hard.isNotEmpty())
        hard.zipWithNext().forEach { (a, b) -> assertTrue(b - a in 5..8, "HARD levels $a and $b are ${b - a} apart") }
        val superHard = levels.filter { it.difficulty == Difficulty.SUPER_HARD }.map { it.id }
        assertEquals((20..120 step 20).toList(), superHard)
        assertTrue(levels.take(10).all { it.difficulty == Difficulty.NORMAL }, "the first 10 levels are gentle")
    }

    @Test
    fun `a new obstacle about every 15 levels, each with a tutorial card`() {
        val intros = levels.filter { it.intro != null }
        assertEquals(ObstacleType.entries.size, intros.size, "one intro per obstacle")
        intros.zipWithNext().forEach { (a, b) -> assertTrue(b.id - a.id in 12..18, "intros ${a.id} and ${b.id}") }
        for (level in intros) {
            assertTrue(level.intro!! in level.obstacles(), "level ${level.id} introduces ${level.intro} and uses it")
            // No obstacle shows up before its tutorial.
            val earlier = levels.filter { it.id < level.id }.flatMap { it.obstacles() }.toSet()
            assertTrue(level.intro !in earlier, "${level.intro} appears before its intro at level ${level.id}")
        }
    }

    /** The first 10 levels must be very easy: the greedy bot wins at least 90%. */
    @Test
    fun `first ten levels are easy`() {
        for (level in levels.take(10)) {
            val stats = DifficultyBot.evaluate(level, games = 40, pool = pool)
            assertTrue(stats.winRate >= 0.9, "level ${level.id} win rate ${stats.winRate}")
        }
    }

    /** Spot check: every 10th level is still winnable (tuned values live in difficulty.csv). */
    @Test
    fun `sampled later levels are winnable`() {
        for (level in levels.filter { it.id > 10 && it.id % 10 == 5 }) {
            val stats = DifficultyBot.evaluate(level, games = 30, pool = pool)
            assertTrue(stats.winRate >= 0.15, "level ${level.id} win rate ${stats.winRate}")
        }
    }
}
