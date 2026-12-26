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
    /** Spendable stars for town restoration: +1 per level win. */
    val townStars: Int = 0,
    /** Restored town tasks, in the order they were done. */
    val completedTasks: List<String> = emptyList(),
    /** Chapters whose reward chest was opened. */
    val claimedChapters: Set<String> = emptySet(),
    /** Story dialogues already shown. */
    val seenStory: Set<String> = emptySet(),
    val winStreak: Int = 0,
    /** A streak lost on [streakAtRiskLevel]; winning that level next time restores it. */
    val streakAtRisk: Int = 0,
    val streakAtRiskLevel: Int = 0,
    val boosters: Map<BoosterType, Int> = Economy.STARTING_BOOSTERS,
    // Daily gift calendar.
    val giftsClaimed: Int = 0,
    val giftLastDay: Long = -1,
    // Daily quests and the weekly chest.
    val questDay: Long = -1,
    val quests: List<QuestState> = emptyList(),
    val questWeek: Long = -1,
    val weeklyDone: Int = 0,
    val weeklyClaimed: Boolean = false,
    // Piggy bank (broken by an in-app purchase in M8).
    val piggyCoins: Int = 0,
    // Live event progress for one event instance.
    val eventInstance: String = "",
    val eventTokens: Int = 0,
    val eventClaimed: Set<Int> = emptySet(),
    // Notifications.
    val notificationsEnabled: Boolean = true,
    val notificationPromptShown: Boolean = false,
    val lastNotificationDay: Long = -1,
    /** DEV menu only: force a live event to test it. */
    val debugEvent: EventTheme? = null,
    val settings: GameSettings = GameSettings(),
    /** Guided tutorial steps already shown (see `Tutorials` in feature:game). */
    val seenTutorials: Set<String> = emptySet(),
    // Purchases (Google Play is the source of truth; these mirror it, see `Purchases`).
    val removeAds: Boolean = false,
    val starterPackOwned: Boolean = false,
    /** Purchase tokens already granted, so a purchase is never granted twice. */
    val grantedPurchases: List<String> = emptyList(),
    /** Last In-App Review prompt (at most once per 30 days). */
    val lastReviewAskMs: Long = 0,
    /** Day the daily gift was doubled by a rewarded ad. */
    val giftDoubledDay: Long = -1,
    // Daily Challenge: today's level, the last day it was won and the run of days.
    val dailyDay: Long = -1,
    val dailyLevel: Int = 0,
    val dailyWonDay: Long = -1,
    val dailyStreak: Int = 0,
    // Time Rush: runs played on [rushDay] (only the first few pay coins).
    val rushDay: Long = -1,
    val rushRuns: Int = 0,
    val stats: LifetimeStats = LifetimeStats(),
    /** Trophy tiers already collected. */
    val trophiesClaimed: Map<Trophy, Int> = emptyMap(),
) {
    val totalStars: Int get() = stars.values.sum()
}

/** Player options from Settings. The language is kept by the system (per-app language). */
@Serializable
data class GameSettings(
    val sound: Boolean = true,
    val music: Boolean = true,
    val haptics: Boolean = true,
    /** Draws a symbol on every dessert as well as its colour and shape. */
    val colorBlind: Boolean = false,
    /** No screen shake, particles or pulsing, and quicker animations. */
    val reducedMotion: Boolean = false,
    val rotation: ScreenRotation = ScreenRotation.AUTO,
)

enum class ScreenRotation { AUTO, PORTRAIT, LANDSCAPE }

object Economy {
    const val STARTING_COINS = 300
    const val EXTRA_MOVES = 5
    const val EXTRA_MOVES_COST = 100
    const val REFILL_LIVES_COST = 120

    /** A few of each booster so new players get to try them. */
    val STARTING_BOOSTERS: Map<BoosterType, Int> = BoosterType.entries.associateWith { 2 }

    /** Coins for a win: base + per star + per Treat Bonus rocket. */
    fun winCoins(stars: Int, treatBonusMoves: Int): Int = 20 + 10 * (stars - 1) + 2 * treatBonusMoves
}
