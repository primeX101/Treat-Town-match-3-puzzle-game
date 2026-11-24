package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class MatchFinderTest {

    private fun groups(layout: String, preferred: List<Pos> = emptyList()) =
        MatchFinder.findGroups(BoardParser.parse(layout), preferred)

    private fun single(layout: String, preferred: List<Pos> = emptyList()): MatchGroup {
        val found = groups(layout, preferred)
        assertEquals(1, found.size, "expected exactly one group, got $found")
        return found.single()
    }

    @Nested
    inner class Lines {
        @Test
        fun `three in a row`() {
            val g = single(
                """
                P P P O
                O G C R
                """,
            )
            assertEquals(listOf(Pos(0, 0), Pos(0, 1), Pos(0, 2)), g.cells)
            assertEquals(TileColor.CUPCAKE, g.color)
            assertNull(g.special)
        }

        @Test
        fun `three in a column`() {
            val g = single(
                """
                O P
                G P
                C P
                """,
            )
            assertEquals(listOf(Pos(0, 1), Pos(1, 1), Pos(2, 1)), g.cells)
            assertNull(g.special)
        }

        @Test
        fun `two separate groups`() {
            val found = groups("P P P O O O")
            assertEquals(2, found.size)
            assertEquals(setOf(TileColor.CUPCAKE, TileColor.DONUT), found.map { it.color }.toSet())
        }

        @Test
        fun `holes break a run`() {
            assertTrue(groups("P P # P P").isEmpty())
        }

        @Test
        fun `empty cells break a run`() {
            assertTrue(groups("P P . P P").isEmpty())
        }

        @Test
        fun `rainbow swirl never matches`() {
            assertTrue(groups("P * P P O").isEmpty())
        }
    }

    @Nested
    inner class Specials {
        @Test
        fun `horizontal four makes a horizontal rocket`() {
            val g = single(
                """
                P P P P
                O G O G
                """,
            )
            assertEquals(SpecialType.ROCKET_H, g.special)
            assertEquals(4, g.cells.size)
        }

        @Test
        fun `vertical four makes a vertical rocket`() {
            val g = single(
                """
                P O
                P G
                P O
                P G
                """,
            )
            assertEquals(SpecialType.ROCKET_V, g.special)
        }

        @Test
        fun `five in a line makes a rainbow swirl in the middle`() {
            val g = single("P P P P P")
            assertEquals(SpecialType.RAINBOW, g.special)
            assertEquals(Pos(0, 2), g.anchor)
        }

        @Test
        fun `L shape makes a bomb at the corner`() {
            val g = single(
                """
                P O G
                P G O
                P P P
                """,
            )
            assertEquals(SpecialType.BOMB, g.special)
            assertEquals(Pos(2, 0), g.anchor)
            assertEquals(5, g.cells.size)
        }

        @Test
        fun `T shape makes a bomb at the junction`() {
            val g = single(
                """
                P P P
                O P G
                G P O
                """,
            )
            assertEquals(SpecialType.BOMB, g.special)
            assertEquals(Pos(0, 1), g.anchor)
        }

        @Test
        fun `2x2 square makes a kite`() {
            val g = single(
                """
                P P O
                P P G
                O G C
                """,
            )
            assertEquals(SpecialType.KITE, g.special)
            assertEquals(4, g.cells.size)
            assertEquals(Pos(1, 0), g.anchor)
        }
    }

    @Nested
    inner class Priority {
        @Test
        fun `rainbow beats bomb`() {
            val g = single(
                """
                P P P P P
                O G P C O
                G C P O G
                """,
            )
            assertEquals(SpecialType.RAINBOW, g.special)
        }

        @Test
        fun `bomb beats kite`() {
            val g = single(
                """
                P P P
                P P O
                P G C
                """,
            )
            assertEquals(SpecialType.BOMB, g.special)
        }

        @Test
        fun `kite beats rocket`() {
            val g = single(
                """
                P P P P
                P P O G
                O G C R
                """,
            )
            assertEquals(SpecialType.KITE, g.special)
        }
    }

    @Nested
    inner class Anchors {
        @Test
        fun `special goes to the swapped tile`() {
            val g = single(
                """
                P P P P
                O G O G
                """,
                preferred = listOf(Pos(0, 3)),
            )
            assertEquals(Pos(0, 3), g.anchor)
        }

        @Test
        fun `special never replaces an existing special`() {
            val g = single(
                """
                P P Ph P
                O G O G
                """,
                preferred = listOf(Pos(0, 2)),
            )
            assertEquals(Pos(0, 1), g.anchor)
        }
    }

    @Nested
    inner class Helpers {
        @Test
        fun `hasMatchAt sees lines and squares`() {
            val board = BoardParser.parse(
                """
                P P P O
                G G C O
                G G R C
                """,
            )
            assertTrue(MatchFinder.hasMatchAt(board, Pos(0, 1)))
            assertTrue(MatchFinder.hasMatchAt(board, Pos(2, 1)))
            assertFalse(MatchFinder.hasMatchAt(board, Pos(1, 3)))
        }

        @Test
        fun `wouldMatch predicts lines and squares`() {
            val board = BoardParser.parse(
                """
                P P . O
                G G R O
                G . R C
                """,
            )
            assertTrue(MatchFinder.wouldMatch(board, Pos(0, 2), TileColor.CUPCAKE))
            assertTrue(MatchFinder.wouldMatch(board, Pos(2, 1), TileColor.MACARON))
            assertFalse(MatchFinder.wouldMatch(board, Pos(0, 2), TileColor.DONUT))
            assertFalse(MatchFinder.wouldMatch(board, Pos(0, 2), TileColor.CUPCAKE) { false })
        }
    }
}
