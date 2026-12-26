package com.adityamathur.treattown.core.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModesTest {
    private val day = 20_000L

    @Test
    fun `the daily level fits the player and stays the same all day`() {
        for (unlocked in listOf(8, 30, 75, 121)) {
            for (d in day..day + 60) assertTrue(DailyChallenge.pickLevel(d, unlocked, 120) in 6..unlocked.coerceIn(12, 120))
        }
        assertTrue((day..day + 9).map { DailyChallenge.pickLevel(it, 100, 120) }.toSet().size >= 7, "levels vary from day to day")
        val first = DailyChallenge.rollover(PlayerProgress(highestUnlocked = 30), day, 120)
        val later = DailyChallenge.rollover(first.copy(highestUnlocked = 90), day, 120)
        assertEquals(first.dailyLevel, later.dailyLevel)
        assertEquals(day + 1, DailyChallenge.rollover(first, day + 1, 120).dailyDay)
    }

    @Test
    fun `the daily reward is paid once and grows with the streak`() {
        val (one, coins1) = DailyChallenge.win(PlayerProgress(coins = 0), day)!!
        assertEquals(80, coins1)
        assertNull(DailyChallenge.win(one, day), "same day")
        assertNull(DailyChallenge.win(one, day - 1), "clock set back")
        val (two, coins2) = DailyChallenge.win(one, day + 1)!!
        assertEquals(100, coins2)
        assertEquals(180, two.coins)
        assertEquals(2, two.stats.dailyWins)
        val (gap, coins3) = DailyChallenge.win(two, day + 5)!!
        assertEquals(80, coins3, "a missed day starts over")
        assertEquals(1, gap.dailyStreak)
        assertEquals(200, DailyChallenge.coinsFor(50), "the bonus is capped")
    }

    @Test
    fun `time rush pays the first runs of the day and always keeps the best score`() {
        var p = PlayerProgress(coins = 0)
        repeat(TimeRush.PAID_RUNS_PER_DAY) { p = TimeRush.finish(p, 4_000, day).also { assertEquals(20, it.coins) }.progress }
        val extra = TimeRush.finish(p, 30_000, day)
        assertEquals(0, extra.coins)
        assertTrue(extra.newBest)
        assertEquals(30_000, extra.progress.stats.bestRush)
        val tomorrow = TimeRush.finish(extra.progress, 100_000, day + 1)
        assertEquals(TimeRush.MAX_COINS, tomorrow.coins)
        assertFalse(TimeRush.finish(tomorrow.progress, 10, day + 1).newBest)
    }

    @Test
    fun `bonus time never passes a full clock`() {
        assertEquals(0L, TimeRush.bonusMs(0, 2))
        assertEquals(4_000L, TimeRush.bonusMs(2, 3))
        assertEquals(34_000L, TimeRush.addTime(30_000L, 4_000L))
        assertEquals(TimeRush.MAX_MS, TimeRush.addTime(59_000L, 4_000L))
    }

    @Test
    fun `trophy tiers are collected one by one`() {
        val p = PlayerProgress(coins = 0, highestUnlocked = 45)
        assertEquals(2, Trophies.reached(p, Trophy.EXPLORER))
        val (bronze, c1) = Trophies.claim(p, Trophy.EXPLORER)!!
        val (silver, c2) = Trophies.claim(bronze, Trophy.EXPLORER)!!
        assertEquals(listOf(50, 150), listOf(c1, c2))
        assertEquals(200, silver.coins)
        assertNull(Trophies.claim(silver, Trophy.EXPLORER))
        assertEquals(0, Trophies.claimable(silver))
        assertTrue(Trophy.entries.all { it.targets.size == Trophies.coins.size && it.targets.zipWithNext().all { (a, b) -> a < b } })
    }

    @Test
    fun `lifetime stats add up`() {
        val s = LifetimeStats() + QuestStats(rocketsUsed = 1, bombsUsed = 2, rainbowsMade = 1, dessertsCleared = 9, obstaclesBroken = 3, combos = 1)
        assertEquals(LifetimeStats(desserts = 9, specials = 4, combos = 1, obstacles = 3), s)
    }
}
