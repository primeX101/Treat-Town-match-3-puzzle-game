package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Shuffle
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoardGenerationAndShuffleTest {

    private val fourColours = EngineConfig(TileColor.entries.take(4))

    /** Irregular 9x9 shape: cut corners and a hole in the middle. */
    private val diamondMask = BooleanArray(81) { i ->
        val r = i / 9
        val c = i % 9
        val corner = (r + c < 2) || (r + (8 - c) < 2) || ((8 - r) + c < 2) || ((8 - r) + (8 - c) < 2)
        !corner && !(r == 4 && c == 4)
    }

    @Test
    fun `new boards have no ready-made matches and at least one move`() {
        for (seed in 1L..200L) {
            for ((config, mask) in listOf(ALL_COLOURS to null, fourColours to null, fourColours to diamondMask)) {
                val engine = Match3Engine.create(9, 9, config, seed, mask)
                val board = engine.boardCopy()
                assertTrue(MatchFinder.findGroups(board).isEmpty(), "seed $seed:\n$board")
                assertTrue(engine.hasValidMove(), "seed $seed has no move:\n$board")
                assertTrue(board.playablePositions.all { board[it] != null })
                assertTrue(board.playablePositions.all { board[it]!!.color in config.colors })
            }
        }
    }

    @Test
    fun `mask holes stay empty`() {
        val engine = Match3Engine.create(9, 9, fourColours, 5, diamondMask)
        assertFalse(engine.isPlayable(Pos(4, 4)))
        assertFalse(engine.isPlayable(Pos(0, 0)))
        assertEquals(null, engine.tileAt(Pos(4, 4)))
    }

    @Test
    fun `preset tiles are kept`() {
        val preset = mapOf(Pos(0, 0) to Tile(500, TileColor.CHERRY, SpecialType.BOMB))
        val engine = Match3Engine.create(6, 6, fourColours, 3, preset = preset)
        assertEquals(preset.getValue(Pos(0, 0)), engine.tileAt(Pos(0, 0)))
    }

    @Test
    fun `board with no moves is shuffled into a playable board`() {
        val board = BoardParser.parse(
            """
            P O G C
            G C P O
            P O G C
            G C P O
            """,
        )
        val engine = engineOf(board, seed = 11, config = fourColours)
        assertTrue(engine.findValidMoves().isEmpty(), "precondition: no moves")
        val ids = board.idsWhere { true }

        val events = mutableListOf<BoardEvent>()
        assertTrue(engine.shuffleIfNeeded(events))

        val after = engine.boardCopy()
        assertTrue(events.single() is Shuffle)
        assertTrue(MatchFinder.findGroups(after).isEmpty())
        assertTrue(engine.hasValidMove())
        assertEquals(ids, after.idsWhere { true })
    }

    @Test
    fun `shuffle moves match the new layout`() {
        val board = BoardParser.parse(
            """
            P O G C
            G C P O
            P O G C
            G C P O
            """,
        )
        val engine = engineOf(board, seed = 3, config = fourColours)
        val events = mutableListOf<BoardEvent>()
        engine.shuffleIfNeeded(events)
        val shuffle = events.single() as Shuffle
        for (move in shuffle.moves) {
            assertEquals(board[move.from]!!.id, move.tileId)
            assertEquals(move.tileId, engine.tileAt(move.to)!!.id)
        }
    }

    @Test
    fun `shuffle keeps its guarantees across many boards`() {
        for (seed in 1L..100L) {
            val engine = Match3Engine.create(6, 6, fourColours, seed)
            val events = mutableListOf<BoardEvent>()
            engine.shuffle(events)
            val board = engine.boardCopy()
            assertTrue(MatchFinder.findGroups(board).isEmpty(), "seed $seed:\n$board")
            assertTrue(engine.hasValidMove(), "seed $seed")
        }
    }

    @Test
    fun `board too small to have a move gets a rainbow swirl rescue`() {
        val engine = engineOf(BoardParser.parse("P O\nG C"), config = fourColours)
        assertFalse(engine.hasValidMove())
        val events = mutableListOf<BoardEvent>()
        engine.shuffleIfNeeded(events)
        assertTrue(engine.hasValidMove())
        assertTrue(engine.boardCopy().playablePositions.any { engine.tileAt(it)!!.isRainbow })
    }
}
