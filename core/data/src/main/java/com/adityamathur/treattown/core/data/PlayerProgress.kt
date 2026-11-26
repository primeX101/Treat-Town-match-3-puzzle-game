package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.ObstacleType
import kotlinx.serialization.Serializable

/** Everything about the player that must survive restarts. Stored as JSON in DataStore. */
@Serializable
data class PlayerProgress(
    val schema: Int = 1,
    /** Highest level the player may start. */
    val highestUnlocked: Int = 1,
    /** Best stars per level id. */
    val stars: Map<Int, Int> = emptyMap(),
    val coins: Int = Economy.STARTING_COINS,
    val lives: LivesState = LivesState(),
    /** Attempts per level id (analytics `attempt` and the fail-rate overlay). */
    val attempts: Map<Int, Int> = emptyMap(),
    /** Fails in a row on the current level (drives assistance in M6). */
    val consecutiveFails: Map<Int, Int> = emptyMap(),
    val wins: Map<Int, Int> = emptyMap(),
    /** Obstacle tutorial cards already shown. */
    val seenIntros: Set<ObstacleType> = emptySet(),
) {
    val totalStars: Int get() = stars.values.sum()
}

object Economy {
    const val STARTING_COINS = 300
    const val EXTRA_MOVES = 5
    const val EXTRA_MOVES_COST = 100
    const val REFILL_LIVES_COST = 120

    /** Coins for a win: base + per star + per Treat Bonus rocket. */
    fun winCoins(stars: Int, treatBonusMoves: Int): Int = 20 + 10 * (stars - 1) + 2 * treatBonusMoves
}
