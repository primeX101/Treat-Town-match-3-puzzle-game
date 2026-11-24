package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.Fall
import com.adityamathur.treattown.core.match3.BoardEvent.SpecialCreated
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Special + special swaps. The tile at [a] is dragged onto [b]; combos centre on [b]. */
class ComboTest {

    private val a = Pos(3, 3)
    private val b = Pos(3, 4)

    private fun combo(first: String, second: String, seed: Long = 7L): Pair<Board, MoveResult> {
        val board = patternBoard(overrides = mapOf(a to first, b to second))
        val result = engineOf(board, seed).trySwap(a, b)
        assertTrue(result.valid, "combo swap must be valid")
        return board to result
    }

    private fun tok(p: Pos, suffix: Char) = "${baseSymbol(p)}$suffix"

    @Test
    fun `rocket plus rocket clears a cross`() {
        val (_, result) = combo(tok(a, 'h'), tok(b, 'v'))
        assertEquals((rowPositions(3) + colPositions(4)).toSet(), result.clearedPositionsAt(1))
        assertEquals(SpecialType.ROCKET_V, result.activations().first().comboWith)
    }

    @Test
    fun `rocket plus bomb clears three rows and three columns`() {
        val (_, result) = combo(tok(a, 'h'), tok(b, 'b'))
        val expected = ((2..4).flatMap { rowPositions(it) } + (3..5).flatMap { colPositions(it) }).toSet()
        assertEquals(33, expected.size)
        assertEquals(expected, result.clearedPositionsAt(1))
    }

    @Test
    fun `bomb plus bomb blasts 5x5 twice`() {
        val (board, result) = combo(tok(a, 'b'), tok(b, 'b'))
        val keptId = board[a]!!.id // the dragged bomb stays armed at b
        val blasts = result.activations().filter { it.type == SpecialType.BOMB && it.tileId == keptId }
        assertEquals(2, blasts.size)
        assertEquals(24, blasts[0].affected.size) // 5x5 minus the armed bomb itself
        assertTrue(blasts[0].secondBlastPending)
        assertEquals(24, result.clearedAt(1).size)
        assertTrue(result.events.indexOfFirst { it is Fall } < result.events.indexOf(blasts[1]))
        assertTrue(keptId in result.allClearedIds())
    }

    @Test
    fun `kite carries a rocket to its target`() {
        val (_, result) = combo(tok(a, 'k'), tok(b, 'h'))
        val kite = result.activations().first { it.type == SpecialType.KITE }
        assertEquals(b, kite.pos)
        assertEquals(SpecialType.ROCKET_H, kite.comboWith)
        assertNotNull(kite.target)
        val carried = result.activations().first { it.type == SpecialType.ROCKET_H }
        assertEquals(kite.target, carried.pos)
        assertTrue(rowPositions(kite.target!!.row).all { it in result.clearedPositionsAt(1) })
    }

    @Test
    fun `kite carries a bomb that also blasts twice`() {
        val (_, result) = combo(tok(a, 'k'), tok(b, 'b'))
        val kite = result.activations().first { it.type == SpecialType.KITE }
        val bombs = result.activations().filter { it.type == SpecialType.BOMB && it.pos == kite.target }
        assertTrue(bombs.isNotEmpty())
        assertTrue(bombs.first().secondBlastPending)
        assertTrue(result.activations().count { it.type == SpecialType.BOMB } >= 2)
    }

    @Test
    fun `kite plus kite flies twice`() {
        val (_, result) = combo(tok(a, 'k'), tok(b, 'k'))
        val kites = result.activations().filter { it.type == SpecialType.KITE }
        assertTrue(kites.size >= 2)
        assertEquals(SpecialType.KITE, kites[0].comboWith)
        assertEquals(kites[0].target, kites[1].pos)
    }

    @Test
    fun `rainbow plus rocket turns the most common colour into rockets`() {
        val (board, result) = combo("*", tok(b, 'h'))
        val converted = result.eventsOf<SpecialCreated>().filter { it.depth == 1 }
        assertTrue(converted.isNotEmpty())
        assertTrue(converted.all { it.tile.special!!.isRocket })
        val colour = converted.first().tile.color!!
        assertTrue(converted.all { it.tile.color == colour })

        // Every plain tile of that colour (other than the swapped pair) was converted and cleared.
        val expected = board.idsWhere { it.color == colour && !it.isSpecial } - board[a]!!.id - board[b]!!.id
        assertEquals(expected, converted.map { it.tile.id }.toSet())
        assertTrue(expected.all { it in result.clearedAt(1).map { c -> c.tile.id } })
        assertEquals(SpecialType.ROCKET_H, result.activations().first { it.type == SpecialType.RAINBOW }.comboWith)
    }

    @Test
    fun `rainbow plus bomb turns a colour into bombs that all go off`() {
        val (_, result) = combo("*", tok(b, 'b'))
        val converted = result.eventsOf<SpecialCreated>().filter { it.depth == 1 }
        assertTrue(converted.isNotEmpty())
        assertTrue(converted.all { it.tile.special == SpecialType.BOMB })
        val bombActivations = result.activations().filter { it.type == SpecialType.BOMB }.map { it.tileId }
        assertTrue(converted.all { it.tile.id in bombActivations })
        assertTrue(converted.all { it.tile.id in result.allClearedIds() })
    }

    @Test
    fun `rainbow plus kite turns a colour into kites that all fly`() {
        val (_, result) = combo(tok(a, 'k'), "*")
        val converted = result.eventsOf<SpecialCreated>().filter { it.depth == 1 }
        assertTrue(converted.isNotEmpty())
        assertTrue(converted.all { it.tile.special == SpecialType.KITE })
        val kiteIds = result.activations().filter { it.type == SpecialType.KITE }.map { it.tileId }
        assertTrue(converted.all { it.tile.id in kiteIds })
    }

    @Test
    fun `rainbow plus rainbow clears the whole board`() {
        val (_, result) = combo("*", "*")
        assertEquals(49, result.clearedAt(1).size)
    }

    @Test
    fun `combo counts both specials as used`() {
        val (_, result) = combo(tok(a, 'h'), tok(b, 'v'))
        assertEquals(1, result.specialsActivated[SpecialType.ROCKET_H])
        assertEquals(1, result.specialsActivated[SpecialType.ROCKET_V])
    }
}
