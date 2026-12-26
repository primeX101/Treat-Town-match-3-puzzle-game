package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TapAndTimedTest {
    private fun level(moves: Int = 10, goals: List<GoalSpec> = listOf(GoalSpec.Score(1_000_000))) = LevelSpec(
        id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(5), moves = moves, goals = goals, starScores = listOf(1, 500, 1_000),
    )

    private fun specialOf(s: GameSession) = s.board().let { b -> b.playablePositions.first { b[it]?.isSpecial == true } }

    @Test
    fun `tapping a special sets it off and costs one move`() {
        for (type in listOf(SpecialType.ROCKET_H, SpecialType.BOMB, SpecialType.KITE, SpecialType.RAINBOW)) {
            val s = GameSession.start(level(), seed = 4, startSpecials = listOf(type))
            val p = specialOf(s)
            val turn = s.activateSpecial(p)
            assertTrue(turn.valid, "$type")
            assertEquals(9, s.movesLeft)
            assertTrue(turn.events.any { it is BoardEvent.SpecialActivated && it.pos == p }, "$type")
            assertTrue(s.score > 0)
        }
    }

    @Test
    fun `tapping a plain treat does nothing`() {
        val s = GameSession.start(level(), seed = 4)
        val turn = s.activateSpecial(Pos(3, 3))
        assertFalse(turn.valid)
        assertEquals(10, s.movesLeft)
        assertTrue(turn.events.isEmpty())
    }

    @Test
    fun `a timed run ends as a result whatever the goal says`() {
        val s = GameSession.start(level(moves = 1_000), seed = 2)
        repeat(5) { s.findValidMoves().first().let { m -> s.swap(m.a, m.b) } }
        val score = s.score
        s.finishTimed()
        assertEquals(SessionStatus.WON, s.status)
        assertEquals(score, s.score)
        assertTrue(s.stars in 1..3)
        assertFalse(s.swap(Pos(0, 0), Pos(0, 1)).valid, "no moves after the end")
    }

    @Test
    fun `hand swapping a gift box onto the bottom row delivers it at once`() {
        // The gift sits one row above the bottom. No colour repeats enough to make a match.
        val board = BoardParser.parse(
            """
            P O G C
            O G C P
            G C @ O
            C P O G
            """,
        )
        val engine = Match3Engine.fromBoard(board, EngineConfig(TileColor.entries), seed = 3)
        val result = engine.handSwap(Pos(2, 2), Pos(3, 2))
        assertTrue(result.valid)
        assertEquals(1, engine.giftsExited)
        assertTrue(result.events.any { it is BoardEvent.GiftExited })
    }

    @Test
    fun `syrup never covers the last treats`() {
        val layout = List(6) { r -> List(6) { if (r < 2) "~" else "." }.joinToString(" ") }.joinToString("\n")
        val engine = Match3Engine.create(BoardParser.parse(layout), EngineConfig(TileColor.entries), seed = 8)
        repeat(60) {
            // Always play far from the syrup, so it spreads as much as it can.
            val move = engine.findValidMoves().maxByOrNull { it.a.row }
            if (move != null) engine.trySwap(move.a, move.b)
            assertTrue(engine.hasAnyAction(), "turn $it")
        }
    }
}
