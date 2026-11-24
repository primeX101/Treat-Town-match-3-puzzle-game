package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Fall
import com.adityamathur.treattown.core.match3.BoardEvent.Match
import com.adityamathur.treattown.core.match3.BoardEvent.Spawn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CascadeAndGravityTest {

    @Test
    fun `falling tiles cause a cascade at depth 2`() {
        // Dragging P from (3,3) to (3,2) clears column 2 rows 1-3; the O at (0,2)
        // then falls to (3,2) and completes O O O on the bottom row.
        val board = BoardParser.parse(
            """
            G B O B
            R G P G
            B R P R
            O O G P
            """,
        )
        val result = engineOf(board).trySwap(Pos(3, 3), Pos(3, 2))

        assertTrue(result.valid)
        assertTrue(result.cascadeDepth >= 2)
        val cascade = result.eventsOf<Match>().first { it.depth == 2 }
        assertEquals(TileColor.DONUT, cascade.color)
        assertTrue(cascade.cells.containsAll(listOf(Pos(3, 0), Pos(3, 1), Pos(3, 2))))
    }

    @Test
    fun `cascade steps score more per tile`() {
        val board = BoardParser.parse(
            """
            G B O B
            R G P G
            B R P R
            O O G P
            """,
        )
        val result = engineOf(board).trySwap(Pos(3, 3), Pos(3, 2))
        val expectedMinimum = 3 * Scoring.TILE_POINTS * 1 + 3 * Scoring.TILE_POINTS * 2
        assertTrue(result.scoreGained >= expectedMinimum)
    }

    @Test
    fun `gravity drops tiles straight down through holes and spawns from the top`() {
        val board = BoardParser.parse(
            """
            P O G
            . C .
            # R #
            . B P
            """,
        )
        val pId = board[Pos(0, 0)]!!.id
        val gId = board[Pos(0, 2)]!!.id
        val engine = engineOf(board)
        val events = mutableListOf<BoardEvent>()

        engine.applyGravity(events)

        assertEquals(pId, engine.tileAt(Pos(3, 0))!!.id)
        assertEquals(gId, engine.tileAt(Pos(1, 2))!!.id)
        assertNull(engine.tileAt(Pos(2, 0)))
        assertTrue(engine.boardCopy().playablePositions.all { engine.tileAt(it) != null })

        val fall = events.filterIsInstance<Fall>().single()
        assertTrue(TileMove(pId, Pos(0, 0), Pos(3, 0)) in fall.moves)
        assertTrue(TileMove(gId, Pos(0, 2), Pos(1, 2)) in fall.moves)
        val spawn = events.filterIsInstance<Spawn>().single()
        assertEquals(setOf(Pos(0, 0), Pos(1, 0), Pos(0, 2)), spawn.tiles.map { it.pos }.toSet())
        assertTrue(spawn.tiles.all { it.dropRows > 0 })
    }

    @Test
    fun `full columns do not move`() {
        val engine = engineOf(patternBoard(rows = 4, cols = 4))
        val events = mutableListOf<BoardEvent>()
        engine.applyGravity(events)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `spawned tiles never form a ready-made match`() {
        val empty = (0 until 9).joinToString("\n") { List(9) { "." }.joinToString(" ") }
        for (seed in 1L..100L) {
            val engine = engineOf(BoardParser.parse(empty), seed, EngineConfig(TileColor.entries.take(4)))
            engine.applyGravity(mutableListOf())
            assertTrue(MatchFinder.findGroups(engine.boardCopy()).isEmpty(), "seed $seed:\n${engine.boardCopy()}")
        }
    }

    @Test
    fun `spawn weights bias colours`() {
        val empty = (0 until 9).joinToString("\n") { List(9) { "." }.joinToString(" ") }
        val config = EngineConfig(
            TileColor.entries.take(4),
            spawnWeights = mapOf(TileColor.CUPCAKE to 10, TileColor.DONUT to 1, TileColor.MACARON to 1, TileColor.COOKIE to 1),
        )
        var cupcakes = 0
        var total = 0
        for (seed in 1L..20L) {
            val engine = engineOf(BoardParser.parse(empty), seed, config)
            engine.applyGravity(mutableListOf())
            engine.boardCopy().playablePositions.forEach {
                total++
                if (engine.tileAt(it)!!.color == TileColor.CUPCAKE) cupcakes++
            }
        }
        assertTrue(cupcakes > total / 3, "cupcakes=$cupcakes of $total")
    }

    @Test
    fun `board is stable and full after every move`() {
        val engine = Match3Engine.create(9, 9, ALL_COLOURS, seed = 99)
        repeat(40) { i ->
            val moves = engine.findValidMoves()
            val move = moves[i % moves.size]
            engine.trySwap(move.a, move.b)
            val board = engine.boardCopy()
            assertTrue(MatchFinder.findGroups(board).isEmpty(), "unsettled after move $i:\n$board")
            assertTrue(board.playablePositions.all { board[it] != null })
            assertTrue(board.playablePositions.none { board[it]!!.armed })
            assertTrue(engine.hasValidMove())
        }
    }
}
