package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.TileColor
import kotlinx.serialization.Serializable

/** How a level is played. Only [LEVEL] uses lives, win streaks and the level map. */
enum class GameMode { LEVEL, DAILY, RUSH }

// ---------------------------------------------------------------- daily challenge

/**
 * One special board a day: a tuned level from the player's range with a fixed seed, so every
 * attempt that day is the same puzzle. No lives needed. The first win of the day pays coins,
 * more for each day in a row.
 */
object DailyChallenge {
    const val UNLOCK_LEVEL = 8
    const val EXTRA_MOVES = 3
    const val BASE_COINS = 80
    const val COINS_PER_STREAK_DAY = 20
    const val MAX_STREAK_BONUS_DAYS = 6

    fun unlocked(p: PlayerProgress): Boolean = p.highestUnlocked >= UNLOCK_LEVEL

    /** Picks today's level among the ones this player can handle. Stored for the whole day. */
    fun pickLevel(day: Long, highestUnlocked: Int, levelCount: Int): Int {
        val first = 6
        val last = highestUnlocked.coerceIn(12, levelCount.coerceAtLeast(12))
        // A small integer hash: neighbouring days land far apart.
        val h = (day * 2_654_435_761L + 0x9E3779B9L).ushr(7) and 0x7FFFFFFF
        return first + (h % (last - first + 1)).toInt()
    }

    fun rollover(p: PlayerProgress, day: Long, levelCount: Int): PlayerProgress =
        if (p.dailyDay == day && p.dailyLevel > 0) p else p.copy(dailyDay = day, dailyLevel = pickLevel(day, p.highestUnlocked, levelCount))

    fun spec(base: LevelSpec, day: Long): LevelSpec = base.copy(seed = day, moves = base.moves + EXTRA_MOVES, intro = null)

    fun doneToday(p: PlayerProgress, day: Long): Boolean = p.dailyWonDay == day

    /** Days in a row, counting only an unbroken run up to yesterday or today. */
    fun streak(p: PlayerProgress, day: Long): Int = if (p.dailyWonDay >= day - 1) p.dailyStreak else 0

    fun coinsFor(streakAfterWin: Int): Int =
        BASE_COINS + COINS_PER_STREAK_DAY * (streakAfterWin - 1).coerceIn(0, MAX_STREAK_BONUS_DAYS)

    /** Null when today's challenge was already won (it can be replayed, without a reward). */
    fun win(p: PlayerProgress, day: Long): Pair<PlayerProgress, Int>? {
        if (p.dailyWonDay >= day) return null
        val streak = streak(p, day) + 1
        val coins = coinsFor(streak)
        return p.copy(coins = p.coins + coins, dailyWonDay = day, dailyStreak = streak, stats = p.stats.copy(dailyWins = p.stats.dailyWins + 1)) to coins
    }
}

// ---------------------------------------------------------------- time rush

/** 60 seconds, no move limit: score as much as possible. Specials and long cascades add time. */
object TimeRush {
    const val UNLOCK_LEVEL = 5
    const val START_MS = 60_000L
    const val MAX_MS = 60_000L
    const val SPECIAL_BONUS_MS = 1_500L
    const val CASCADE_BONUS_MS = 1_000L
    const val CASCADE_BONUS_DEPTH = 3
    const val PAID_RUNS_PER_DAY = 3
    const val POINTS_PER_COIN = 200
    const val MAX_COINS = 80

    fun unlocked(p: PlayerProgress): Boolean = p.highestUnlocked >= UNLOCK_LEVEL

    val spec = LevelSpec(
        id = 0, rows = 8, cols = 8,
        colors = listOf(TileColor.CUPCAKE, TileColor.DONUT, TileColor.MACARON, TileColor.CHERRY, TileColor.MUFFIN),
        moves = 100_000,
        goals = listOf(GoalSpec.Score(10_000_000)),
        starScores = listOf(4_000, 9_000, 16_000),
    )

