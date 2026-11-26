package com.adityamathur.treattown.feature.game.tutorial

import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.SpecialType

/**
 * Guided steps, each shown once (ids are saved in `PlayerProgress.seenTutorials`; the
 * analytics event `tutorial_step(n)` in M8 uses [number]).
 */
enum class TutorialStep(val id: String, val number: Int) {
    /** Level 1: a hand shows one swap; only that swap is accepted. */
    SWAP("swap", 1),

    /** Right after that first swap: goals and moves. */
    GOALS("goals", 2),

    /** The first time each special is made. */
    ROCKET("rocket", 3),
    BOMB("bomb", 4),
    KITE("kite", 5),
    RAINBOW("rainbow", 6),

    /** First level with the in-game booster bar explained. */
    BOOSTERS("boosters", 7),
    ;

    /** Cards wait for "Got it"; the swap step waits for the swap itself. */
    val isCard: Boolean get() = this != SWAP
}

object Tutorials {
    const val BOOSTER_LEVEL = 3

    fun atLevelStart(levelId: Int, seen: Set<String>, movesUsed: Int, testMode: Boolean): TutorialStep? {
        if (testMode || movesUsed > 0) return null
        return when {
            levelId == 1 && TutorialStep.SWAP.id !in seen -> TutorialStep.SWAP
            levelId >= BOOSTER_LEVEL && TutorialStep.BOOSTERS.id !in seen -> TutorialStep.BOOSTERS
            else -> null
        }
    }

    /** Cards to show, in order, once this turn's animations finish. */
    fun afterTurn(events: List<BoardEvent>, seen: Set<String>, active: TutorialStep?): List<TutorialStep> {
        val goals = listOfNotNull(TutorialStep.GOALS.takeIf { active == TutorialStep.SWAP && it.id !in seen })
        val specials = events.asSequence()
            .filterIsInstance<BoardEvent.SpecialCreated>()
            .mapNotNull { it.tile.special?.let(::forSpecial) }
            .filter { it.id !in seen }
            .distinct()
            .toList()
        return goals + specials
    }

    fun forSpecial(type: SpecialType): TutorialStep = when (type) {
        SpecialType.ROCKET_H, SpecialType.ROCKET_V -> TutorialStep.ROCKET
        SpecialType.BOMB -> TutorialStep.BOMB
        SpecialType.KITE -> TutorialStep.KITE
        SpecialType.RAINBOW -> TutorialStep.RAINBOW
    }
}
