package com.adityamathur.treattown.feature.game.anim

import com.adityamathur.treattown.core.data.TimeRush
import com.adityamathur.treattown.core.match3.GameSession
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.SessionStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.roundToInt
import kotlin.random.Random

/** Plays every shipped level with random swaps, taps and boosters, looking for broken boards. */
class AllLevelsStressTest {

    private val levels = File("../../app/src/main/assets/levels").listFiles { f -> f.extension == "json" }!!
        .sortedBy { it.name }.map { LevelSpec.parse(it.readText()) }

    private fun check(s: GameSession, a: BoardAnimator, context: String) {
        val board = s.board()
        val open = board.playablePositions.filter { board.blocker(it) == null }
        val ids = open.map { board[it]?.id }
        assertFalse(null in ids, "hole in the board $context")
        assertEquals(ids.size, ids.toSet().size, "duplicate tile $context")
        assertFalse(open.any { board[it]!!.armed }, "bomb left armed $context")
        assertFalse(open.any { board[it]!!.gift && board.isBottomOfColumn(it) }, "gift stuck on the bottom row $context")
        val shown = a.tiles.mapValues { (_, v) -> Pos(v.row.roundToInt(), v.col.roundToInt()) }
        assertEquals(open.associateBy { board[it]!!.id }, shown, "animation differs from the engine $context")
    }

    private fun play(spec: LevelSpec, seed: Int, turns: Int) {
        val rnd = Random(seed)
        val s = GameSession.start(spec, seed.toLong())
        val a = BoardAnimator().apply { reset(s.board()) }
        var step = 0
        while (step < turns && s.status == SessionStatus.PLAYING) {
            val context = "level ${spec.id} seed $seed step $step"
            val cells = s.board().playablePositions
            val special = cells.filter { p -> s.tileAt(p)?.isSpecial == true }.randomOrNull(rnd)
            val roll = rnd.nextInt(10)
            val turn = when {
                roll == 0 -> s.useHammer(cells.random(rnd))
                roll == 1 -> s.handSwap(cells.random(rnd), cells.random(rnd))
                roll == 2 -> s.shuffleBooster()
                roll <= 4 && special != null -> s.activateSpecial(special)
                else -> {
                    val moves = s.findValidMoves()
                    if (moves.isEmpty()) {
                        val any = cells.firstOrNull { s.tileAt(it)?.isSpecial == true }
                        assertTrue(any != null, "no move and no special: stuck $context")
                        s.activateSpecial(any!!)
                    } else {
                        moves.random(rnd).let { s.swap(it.a, it.b) }
                    }
                }
            }
            a.enqueue(turn.events)
            a.finishAll()
            check(s, a, context)
            step++
        }
    }

    @Test
    fun `every level survives random play with boosters and taps`() {
        assertEquals(120, levels.size)
        for (level in levels) for (seed in 1..3) play(level, seed, turns = 40)
    }

    @Test
    fun `time rush board survives a long run`() {
        for (seed in 1..4) play(TimeRush.spec, seed, turns = 80)
    }
}
