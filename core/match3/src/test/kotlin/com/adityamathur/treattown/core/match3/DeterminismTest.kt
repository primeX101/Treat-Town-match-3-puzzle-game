package com.adityamathur.treattown.core.match3

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class DeterminismTest {

    private fun play(engine: Match3Engine, moves: Int, offset: Int = 0): List<MoveResult> = List(moves) { i ->
        val valid = engine.findValidMoves()
        val move = valid[(i + offset) * 7 % valid.size]
        engine.trySwap(move.a, move.b)
    }

    @Test
    fun `same seed and moves give identical results`() {
        val a = Match3Engine.create(9, 9, ALL_COLOURS, seed = 2024)
        val b = Match3Engine.create(9, 9, ALL_COLOURS, seed = 2024)
        assertEquals(a.boardCopy().toLayoutString(), b.boardCopy().toLayoutString())

        val ra = play(a, 30)
        val rb = play(b, 30)

        assertEquals(ra, rb)
        assertEquals(a.boardCopy().toLayoutString(), b.boardCopy().toLayoutString())
        assertEquals(a.score, b.score)
    }

    @Test
    fun `different seeds give different boards`() {
        val a = Match3Engine.create(9, 9, ALL_COLOURS, seed = 1)
        val b = Match3Engine.create(9, 9, ALL_COLOURS, seed = 2)
        assertNotEquals(a.boardCopy().toLayoutString(), b.boardCopy().toLayoutString())
    }

    @Test
    fun `snapshot survives json and resumes identically`() {
        val original = Match3Engine.create(8, 8, ALL_COLOURS, seed = 77)
        original.kiteTargetColors = setOf(TileColor.MUFFIN)
        play(original, 10)

        val json = Json.encodeToString(EngineSnapshot.serializer(), original.snapshot())
        val restored = Match3Engine.restore(Json.decodeFromString(EngineSnapshot.serializer(), json))

        assertEquals(original.boardCopy().toLayoutString(), restored.boardCopy().toLayoutString())
        assertEquals(original.score, restored.score)
        assertEquals(play(original, 15, offset = 3), play(restored, 15, offset = 3))
    }
}