    /** Extra time a move earns. */
    fun bonusMs(specialsCreated: Int, cascadeDepth: Int): Long =
        specialsCreated * SPECIAL_BONUS_MS + if (cascadeDepth >= CASCADE_BONUS_DEPTH) CASCADE_BONUS_MS else 0L

    fun addTime(leftMs: Long, bonusMs: Long): Long = (leftMs + bonusMs).coerceAtMost(maxOf(MAX_MS, leftMs))

    fun paidRunsLeft(p: PlayerProgress, day: Long): Int =
        (PAID_RUNS_PER_DAY - if (p.rushDay == day) p.rushRuns else 0).coerceAtLeast(0)

    /** Coins for the first runs of the day; every run can set a new best score. */
    fun finish(p: PlayerProgress, score: Int, day: Long): RushResult {
        val paid = paidRunsLeft(p, day) > 0
        val coins = if (paid) (score / POINTS_PER_COIN).coerceIn(0, MAX_COINS) else 0
        val best = p.stats.bestRush
        val next = p.copy(
            coins = p.coins + coins,
            rushDay = day,
            rushRuns = (if (p.rushDay == day) p.rushRuns else 0) + 1,
            stats = p.stats.copy(bestRush = maxOf(best, score)),
        )
        return RushResult(next, coins, newBest = score > best, best = maxOf(best, score))
    }
}

data class RushResult(val progress: PlayerProgress, val coins: Int, val newBest: Boolean, val best: Int)

// ---------------------------------------------------------------- trophies

/** Counters that only ever go up. They feed the trophies. */
@Serializable
data class LifetimeStats(
    val desserts: Long = 0,
    val specials: Int = 0,
    val combos: Int = 0,
    val obstacles: Int = 0,
    val dailyWins: Int = 0,
    val bestRush: Int = 0,
) {
    operator fun plus(q: QuestStats) = copy(
        desserts = desserts + q.dessertsCleared,
        specials = specials + q.rocketsUsed + q.bombsUsed + q.rainbowsMade,
        combos = combos + q.combos,
        obstacles = obstacles + q.obstaclesBroken,
    )
}

/** Each trophy has three tiers: bronze, silver, gold. */
enum class Trophy(val targets: List<Long>, val value: (PlayerProgress) -> Long) {
    EXPLORER(listOf(10, 40, 120), { (it.highestUnlocked - 1).toLong() }),
    STAR_COLLECTOR(listOf(25, 100, 300), { it.totalStars.toLong() }),
    SWEET_TOOTH(listOf(1_000, 10_000, 50_000), { it.stats.desserts }),
    FIREWORKS(listOf(50, 400, 2_000), { it.stats.specials.toLong() }),
    COMBO_CHEF(listOf(5, 50, 250), { it.stats.combos.toLong() }),
    CLEANER(listOf(50, 500, 3_000), { it.stats.obstacles.toLong() }),
    TOWN_BUILDER(listOf(4, 12, 24), { it.completedTasks.size.toLong() }),
    DAILY_HERO(listOf(3, 14, 60), { it.stats.dailyWins.toLong() }),
    SPEEDSTER(listOf(5_000, 12_000, 25_000), { it.stats.bestRush.toLong() }),
}

object Trophies {
    val coins = listOf(50, 150, 400)

    fun reached(p: PlayerProgress, t: Trophy): Int = t.targets.count { t.value(p) >= it }

    fun claimed(p: PlayerProgress, t: Trophy): Int = p.trophiesClaimed[t] ?: 0

    fun claimable(p: PlayerProgress): Int = Trophy.entries.count { reached(p, it) > claimed(p, it) }

    /** Collects the next earned tier. Null if there is nothing to collect. */
    fun claim(p: PlayerProgress, t: Trophy): Pair<PlayerProgress, Int>? {
        val tier = claimed(p, t)
        if (tier >= reached(p, t)) return null
        return p.copy(coins = p.coins + coins[tier], trophiesClaimed = p.trophiesClaimed + (t to tier + 1)) to coins[tier]
    }
}
