package com.adityamathur.treattown.feature.game.feel

import com.adityamathur.treattown.core.match3.Board
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.ClearedTile
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.core.match3.Tile
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.anim.BoardAnimator
import com.adityamathur.treattown.feature.game.tutorial.TutorialStep
import com.adityamathur.treattown.feature.game.tutorial.Tutorials
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FeelAndTutorialTest {

    private fun created(special: SpecialType, color: TileColor? = TileColor.CUPCAKE) =
        BoardEvent.SpecialCreated(Pos(0, 0), Tile(1, if (special == SpecialType.RAINBOW) null else color, special), 1)

    @Test
    fun matchPitchRisesWithCascadeDepthAndIsCapped() {
        assertEquals(1f, FeelCues.matchRate(1))
        assertTrue(FeelCues.matchRate(3) > FeelCues.matchRate(2))
        assertEquals(2f, FeelCues.matchRate(40))
        val deep = FeelCues.cue(BoardEvent.Match(listOf(Pos(0, 0)), TileColor.DONUT, depth = 3))!!
        assertEquals(Sfx.MATCH, deep.sfx)
        assertEquals(Haptic.LIGHT, deep.haptic)
        assertNull(FeelCues.cue(BoardEvent.Match(listOf(Pos(0, 0)), TileColor.DONUT, depth = 1))!!.haptic)
    }

    @Test
    fun invalidSwapRejectsAndBombsHitHard() {
        assertEquals(Haptic.REJECT, FeelCues.cue(BoardEvent.InvalidSwapBounce(Pos(0, 0), Pos(0, 1)))!!.haptic)
        assertEquals(Sfx.SPECIAL, FeelCues.cue(created(SpecialType.BOMB))!!.sfx)
        assertNull(FeelCues.cue(BoardEvent.Fall(emptyList())))
    }

    @Test
    fun swapStepOnlyOnLevelOneAndOnlyOnce() {
        assertEquals(TutorialStep.SWAP, Tutorials.atLevelStart(1, emptySet(), movesUsed = 0, testMode = false))
        assertNull(Tutorials.atLevelStart(1, setOf("swap"), 0, false))
        assertNull(Tutorials.atLevelStart(1, emptySet(), movesUsed = 2, testMode = false))
        assertNull(Tutorials.atLevelStart(1, emptySet(), 0, testMode = true))
        assertNull(Tutorials.atLevelStart(2, setOf("swap"), 0, false))
        assertEquals(TutorialStep.BOOSTERS, Tutorials.atLevelStart(Tutorials.BOOSTER_LEVEL, setOf("swap"), 0, false))
    }

    @Test
    fun afterTheSwapComesGoalsThenEachNewSpecialOnce() {
        val events = listOf(created(SpecialType.ROCKET_H), created(SpecialType.ROCKET_V), created(SpecialType.KITE))
        assertEquals(
            listOf(TutorialStep.GOALS, TutorialStep.ROCKET, TutorialStep.KITE),
            Tutorials.afterTurn(events, emptySet(), TutorialStep.SWAP),
        )
        assertEquals(listOf(TutorialStep.KITE), Tutorials.afterTurn(events, setOf("goals", "rocket"), null))
        assertTrue(Tutorials.afterTurn(listOf(BoardEvent.Swap(Pos(0, 0), Pos(0, 1))), emptySet(), null).isEmpty())
    }

    @Test
    fun clearsThrowParticlesUnlessMotionIsReduced() {
        fun play(reduced: Boolean): Int {
            val board = Board(1, 3)
            val tiles = (0 until 3).map { Tile(it + 1, TileColor.COOKIE) }
            tiles.forEachIndexed { c, t -> board[Pos(0, c)] = t }
            val a = BoardAnimator().apply { reducedMotion = reduced }
            a.reset(board)
            a.enqueue(listOf(BoardEvent.TilesCleared(tiles.mapIndexed { c, t -> ClearedTile(Pos(0, c), t) }, 1)))
            a.advance(16f)
            return a.particles.size
        }
        assertTrue(play(reduced = false) > 0)
        assertEquals(0, play(reduced = true))
    }

    @Test
    fun comboShakeDecaysAndIsOffWithReducedMotion() {
        fun shakeAfterCombo(reduced: Boolean): BoardAnimator {
            val a = BoardAnimator().apply { reducedMotion = reduced }
            a.reset(Board(3, 3))
            a.enqueue(
                listOf(
                    BoardEvent.SpecialActivated(
                        pos = Pos(1, 1), type = SpecialType.BOMB, affected = listOf(Pos(0, 0)),
                        tileId = 5, depth = 1, comboWith = SpecialType.ROCKET_H,
                    ),
                ),
            )
            a.advance(16f)
            return a
        }
        val shaking = shakeAfterCombo(false)
        assertTrue(shaking.hasActiveEffects)
        assertTrue(shaking.shakeX != 0f || shaking.shakeY != 0f)
        repeat(60) { shaking.advance(16f) }
        assertEquals(0f, shaking.shakeX)
        val calm = shakeAfterCombo(true)
        assertEquals(0f, calm.shakeX)
        assertEquals(0f, calm.shakeY)
    }
}
