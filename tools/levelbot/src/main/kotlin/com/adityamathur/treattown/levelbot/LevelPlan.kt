package com.adityamathur.treattown.levelbot

import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.ObstacleType

/** The progression rules shared by the generator, the tuner and the level tests. */
object LevelPlan {
    const val LEVEL_COUNT = 120

    /** A new obstacle about every 15 levels, each with a tutorial card. */
    val introLevels: Map<ObstacleType, Int> = linkedMapOf(
        ObstacleType.CRATE to 16,
        ObstacleType.FROSTING to 31,
        ObstacleType.CHAIN to 46,
        ObstacleType.GIFT_BOX to 61,
        ObstacleType.COOKIE_JAR to 76,
        ObstacleType.SYRUP to 91,
    )

    /**
     * Sawtooth: SUPER_HARD every 20 levels, HARD every 6 from level 18. When a HARD slot
     * lands on a SUPER_HARD level (60, 120), the HARD moves one level earlier, so HARD
     * levels are always 5–8 apart.
     */
    fun difficulty(level: Int): Difficulty = when {
        level % 20 == 0 -> Difficulty.SUPER_HARD
        level >= 18 && level % 6 == 0 -> Difficulty.HARD
        (level + 1) % 6 == 0 && (level + 1) % 20 == 0 -> Difficulty.HARD
        else -> Difficulty.NORMAL
    }

    fun introAt(level: Int): ObstacleType? = introLevels.entries.firstOrNull { it.value == level }?.key

    fun available(level: Int): List<ObstacleType> = introLevels.filter { it.value <= level }.keys.toList()

    /** Bot win-rate band each level is tuned into. */
    fun targetBand(level: Int, difficulty: Difficulty): ClosedFloatingPointRange<Double> = when {
        level <= 15 -> 0.90..1.0
        introAt(level) != null -> 0.75..0.90 // gentle tutorial levels
        difficulty == Difficulty.SUPER_HARD -> 0.20..0.30
        difficulty == Difficulty.HARD -> 0.30..0.45
        else -> 0.55..0.75
    }
}
