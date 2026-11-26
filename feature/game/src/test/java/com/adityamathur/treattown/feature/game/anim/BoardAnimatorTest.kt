package com.adityamathur.treattown.feature.game.anim

import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.EngineConfig
import com.adityamathur.treattown.core.match3.GameSession
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.Match3Engine
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.SessionStatus
import com.adityamathur.treattown.core.match3.TileColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.roundToInt

class BoardAnimatorTest {

    /** After all events play, every visual sits exactly where the engine says its tile is. */
    private fun assertInSync(animator: BoardAnimator, engine: Match3Engine, context: String) {
        val board = engine.boardCopy()
        val expected = board.playablePositions.mapNotNull { p -> board[p]?.let { it.id to (p to it) } }.toMap()
        assertEquals(expected.keys, animator.tiles.keys, "tile ids differ $context")
        for ((id, v) in animator.tiles) {
            val (p, tile) = expected.getValue(id)
            assertEquals(p, Pos(v.row.roundToInt(), v.col.roundToInt()), "tile $id position $context")
            assertEquals(v.row, v.row.roundToInt().toFloat(), 1e-4f, "tile $id not resting $context")
            assertEquals(tile, v.tile, "tile $id content $context")
            assertEquals(1f, v.scale, 1e-4f)
            assertEquals(1f, v.alpha, 1e-4f)
        }
    }

    @Test
    fun `visuals match the engine after many moves`() {
        for (seed in 1L..10L) {
            val engine = Match3Engine.create(8, 8, EngineConfig(TileColor.entries.take(5)), seed)
            val animator = BoardAnimator().apply { reset(engine.boardCopy()) }
            repeat(25) { i ->
                val moves = engine.findValidMoves()
                val move = moves[(i * 13) % moves.size]
                animator.enqueue(engine.trySwap(move.a, move.b).events)
                animator.finishAll()
                assertInSync(animator, engine, "seed $seed move $i")
            }
        }
    }

    @Test
    fun `invalid swap bounces back to the same layout`() {
        val engine = Match3Engine.create(7, 7, EngineConfig(TileColor.entries), 5)
        val animator = BoardAnimator().apply { reset(engine.boardCopy()) }
        val p = engine.boardCopy().playablePositions.first { p ->
            val q = Pos(p.row, p.col + 1)
            engine.isPlayable(q) && !engine.isValidSwap(p, q)
        }
        val result = engine.trySwap(p, Pos(p.row, p.col + 1))
        animator.enqueue(result.events)
        animator.advance(140f) // halfway: tiles are displaced
        assertTrue(animator.tiles.values.any { it.col != it.col.roundToInt().toFloat() })
        animator.finishAll()
        assertInSync(animator, engine, "after bounce")
    }

    @Test
    fun `whole level with treat bonus stays in sync and reports every event`() {
        val level = LevelSpec(
            id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(4), moves = 25,
            goals = listOf(GoalSpec.Collect(TileColor.CUPCAKE, 6)), starScores = listOf(1, 2, 3),
        )
        val session = GameSession.start(level, seed = 12)
        val animator = BoardAnimator().apply { reset(session.board()) }
        val reported = mutableListOf<BoardEvent>()
        animator.onEvent = { reported += it }
        val all = mutableListOf<BoardEvent>()
        while (session.status == SessionStatus.PLAYING) {
            val move = session.findValidMoves().first()
            val turn = session.swap(move.a, move.b)
            all += turn.events
            animator.enqueue(turn.events)
            animator.finishAll()
        }
        assertEquals(SessionStatus.WON, session.status)
        assertEquals(all, reported)
        val board = session.board()
        for ((id, v) in animator.tiles) assertEquals(board[Pos(v.row.roundToInt(), v.col.roundToInt())]!!.id, id)
    }

    @Test
    fun `treat bonus plays fast and can be skipped`() {
        val level = LevelSpec(
            id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(4), moves = 30,
            goals = listOf(GoalSpec.Collect(TileColor.CUPCAKE, 3)), starScores = listOf(1, 2, 3),
        )
        val session = GameSession.start(level, seed = 5)
        val animator = BoardAnimator().apply { reset(session.board()) }
        var turn = session.swap(session.findValidMoves().first().a, session.findValidMoves().first().b)
        while (session.status == SessionStatus.PLAYING) {
            animator.enqueue(turn.events)
            animator.finishAll()
            val m = session.findValidMoves().first()
            turn = session.swap(m.a, m.b)
        }
        assertTrue(turn.treatBonusMoves > 10)
        animator.enqueue(turn.events)

        var frames = 0
        while (!animator.isPlayingSkippable && frames < 1_000) {
            animator.advance(16f)
            frames++
        }
        assertTrue(animator.isPlayingSkippable, "bonus should start")
        animator.skip()
        assertTrue(animator.isIdle)
        val board = session.board()
        for ((id, v) in animator.tiles) assertEquals(board[Pos(v.row.roundToInt(), v.col.roundToInt())]!!.id, id)
    }

    @Test
    fun `frame clock plays phases over time and finishes once`() {
        val engine = Match3Engine.create(7, 7, EngineConfig(TileColor.entries), 9)
        val animator = BoardAnimator().apply { reset(engine.boardCopy()) }
        val move = engine.findValidMoves().first()
        animator.enqueue(engine.trySwap(move.a, move.b).events)

        var frames = 0
        while (!animator.isIdle && frames < 10_000) {
            animator.advance(16f)
            frames++
        }
        assertTrue(frames in 20..400, "took $frames frames")
        assertTrue(animator.consumeFinished())
        assertTrue(!animator.consumeFinished())
    }
}
