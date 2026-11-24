package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Fall
import com.adityamathur.treattown.core.match3.BoardEvent.InvalidSwapBounce
import com.adityamathur.treattown.core.match3.BoardEvent.Match
import com.adityamathur.treattown.core.match3.BoardEvent.Spawn
import com.adityamathur.treattown.core.match3.BoardEvent.SpecialCreated
import com.adityamathur.treattown.core.match3.BoardEvent.Swap
import com.adityamathur.treattown.core.match3.BoardEvent.TilesCleared
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SwapTest {

    /**
     * Row 3 reads G G O G. Dragging the G at (2,2) down onto (3,2) makes G G G G,
     * a horizontal 4-match.
     */
    private fun rocketSetup(): Board = patternBoard(
        overrides = mapOf(
            Pos(3, 0) to "G", Pos(3, 1) to "G", Pos(3, 2) to "O", Pos(3, 3) to "G",
            Pos(2, 2) to "G",
        ),
    )

    @Test
    fun `swap without a match bounces back and leaves the board unchanged`() {
        val engine = engineOf(patternBoard())
        val before = engine.boardCopy().toLayoutString()

        val result = engine.trySwap(Pos(0, 0), Pos(0, 1))

        assertFalse(result.valid)
        assertEquals(listOf(InvalidSwapBounce(Pos(0, 0), Pos(0, 1))), result.events)
        assertEquals(before, engine.boardCopy().toLayoutString())
        assertEquals(0, engine.score)
    }

    @Test
    fun `non-adjacent and hole swaps are rejected silently`() {
        val engine = engineOf(BoardParser.parse("P O # G\nG C R B"))
        assertFalse(engine.trySwap(Pos(0, 0), Pos(1, 1)).valid)
        assertTrue(engine.trySwap(Pos(0, 0), Pos(1, 1)).events.isEmpty())
        assertFalse(engine.trySwap(Pos(0, 1), Pos(0, 2)).valid)
    }

    @Test
    fun `valid swap emits events in playback order`() {
        val engine = engineOf(rocketSetup())
        val result = engine.trySwap(Pos(2, 2), Pos(3, 2))

        assertTrue(result.valid)
        val kinds = result.events.map { it::class }
        assertEquals(Swap::class, kinds[0])
        assertEquals(Match::class, kinds[1])
        assertTrue(kinds.indexOf(TilesCleared::class) < kinds.indexOf(SpecialCreated::class))
        assertTrue(kinds.indexOf(SpecialCreated::class) < kinds.indexOf(Fall::class))
        assertTrue(kinds.indexOf(Fall::class) < kinds.indexOf(Spawn::class))
    }

    @Test
    fun `four in a row creates a rocket at the swapped tile`() {
        val engine = engineOf(rocketSetup())
        val result = engine.trySwap(Pos(2, 2), Pos(3, 2))

        val match = result.eventsOf<Match>().first()
        assertEquals((0..3).map { Pos(3, it) }, match.cells)
        val created = result.eventsOf<SpecialCreated>().first()
        assertEquals(Pos(3, 2), created.pos)
        assertEquals(SpecialType.ROCKET_H, created.tile.special)
        assertEquals(TileColor.MACARON, created.tile.color)
        assertEquals(1, result.specialsCreated[SpecialType.ROCKET_H])
    }

    @Test
    fun `isValidSwap agrees with trySwap and has no side effects`() {
        val engine = engineOf(rocketSetup())
        val before = engine.boardCopy().toLayoutString()
        assertTrue(engine.isValidSwap(Pos(2, 2), Pos(3, 2)))
        assertFalse(engine.isValidSwap(Pos(0, 0), Pos(0, 1)))
        assertTrue(Move(Pos(2, 2), Pos(3, 2)) in engine.findValidMoves())
        assertEquals(before, engine.boardCopy().toLayoutString())
    }

    @Test
    fun `score counts cleared tiles and special bonus`() {
        val engine = engineOf(rocketSetup())
        val result = engine.trySwap(Pos(2, 2), Pos(3, 2))
        val depthOne = result.clearedAt(1).size * Scoring.TILE_POINTS + Scoring.creationBonus(SpecialType.ROCKET_H)
        assertTrue(result.scoreGained >= depthOne)
        assertEquals(result.scoreGained, engine.score)
    }

    @Test
    fun `cleared colours are counted for goals`() {
        val engine = engineOf(rocketSetup())
        val result = engine.trySwap(Pos(2, 2), Pos(3, 2))
        assertTrue((result.clearedByColor[TileColor.MACARON] ?: 0) >= 3)
    }
}
