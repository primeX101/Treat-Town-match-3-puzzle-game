package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.GiftExited
import com.adityamathur.treattown.core.match3.BoardEvent.ObstacleHit
import com.adityamathur.treattown.core.match3.BoardEvent.SyrupSpread
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ObstacleTest {

    /**
     * Row 3 has G G O and a G above the O at (2,2); dragging it down makes G G G at
     * (3,0..2). [extra] overrides add obstacles around that match.
     */
    private fun matchSetup(extra: Map<Pos, String>): Board = patternBoard(
        overrides = mapOf(
            Pos(3, 0) to "G", Pos(3, 1) to "G", Pos(3, 2) to "O", Pos(2, 2) to "G",
            Pos(3, 3) to "C",
        ) + extra,
    )

    private val swapFrom = Pos(2, 2)
    private val swapTo = Pos(3, 2)

    private fun MoveResult.hits(type: ObstacleType) = eventsOf<ObstacleHit>().filter { it.type == type }

    @Nested
    inner class Parsing {
        @Test
        fun `layout tokens round trip`() {
            val layout = """
                X3 P/L ~ J2
                ./F2 @ O/L/F1 #
            """.trimIndent()
            val board = BoardParser.parse(layout)
            assertEquals(Blocker(ObstacleType.CRATE, 3), board.blocker(Pos(0, 0)))
            assertTrue(board.isChained(Pos(0, 1)))
            assertEquals(ObstacleType.SYRUP, board.blocker(Pos(0, 2))!!.type)
            assertEquals(2, board.blocker(Pos(0, 3))!!.layers)
            assertEquals(2, board.frosting(Pos(1, 0)))
            assertTrue(board[Pos(1, 1)]!!.gift)
            assertEquals(1, board.frosting(Pos(1, 2)))
            assertEquals(layout, board.toLayoutString())
        }

        @Test
        fun `obstacle layers are counted per type`() {
            val board = BoardParser.parse("X3 X1 P/L/F2 ~\n@ . J4 O/F1")
            assertEquals(4, board.obstacleLayers(ObstacleType.CRATE))
            assertEquals(1, board.obstacleLayers(ObstacleType.CHAIN))
            assertEquals(3, board.obstacleLayers(ObstacleType.FROSTING))
            assertEquals(1, board.obstacleLayers(ObstacleType.SYRUP))
            assertEquals(4, board.obstacleLayers(ObstacleType.COOKIE_JAR))
            assertEquals(1, board.obstacleLayers(ObstacleType.GIFT_BOX))
        }
    }

    @Nested
    inner class Crate {
        @Test
        fun `adjacent match takes one layer`() {
            val engine = engineOf(matchSetup(mapOf(Pos(4, 1) to "X2")))
            val result = engine.trySwap(swapFrom, swapTo)
            val hit = result.hits(ObstacleType.CRATE).first { it.depth == 1 }
            assertEquals(Pos(4, 1), hit.pos)
            assertEquals(1, hit.layersLeft)
            assertEquals(1, result.hits(ObstacleType.CRATE).count { it.depth == 1 })
        }

        @Test
        fun `last layer removes the crate and tiles fill the cell`() {
            val engine = engineOf(matchSetup(mapOf(Pos(4, 1) to "X1")))
            val result = engine.trySwap(swapFrom, swapTo)
            assertEquals(0, result.hits(ObstacleType.CRATE).first().layersLeft)
            val board = engine.boardCopy()
            assertNull(board.blocker(Pos(4, 1)))
            assertTrue(board.playablePositions.all { board[it] != null || board.blocker(it) != null })
        }

        @Test
        fun `rocket hits crates in its path`() {
            val engine = engineOf(patternBoard(overrides = mapOf(special(Pos(3, 3), 'h'), Pos(3, 0) to "X2")))
            val result = engine.useHammer(Pos(3, 3))
            val hit = result.hits(ObstacleType.CRATE).first()
            assertEquals(Pos(3, 0), hit.pos)
            assertEquals(1, hit.layersLeft)
        }

        @Test
        fun `tiles above a crate stay above it`() {
            // Clear the tile under the crate: nothing may fall through.
            val board = patternBoard(overrides = mapOf(Pos(2, 3) to "X3"))
            val above = board[Pos(1, 3)]!!.id
            val engine = engineOf(board)
            engine.useHammer(Pos(4, 3))
            assertEquals(above, engine.tileAt(Pos(1, 3))!!.id)
            assertEquals(3, engine.boardCopy().blocker(Pos(2, 3))!!.layers)
            assertTrue(engine.tileAt(Pos(4, 3)) != null)
        }
    }

    @Nested
    inner class Chain {
        @Test
        fun `chained tile cannot be swapped`() {
            val board = matchSetup(mapOf(Pos(2, 2) to "G/L"))
            val engine = engineOf(board)
            assertFalse(engine.isValidSwap(swapFrom, swapTo))
            assertFalse(engine.trySwap(swapFrom, swapTo).valid)
        }

        @Test
        fun `matching a chained tile frees it but keeps the tile`() {
            val board = matchSetup(mapOf(Pos(3, 0) to "G/L"))
            val chainedId = board[Pos(3, 0)]!!.id
            val engine = engineOf(board)
            val result = engine.trySwap(swapFrom, swapTo)
            assertEquals(Pos(3, 0), result.hits(ObstacleType.CHAIN).single().pos)
            assertFalse(chainedId in result.clearedAt(1).map { it.tile.id })
            assertFalse(engine.boardCopy().isChained(Pos(3, 0)))
        }

        @Test
        fun `chained tile does not fall`() {
            val board = patternBoard(overrides = mapOf(Pos(2, 3) to "C/L".replaceFirst("C", baseSymbol(Pos(2, 3)).toString())))
            val chainedId = board[Pos(2, 3)]!!.id
            val engine = engineOf(board)
            engine.useHammer(Pos(4, 3))
            assertEquals(chainedId, engine.tileAt(Pos(2, 3))!!.id)
        }
    }

    @Nested
    inner class Frosting {
        @Test
        fun `clearing the tile on top melts one layer`() {
            val engine = engineOf(matchSetup(mapOf(Pos(3, 0) to "G/F2")))
            val result = engine.trySwap(swapFrom, swapTo)
            val melt = result.hits(ObstacleType.FROSTING).first()
            assertEquals(Pos(3, 0), melt.pos)
            assertEquals(1, melt.layersLeft)
            assertEquals(1, melt.depth)
        }

        @Test
        fun `hammer on a frosted tile melts it`() {
            val engine = engineOf(patternBoard(overrides = mapOf(Pos(1, 1) to "${baseSymbol(Pos(1, 1))}/F1")))
            engine.useHammer(Pos(1, 1))
            assertEquals(0, engine.boardCopy().frosting(Pos(1, 1)))
        }
    }

    @Nested
    inner class Syrup {
        @Test
        fun `syrup spreads when nothing touched it`() {
            val engine = engineOf(matchSetup(mapOf(Pos(6, 6) to "~")))
            val result = engine.trySwap(swapFrom, swapTo)
            val spread = result.eventsOf<SyrupSpread>().single()
            assertEquals(Pos(6, 6), spread.from)
            assertEquals(2, engine.boardCopy().obstacleLayers(ObstacleType.SYRUP))
        }

        @Test
        fun `syrup does not spread on a move that damaged syrup`() {
            val engine = engineOf(matchSetup(mapOf(Pos(4, 1) to "~", Pos(6, 6) to "~")))
            val result = engine.trySwap(swapFrom, swapTo)
            assertEquals(1, result.hits(ObstacleType.SYRUP).size)
            assertTrue(result.eventsOf<SyrupSpread>().isEmpty())
            assertEquals(1, engine.boardCopy().obstacleLayers(ObstacleType.SYRUP))
        }

        @Test
        fun `invalid swaps do not spread syrup`() {
            val engine = engineOf(patternBoard(overrides = mapOf(Pos(6, 6) to "~")))
            engine.trySwap(Pos(0, 0), Pos(0, 1))
            assertEquals(1, engine.boardCopy().obstacleLayers(ObstacleType.SYRUP))
        }
    }

    @Nested
    inner class CookieJar {
        @Test
        fun `adjacent match takes a layer and drops a treat`() {
            val engine = engineOf(matchSetup(mapOf(Pos(4, 0) to "J3")))
            val result = engine.trySwap(swapFrom, swapTo)
            val hit = result.hits(ObstacleType.COOKIE_JAR).first()
            assertEquals(Pos(4, 0), hit.pos)
            assertEquals(2, hit.layersLeft)
            assertEquals(1, hit.depth)
        }

        @Test
        fun `jar breaks after its last layer`() {
            val engine = engineOf(patternBoard(overrides = mapOf(Pos(2, 2) to "J1")))
            engine.useHammer(Pos(2, 2))
            assertNull(engine.boardCopy().blocker(Pos(2, 2)))
        }
    }

    @Nested
    inner class GiftBox {
        @Test
        fun `gift box falls and exits at the bottom row`() {
            val board = patternBoard(overrides = mapOf(Pos(5, 3) to "@"))
            val giftId = board[Pos(5, 3)]!!.id
            val engine = engineOf(board)
            val result = engine.useHammer(Pos(6, 3)) // clear the tile under the gift
            val exit = result.eventsOf<GiftExited>().single()
            assertEquals(giftId, exit.tile.id)
            assertEquals(Pos(6, 3), exit.pos)
            assertEquals(1, engine.giftsExited)
            assertNull(engine.boardCopy().positionOf(giftId))
        }

        @Test
        fun `gift boxes never match and cannot be hammered`() {
            val board = BoardParser.parse("@ @ @ O\nO G C R")
            assertTrue(MatchFinder.findGroups(board).isEmpty())
            assertFalse(engineOf(board).useHammer(Pos(0, 0)).valid)
        }

        @Test
        fun `gift boxes spawn from the top while some are still owed`() {
            val config = EngineConfig(TileColor.entries.take(4), giftsToSpawn = 1)
            val engine = Match3Engine.create(7, 7, config, seed = 3)
            assertEquals(1, engine.obstacleLayers(ObstacleType.GIFT_BOX))
            var spawned = false
            repeat(10) {
                if (spawned) return@repeat
                val m = engine.findValidMoves().first()
                spawned = engine.trySwap(m.a, m.b).eventsOf<BoardEvent.Spawn>().any { s -> s.tiles.any { it.tile.gift } }
            }
            assertTrue(spawned)
            assertEquals(0, engine.giftsToSpawn)
        }
    }

    @Nested
    inner class Kite {
        @Test
        fun `kite flies to an obstacle first`() {
            val engine = engineOf(patternBoard(overrides = mapOf(special(Pos(3, 3), 'k'), Pos(6, 0) to "X2")))
            engine.kiteTargetColors = setOf(TileColor.CHERRY)
            val result = engine.useHammer(Pos(3, 3))
            assertEquals(Pos(6, 0), result.activations().first { it.type == SpecialType.KITE }.target)
        }
    }

    @Nested
    inner class Hints {
        @Test
        fun `best move prefers making a special`() {
            val board = patternBoard(
                overrides = mapOf(
                    Pos(3, 0) to "G", Pos(3, 1) to "G", Pos(3, 2) to "O", Pos(3, 3) to "G",
                    Pos(2, 2) to "G",
                ),
            )
            val engine = engineOf(board)
            assertEquals(Move(Pos(2, 2), Pos(3, 2)), engine.bestMove())
        }

        @Test
        fun `ranked moves are exactly the valid moves`() {
            val engine = Match3Engine.create(8, 8, ALL_COLOURS, seed = 4)
            assertEquals(engine.findValidMoves().toSet(), engine.rankMoves().toSet())
        }
    }

    @Test
    fun `random play with every obstacle keeps the board consistent and deterministic`() {
        val layout = """
            . . . X2 . . .
            . P/L . . . ~ .
            . . ./F2 . . . .
            J3 . . . . . .
            . . . ./F1 X1 . .
            . @ . . . . .
            . . . . . . .
        """
        fun play(seed: Long): Pair<String, List<MoveResult>> {
            val template = BoardParser.parse(layout)
            val engine = Match3Engine.create(template, EngineConfig(TileColor.entries.take(5), giftsToSpawn = 2), seed)
            val results = List(40) { i ->
                val moves = engine.rankMoves()
                val m = moves[i % moves.size]
                engine.trySwap(m.a, m.b)
            }
            val board = engine.boardCopy()
            assertTrue(MatchFinder.findGroups(board).isEmpty())
            assertTrue(board.playablePositions.all { board[it] != null || board.blocker(it) != null }, "hole in board:\n$board")
            assertTrue(engine.hasValidMove())
            // Snapshot survives JSON with every obstacle.
            val json = Json.encodeToString(EngineSnapshot.serializer(), engine.snapshot())
            val restored = Match3Engine.restore(Json.decodeFromString(EngineSnapshot.serializer(), json))
            assertEquals(board.toLayoutString(), restored.boardCopy().toLayoutString())
            return board.toLayoutString() to results
        }
        for (seed in 1L..5L) assertEquals(play(seed), play(seed))
    }
}
