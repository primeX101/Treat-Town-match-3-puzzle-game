package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Shuffle
import com.adityamathur.treattown.core.match3.BoardEvent.Swap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoosterTest {

    private val level = LevelSpec(
        id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(5), moves = 20,
        goals = listOf(GoalSpec.Score(1_000_000)), starScores = listOf(1, 2, 3),
    )

    @Test
    fun `start specials are placed without matches and keep the board playable`() {
        val specials = listOf(SpecialType.ROCKET_H, SpecialType.BOMB, SpecialType.KITE, SpecialType.RAINBOW)
        val session = GameSession.start(level, seed = 3, startSpecials = specials)
        val board = session.board()
        val placed = board.playablePositions.mapNotNull { board[it]?.special }
        assertEquals(4, placed.size)
        assertTrue(placed.count { it.isRocket } == 1 && SpecialType.BOMB in placed && SpecialType.KITE in placed && SpecialType.RAINBOW in placed)
        assertTrue(MatchFinder.findGroups(board).isEmpty())
        assertEquals(20, session.movesLeft)
    }

    @Test
    fun `hand swap swaps any two tiles without a match and without using a move`() {
        // A normal board (the pattern board has no moves and would be reshuffled).
        val engine = Match3Engine.create(7, 7, ALL_COLOURS, seed = 4)
        val a = Pos(0, 0)
        val b = engine.boardCopy().playablePositions.first { p ->
            // Pick a far tile whose swap makes no match, so only the swap happens.
            val copy = engine.boardCopy()
            val t = copy[a]
            copy[a] = copy[p]
            copy[p] = t
            p.row >= 4 && copy[a]!!.color != copy[p]!!.color && MatchFinder.findGroups(copy).isEmpty()
        }
        val ta = engine.tileAt(a)!!.id
        val tb = engine.tileAt(b)!!.id
        val result = engine.handSwap(a, b)
        assertTrue(result.valid)
        assertEquals(listOf<BoardEvent>(Swap(a, b)), result.events)
        assertEquals(tb, engine.tileAt(a)!!.id)
        assertEquals(ta, engine.tileAt(b)!!.id)
    }

    @Test
    fun `hand swap that makes a match resolves it`() {
        val board = patternBoard(
            overrides = mapOf(Pos(3, 0) to "G", Pos(3, 1) to "G", Pos(3, 2) to "O", Pos(3, 3) to "C", Pos(0, 6) to "G"),
        )
        val result = engineOf(board).handSwap(Pos(0, 6), Pos(3, 2))
        assertTrue(result.eventsOf<BoardEvent.Match>().isNotEmpty())
    }

    @Test
    fun `hand swap refuses chained tiles and blockers`() {
        val board = patternBoard(overrides = mapOf(Pos(1, 1) to "${baseSymbol(Pos(1, 1))}/L", Pos(2, 2) to "X2"))
        val engine = engineOf(board)
        assertFalse(engine.handSwap(Pos(1, 1), Pos(0, 0)).valid)
        assertFalse(engine.handSwap(Pos(2, 2), Pos(0, 0)).valid)
        assertFalse(engine.handSwap(Pos(0, 0), Pos(0, 0)).valid)
    }

    @Test
    fun `shuffle booster rearranges the board and leaves it playable`() {
        val session = GameSession.start(level, seed = 9)
        val before = session.board().toLayoutString()
        val turn = session.shuffleBooster()
        assertTrue(turn.valid)
        assertTrue(turn.events.single() is Shuffle)
        assertTrue(before != session.board().toLayoutString())
        assertTrue(MatchFinder.findGroups(session.board()).isEmpty())
        assertTrue(session.findValidMoves().isNotEmpty())
        assertEquals(20, session.movesLeft)
    }

    @Test
    fun `boosters can finish a level`() {
        val spec = level.copy(goals = listOf(GoalSpec.Score(20)))
        val session = GameSession.start(spec, seed = 1)
        val turn = session.useHammer(Pos(3, 3))
        assertEquals(SessionStatus.WON, turn.status)
    }
}
