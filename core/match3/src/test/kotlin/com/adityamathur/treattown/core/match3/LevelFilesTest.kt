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
}

/** Greedy test bot: combos first, then moves that match goal colours, then anything. */
internal object SimpleBot {
    fun play(level: LevelSpec, seed: Long): SessionStatus {
        val session = GameSession.start(level, seed)
        val goalColours = level.goals.filterIsInstance<GoalSpec.Collect>().map { it.color }.toSet()
        while (session.status == SessionStatus.PLAYING) {
            val moves = session.findValidMoves()
            val best = moves.maxBy { score(session, it, goalColours) }
            session.swap(best.a, best.b)
        }
        return session.status
    }

    private fun score(session: GameSession, move: Move, goalColours: Set<TileColor>): Int {
        val a = session.tileAt(move.a)!!
        val b = session.tileAt(move.b)!!
        var s = 0
        if (a.isSpecial && b.isSpecial) s += 100
        if (a.isRainbow || b.isRainbow) s += 80
        if (a.isSpecial || b.isSpecial) s += 20
        if (a.color in goalColours) s += 10
        if (b.color in goalColours) s += 10
        return s + move.a.row // prefer lower moves: more cascades
    }
}
