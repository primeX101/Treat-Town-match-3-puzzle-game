package com.adityamathur.treattown.core.match3

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class GameSessionTest {

    private fun level(
        goals: List<GoalSpec>,
        moves: Int = 30,
        colors: List<TileColor> = TileColor.entries.take(4),
        stars: List<Int> = listOf(100, 1_000, 100_000),
    ) = LevelSpec(
        id = 1, rows = 7, cols = 7, colors = colors, moves = moves,
        goals = goals, starScores = stars,
    ).validate()

    /** Plays the first valid move until the session ends or [limit] moves are made. */
    private fun GameSession.playOut(limit: Int = 200): List<TurnResult> = buildList {
        repeat(limit) {
            if (status != SessionStatus.PLAYING) return@buildList
            val move = findValidMoves().first()
            add(swap(move.a, move.b))
        }
    }

    @Test
    fun `valid move uses one move and invalid move uses none`() {
        val session = GameSession.start(level(listOf(GoalSpec.Score(1_000_000))), seed = 4)
        val move = session.findValidMoves().first()
        assertTrue(session.swap(move.a, move.b).valid)
        assertEquals(29, session.movesLeft)

        val invalid = session.board().playablePositions.firstNotNullOf { p ->
            val q = Pos(p.row, p.col + 1)
            if (session.board().isPlayable(q) && !session.isValidSwap(p, q)) p to q else null
        }
        assertFalse(session.swap(invalid.first, invalid.second).valid)
        assertEquals(29, session.movesLeft)
    }

    @Test
    fun `collect goal counts cleared tiles of its colour and emits GoalCollected`() {
        val session = GameSession.start(level(listOf(GoalSpec.Collect(TileColor.CUPCAKE, 1_000))), seed = 9)
        val turns = session.playOut(limit = 15)
        val cleared = turns.flatMap { it.move!!.events }
            .filterIsInstance<BoardEvent.TilesCleared>()
            .flatMap { it.tiles }
            .count { it.tile.color == TileColor.CUPCAKE }
        assertEquals(cleared, session.goals.single().current)

        val collected = turns.flatMap { it.events }.filterIsInstance<BoardEvent.GoalCollected>()
        assertEquals(cleared, collected.sumOf { it.tiles.size })
        collected.forEach { e -> assertTrue(e.tiles.all { it.color == TileColor.CUPCAKE }) }
    }

    @Test
    fun `goal collected follows its TilesCleared event`() {
        val session = GameSession.start(level(listOf(GoalSpec.Collect(TileColor.DONUT, 1_000))), seed = 2)
        val events = session.playOut(limit = 10).flatMap { it.events }
        events.forEachIndexed { i, e ->
            if (e is BoardEvent.GoalCollected) {
                val previous = events.subList(0, i).last { it !is BoardEvent.GoalCollected }
                assertTrue(previous is BoardEvent.TilesCleared)
            }
        }
    }

    @Test
    fun `running out of moves fails the level`() {
        val session = GameSession.start(level(listOf(GoalSpec.Score(10_000_000)), moves = 3), seed = 1)
        val turns = session.playOut()
        assertEquals(3, turns.size)
        assertEquals(SessionStatus.FAILED, session.status)
        assertEquals(0, session.stars)
        assertTrue(session.goalsRemainingPct in 1..100)
        assertFalse(session.swap(Pos(0, 0), Pos(0, 1)).valid)
    }

    @Test
    fun `extra moves bring a failed level back`() {
        val session = GameSession.start(level(listOf(GoalSpec.Score(10_000_000)), moves = 1), seed = 1)
        session.playOut()
        assertEquals(SessionStatus.FAILED, session.status)
        session.addMoves(5)
        assertEquals(SessionStatus.PLAYING, session.status)
        assertEquals(5, session.movesLeft)
    }

    @Test
    fun `winning turns leftover moves into a treat bonus`() {
        val session = GameSession.start(level(listOf(GoalSpec.Collect(TileColor.MACARON, 3)), moves = 25), seed = 3)
        val turns = session.playOut()
        val last = turns.last()

        assertEquals(SessionStatus.WON, session.status)
        assertEquals(SessionStatus.WON, last.status)
        assertTrue(last.treatBonusMoves > 0)
        assertEquals(session.movesLeftAtWin, last.treatBonusMoves)
        assertEquals(0, session.movesLeft)

        val bonus = last.events.filterIsInstance<BoardEvent.TreatBonus>().single()
        assertEquals(last.treatBonusMoves, bonus.movesLeft)
        val bonusRockets = last.events.dropWhile { it !is BoardEvent.TreatBonus }
            .filterIsInstance<BoardEvent.SpecialCreated>()
            .filter { it.depth == 0 }
        assertEquals(last.treatBonusMoves, bonusRockets.size)
        assertTrue(bonusRockets.all { it.tile.special!!.isRocket })
        assertTrue(session.stars >= 1)
    }

    @Test
    fun `stars follow score thresholds`() {
        val session = GameSession.start(
            level(listOf(GoalSpec.Collect(TileColor.MACARON, 3)), stars = listOf(10, 20, 30)),
            seed = 3,
        )
        session.playOut()
        assertEquals(3, session.stars)
    }

    @Test
    fun `score goal tracks the engine score`() {
        val session = GameSession.start(level(listOf(GoalSpec.Score(300))), seed = 8)
        session.playOut()
        assertEquals(SessionStatus.WON, session.status)
        assertTrue(session.goals.single().done)
    }

    @Test
    fun `snapshot restores a session that plays on identically`() {
        val spec = level(listOf(GoalSpec.Collect(TileColor.COOKIE, 1_000)), moves = 40)
        val original = GameSession.start(spec, seed = 21)
        original.playOut(limit = 5)

        val json = Json.encodeToString(SessionSnapshot.serializer(), original.snapshot())
        val restored = GameSession.restore(spec, Json.decodeFromString(SessionSnapshot.serializer(), json))

        assertEquals(original.movesLeft, restored.movesLeft)
        assertEquals(original.goals, restored.goals)
        assertEquals(original.playOut(limit = 5), restored.playOut(limit = 5))
    }

    @Test
    fun `clear-all goal counts obstacle layers and is won when none remain`() {
        val spec = LevelSpec(
            id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(4), moves = 60,
            goals = listOf(GoalSpec.ClearAll(ObstacleType.CRATE)), starScores = listOf(1, 2, 3),
            layout = listOf(
                ". . . . . . .",
                ". . . . . . .",
                ". . X2 . X1 . .",
                ". . . . . . .",
                ". . . . . . .",
                ". . . . . . .",
                ". . . . . . .",
            ),
        ).validate()
        val session = GameSession.start(spec, seed = 6)
        assertEquals(3, session.goals.single().target)
        val turns = mutableListOf<TurnResult>()
        while (session.status == SessionStatus.PLAYING) {
            val move = session.hint()!!
            turns += session.swap(move.a, move.b)
        }
        assertEquals(SessionStatus.WON, session.status)
        val collected = turns.flatMap { it.events }.filterIsInstance<BoardEvent.GoalCollected>()
        assertEquals(3, collected.size)
        assertEquals(0, collected.last().remaining)
    }

    @Test
    fun `bring-down goal spawns gift boxes and counts them leaving`() {
        val spec = LevelSpec(
            id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(4), moves = 80,
            goals = listOf(GoalSpec.BringDown(2)), starScores = listOf(1, 2, 3),
        ).validate()
        val session = GameSession.start(spec, seed = 2)
        assertEquals(2, session.goals.single().remaining)
        while (session.status == SessionStatus.PLAYING) {
            val move = session.hint()!!
            session.swap(move.a, move.b)
        }
        assertEquals(SessionStatus.WON, session.status)
        assertTrue(session.goals.single().done)
    }

    @Test
    fun `clear-all needs that obstacle in the layout`() {
        assertThrows<IllegalArgumentException> {
            level(listOf(GoalSpec.ClearAll(ObstacleType.CRATE)))
        }
    }

    @Test
    fun `invalid level definitions are rejected`() {
        assertThrows<IllegalArgumentException> {
            level(listOf(GoalSpec.Collect(TileColor.MUFFIN, 5))) // muffin not in the 4 colours
        }
        assertThrows<IllegalArgumentException> { level(emptyList()) }
        assertThrows<IllegalArgumentException> {
            level(listOf(GoalSpec.Score(10)), stars = listOf(3, 2, 1))
        }
    }
}
