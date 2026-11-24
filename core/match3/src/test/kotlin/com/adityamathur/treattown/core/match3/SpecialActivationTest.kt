package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Fall
import com.adityamathur.treattown.core.match3.BoardEvent.SpecialActivated
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Single specials going off (via the Hammer booster or as part of a match). */
class SpecialActivationTest {

    private val center = Pos(3, 3)

    @Test
    fun `horizontal rocket clears its row`() {
        val engine = engineOf(patternBoard(overrides = mapOf(special(center, 'h'))))
        val result = engine.useHammer(center)

        val activation = result.activations().first()
        assertEquals(SpecialType.ROCKET_H, activation.type)
        assertEquals(rowPositions(3), activation.affected)
        assertEquals(rowPositions(3).toSet(), result.clearedPositionsAt(1))
    }

    @Test
    fun `vertical rocket clears its column`() {
        val engine = engineOf(patternBoard(overrides = mapOf(special(center, 'v'))))
        val result = engine.useHammer(center)
        assertEquals(colPositions(3).toSet(), result.clearedPositionsAt(1))
    }

    @Test
    fun `rocket skips holes`() {
        val board = BoardParser.parse(
            """
            P O G C R
            G C # Rh P
            R B P O G
            """,
        )
        val result = engineOf(board).useHammer(Pos(1, 3))
        assertEquals(setOf(Pos(1, 0), Pos(1, 1), Pos(1, 3), Pos(1, 4)), result.clearedPositionsAt(1))
    }

    @Test
    fun `bomb blasts 3x3 then blasts again after the cascade`() {
        val engine = engineOf(patternBoard(overrides = mapOf(special(center, 'b'))))
        val bombId = engine.tileAt(center)!!.id
        val result = engine.useHammer(center)

        val blasts = result.activations().filter { it.type == SpecialType.BOMB && it.tileId == bombId }
        assertEquals(2, blasts.size)
        assertTrue(blasts[0].secondBlastPending)
        assertEquals(8, blasts[0].affected.size)
        assertEquals((engineOf(patternBoard()).boardCopy().area(center, 1) - center).toSet(), result.clearedPositionsAt(1))

        // The armed bomb fell one row (the cell below it was cleared) before blasting again.
        val firstFall = result.events.indexOfFirst { it is Fall }
        assertTrue(firstFall < result.events.indexOf(blasts[1]))
        assertEquals(Pos(4, 3), blasts[1].pos)
        assertEquals(9, blasts[1].affected.size)
        assertTrue(bombId in result.allClearedIds())
        assertTrue(engine.boardCopy().positionOf(bombId) == null)
    }

    @Test
    fun `kite clears its neighbours and flies to a goal colour`() {
        val engine = engineOf(patternBoard(overrides = mapOf(special(center, 'k'))))
        engine.kiteTargetColors = setOf(TileColor.CHERRY)
        val before = engine.boardCopy()
        val result = engine.useHammer(center)

        val kite = result.activations().first { it.type == SpecialType.KITE }
        assertEquals(center.neighbours().toSet(), kite.affected.toSet())
        assertNotNull(kite.target)
        val target = kite.target!!
        assertEquals(TileColor.CHERRY, before[target]!!.color)
        assertFalse(target in center.neighbours())
        assertEquals(center.neighbours().toSet() + center + target, result.clearedPositionsAt(1))
    }

    @Test
    fun `rainbow swirl swapped with a tile clears that colour`() {
        val board = patternBoard(overrides = mapOf(center to "*"))
        val engine = engineOf(board)
        val rainbowId = board[center]!!.id
        val cherries = board.idsWhere { it.color == TileColor.CHERRY }

        val result = engine.trySwap(center, Pos(3, 4)) // (3,4) is a Cherry

        assertTrue(result.valid)
        val cleared = result.clearedAt(1).map { it.tile.id }.toSet()
        assertEquals(cherries + rainbowId, cleared)
        assertEquals(SpecialType.RAINBOW, result.activations().first().type)
    }

    @Test
    fun `special inside a match goes off`() {
        // Row 3 G G _ G with a horizontal rocket at (3,0); dragging G down completes the line.
        val board = patternBoard(
            overrides = mapOf(
                Pos(3, 0) to "Gv", Pos(3, 1) to "G", Pos(3, 2) to "O", Pos(3, 3) to "C",
                Pos(2, 2) to "G",
            ),
        )
        val result = engineOf(board).trySwap(Pos(2, 2), Pos(3, 2))
        val rocket = result.activations().first()
        assertEquals(SpecialType.ROCKET_V, rocket.type)
        assertTrue(colPositions(0).toSet().all { it in result.clearedPositionsAt(1) })
    }

    @Test
    fun `hammer on a plain tile clears just that tile`() {
        val engine = engineOf(patternBoard())
        val result = engine.useHammer(Pos(0, 0))
        assertTrue(result.valid)
        assertEquals(setOf(Pos(0, 0)), result.clearedPositionsAt(1))
        assertFalse(engine.useHammer(Pos(9, 9)).valid)
    }

    @Test
    fun `activation events carry the special type`() {
        val engine = engineOf(patternBoard(overrides = mapOf(special(center, 'v'))))
        val result = engine.useHammer(center)
        assertEquals(1, result.specialsActivated[SpecialType.ROCKET_V])
        assertTrue(result.events.first() is SpecialActivated)
    }
}
