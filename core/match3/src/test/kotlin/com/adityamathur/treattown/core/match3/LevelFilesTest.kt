package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Validates the shipped level files in app/src/main/assets/levels. */
class LevelFilesTest {

    private val dir = File(requireNotNull(System.getProperty("treattown.levelsDir")) { "levelsDir not set" })

    private fun levels(): List<LevelSpec> =
        dir.listFiles { f -> f.name.matches(Regex("level_\\d{4}\\.json")) }!!
            .sortedBy { it.name }
            .map { LevelSpec.parse(it.readText()) }

    @Test
    fun `every level file parses, validates and matches its file name`() {
        val all = levels()
        assertTrue(all.size >= 10, "expected at least 10 levels, found ${all.size}")
        all.forEachIndexed { i, level ->
            assertEquals(i + 1, level.id, "levels must be numbered 1..n without gaps")
            assertTrue(level.colors.size in 4..6, "level ${level.id} uses 4–6 colours")
        }
    }

    @Test
    fun `every level builds a playable board`() {
        for (level in levels()) {
            val session = GameSession.start(level, seed = 1)
            val board = session.board()
            assertTrue(MatchFinder.findGroups(board).isEmpty(), "level ${level.id}")
            assertTrue(session.findValidMoves().isNotEmpty(), "level ${level.id}")
        }
    }

    /**
     * The first 10 levels must be very easy. A simple greedy bot (weaker than a person)
     * must win at least 90% of attempts.
     */
    @Test
    fun `first ten levels are easy for a simple bot`() {
        val attempts = 30
        val report = levels().take(10).map { level ->
            val wins = (1..attempts).count { seed -> SimpleBot.play(level, seed.toLong()) == SessionStatus.WON }
            level.id to wins * 100 / attempts
        }
        println("Simple bot win rate per level: $report")
        report.forEach { (id, rate) -> assertTrue(rate >= 90, "level $id win rate $rate% < 90%") }
    }

    /** Every later level must at least be beatable; real tuning is the M4 level bot. */
    @Test
    fun `later levels are beatable`() {
        val attempts = 20
        val report = levels().drop(10).map { level ->
            val wins = (1..attempts).count { seed -> SimpleBot.play(level, seed.toLong()) == SessionStatus.WON }
            level.id to wins * 100 / attempts
        }
        println("Simple bot win rate (levels 11+): $report")
        report.forEach { (id, rate) -> assertTrue(rate >= 30, "level $id win rate $rate% < 30%") }
    }
}

/** Greedy test bot: plays the engine's best-ranked move (the same one the hint shows). */
internal object SimpleBot {
    fun play(level: LevelSpec, seed: Long): SessionStatus {
        val session = GameSession.start(level, seed)
        while (session.status == SessionStatus.PLAYING) {
            val best = session.hint() ?: break
            session.swap(best.a, best.b)
        }
        return session.status
    }
}
