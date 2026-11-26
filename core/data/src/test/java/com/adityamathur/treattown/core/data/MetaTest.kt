package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.TileColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MetaTest {

    /** 2026-11-26 (a Thursday) at 12:00 UTC, in UTC+5:30. */
    private val noonUtc = 1_795_694_400_000L
    private val tz = 19_800_000L

    private class Clock(var wall: Long, val tz: Long) : GameClock {
        override fun wallMs() = wall
        override fun elapsedMs() = 1_000L
        override fun bootCount() = 1
        override fun tzOffsetMs() = tz
    }

    @Test
    fun `calendar days and weeks follow local time`() {
        val day = Calendar.epochDay(noonUtc, tz)
        assertEquals(3, Calendar.dayOfWeek(day), "2026-11-26 is a Thursday")
        assertEquals(Calendar.weekIndex(day), Calendar.weekIndex(day - 3), "Monday is the same week")
        assertNotEquals(Calendar.weekIndex(day), Calendar.weekIndex(day - 4), "Sunday is the week before")
    }

    // ---------------------------------------------------------- daily gift

    @Test
    fun `one daily gift per day, seven-day cycle, missing a day keeps the place`() {
        val clock = Clock(noonUtc, tz)
        var p = PlayerProgress(coins = 0, boosters = emptyMap())
        val today = clock.today()
        val (afterFirst, first) = DailyGift.claim(p, today, clock)!!
        assertEquals(DailyGift.rewards[0], first)
        assertNull(DailyGift.claim(afterFirst, today, clock), "only once a day")
        p = afterFirst
        // Skip two days: the calendar continues from day 2.
        val (afterSecond, second) = DailyGift.claim(p, today + 3, clock)!!
        assertEquals(DailyGift.rewards[1], second)
        assertEquals(2, afterSecond.giftsClaimed)
        assertFalse(DailyGift.canClaim(afterSecond, today + 2), "a clock set back does not unlock another gift")
    }

    @Test
    fun `day seven is the big chest and then the cycle restarts`() {
        val clock = Clock(noonUtc, tz)
        var p = PlayerProgress()
        var day = 100L
        val got = (0 until 8).map { DailyGift.claim(p, day++, clock)!!.also { p = it.first }.second }
        assertTrue(got[6].coins >= 300 && got[6].unlimitedLivesMinutes > 0)
        assertEquals(got[0], got[7])
    }

    // ---------------------------------------------------------- quests

    @Test
    fun `three daily quests, the same for a given day, new ones tomorrow`() {
        val a = Quests.daily(500, playerLevel = 30)
        assertEquals(3, a.size)
        assertEquals(3, a.map { it.type }.toSet().size)
        assertEquals(a, Quests.daily(500, playerLevel = 30))
        assertTrue((0 until 10).any { Quests.daily(500L + 1 + it, 30) != a })
        assertTrue(Quests.daily(500, playerLevel = 5).none { it.type == QuestType.BREAK_OBSTACLES }, "no obstacle quests before crates")
    }

    @Test
    fun `quest progress, claim once, weekly chest after fifteen`() {
        val clock = Clock(noonUtc, tz)
        val today = 600L
        var p = Quests.rollover(PlayerProgress(highestUnlocked = 30), today)
        val big = QuestStats(10, 10, 10, 10, 10, 10, 500, 50, 10, 10)
        p = Quests.record(p, big, today)
        assertTrue(p.quests.all { it.done })
        val coins = p.coins
        p = Quests.claim(p, 0, today)!!
        assertEquals(coins + Quests.COINS_PER_QUEST, p.coins)
        assertNull(Quests.claim(p, 0, today), "claimed already")
        assertNull(Quests.claimWeekly(p, today, clock), "needs 15")
        p = p.copy(weeklyDone = Quests.WEEKLY_GOAL)
        p = Quests.claimWeekly(p, today, clock)!!
        assertTrue(p.weeklyClaimed)
        assertNull(Quests.claimWeekly(p, today, clock))
        // Next week starts over.
        val nextWeek = Quests.rollover(p, today + 7)
        assertEquals(0, nextWeek.weeklyDone)
        assertFalse(nextWeek.weeklyClaimed)
    }

    // ---------------------------------------------------------- piggy

    @Test
    fun `piggy bank fills on wins up to its capacity`() {
        var p = PlayerProgress()
        p = Piggy.onWin(p, 3)
        assertEquals(25, p.piggyCoins)
        repeat(500) { p = Piggy.onWin(p, 3) }
        assertEquals(Piggy.CAPACITY, p.piggyCoins)
    }

    // ---------------------------------------------------------- events

    private val christmas = EventConfig("xmas", EventTheme.CHRISTMAS, startMs = 1_797_206_400_000L, endMs = 1_798_761_600_000L, featuredLevels = listOf(5))
    private val weekend = EventConfig("weekend", EventTheme.WEEKEND_RUSH, recurring = "WEEKEND")

    @Test
    fun `fixed events win over the weekend rush, which runs Friday 18h to Monday`() {
        val configs = listOf(christmas, weekend)
        assertNull(Events.active(configs, noonUtc, tz), "Thursday: nothing")
        val friday = Calendar.epochDay(noonUtc, tz) + 1
        assertNull(Events.active(configs, Calendar.localTimeMs(friday, 17, tz), tz))
        val rush = Events.active(configs, Calendar.localTimeMs(friday, 19, tz), tz)!!
        assertEquals(EventTheme.WEEKEND_RUSH, rush.config.theme)
        assertEquals(Calendar.localTimeMs(friday + 3, 0, tz), rush.endMs)
        assertNotNull(Events.active(configs, Calendar.localTimeMs(friday + 2, 23, tz), tz))
        assertNull(Events.active(configs, Calendar.localTimeMs(friday + 3, 1, tz), tz), "Monday: over")
        assertEquals(EventTheme.CHRISTMAS, Events.active(configs, christmas.startMs + 1000, tz)!!.config.theme)
    }

    @Test
    fun `tokens per win, featured levels double, tiers claim once, new event resets`() {
        val clock = Clock(noonUtc, tz)
        val event = Events.active(listOf(christmas), christmas.startMs + 1, tz)!!
        var p = PlayerProgress(coins = 0)
        p = Events.onWin(p, event, levelId = 1, stars = 2)
        assertEquals(20, p.eventTokens)
        p = Events.onWin(p, event, levelId = 5, stars = 2)
        assertEquals(60, p.eventTokens)
        p = Events.claimTier(p, event, 0, clock)!!
        assertEquals(Events.tiers[0].reward.coins, p.coins)
        assertNull(Events.claimTier(p, event, 0, clock), "once")
        assertNull(Events.claimTier(p, event, 1, clock), "not enough tokens")
        val other = Events.forced(EventTheme.EASTER, noonUtc)
        assertEquals(0, Events.sync(p, other).eventTokens)
    }

    @Test
    fun `events json parses and bad json is ignored`() {
        val json = """[{"id":"x","theme":"DIWALI","startMs":1,"endMs":2},{"id":"w","theme":"WEEKEND_RUSH","recurring":"WEEKEND","extra":true}]"""
        assertEquals(2, Events.parse(json).size)
        assertTrue(Events.parse("not json").isEmpty())
        assertTrue(Events.parse(null).isEmpty())
    }

    // ---------------------------------------------------------- assistance

    @Test
    fun `assistance leans spawns to goal colours after repeated fails`() {
        val level = LevelSpec(
            id = 1, rows = 7, cols = 7, colors = TileColor.entries.take(4), moves = 20,
            goals = listOf(GoalSpec.Collect(TileColor.DONUT, 20)), starScores = listOf(1, 2, 3),
        )
        assertEquals(level, Assistance.apply(level, consecutiveFails = 2, enabled = true, threshold = 3, weight = 2))
        assertEquals(level, Assistance.apply(level, consecutiveFails = 5, enabled = false, threshold = 3, weight = 2))
        val helped = Assistance.apply(level, consecutiveFails = 3, enabled = true, threshold = 3, weight = 2)
        assertEquals(2, helped.spawnWeights[TileColor.DONUT])
        assertEquals(1, helped.spawnWeights[TileColor.CUPCAKE])
    }

    // ---------------------------------------------------------- reminders

    @Test
    fun `reminders pick the earliest, skip quiet hours, and stay one a day`() {
        val now = Calendar.localTimeMs(Calendar.epochDay(noonUtc, tz), 12, tz)
        val today = Calendar.epochDay(now, tz)
        val lives = LivesStatus(lives = 3, msToNext = 10 * 60_000L, unlimitedMsLeft = null)
        var p = PlayerProgress(giftLastDay = today)
        val r = Reminders.next(p, now, tz, lives, null)!!
        // Lives full in 10 + 30 min at 12:40, before tomorrow's gift.
        assertEquals(ReminderType.LIVES_FULL, r.type)
        assertEquals(now + 40 * 60_000L, r.atMs)

        // Already notified today: pushed to tomorrow 10:00.
        p = p.copy(lastNotificationDay = today)
        val tomorrow = Reminders.next(p, now, tz, lives, null)!!
        assertEquals(Calendar.localTimeMs(today + 1, 10, tz), tomorrow.atMs)
        assertFalse(Reminders.mayPost(p, now, tz))

        // Lives full at 23:30 would land in quiet hours: moved to 09:00.
        val late = Calendar.localTimeMs(today, 22, tz) + 50 * 60_000L
        val quiet = Reminders.next(PlayerProgress(giftLastDay = today + 5), late - 40 * 60_000L, tz, lives, null)!!
        assertEquals(Calendar.localTimeMs(today + 1, 9, tz), quiet.atMs)

        // Turned off in settings: nothing.
        assertNull(Reminders.next(PlayerProgress(notificationsEnabled = false), now, tz, lives, null))
    }

    @Test
    fun `event ending reminder three hours before the end`() {
        val now = Calendar.localTimeMs(Calendar.epochDay(noonUtc, tz), 12, tz)
        val event = ActiveEvent(weekend, "w", now - 1000, now + 5 * Calendar.HOUR_MS)
        val full = LivesStatus(5, null, null)
        val r = Reminders.next(PlayerProgress(giftLastDay = Calendar.epochDay(now, tz) + 10), now, tz, full, event)!!
        assertEquals(ReminderType.EVENT_ENDING, r.type)
        assertEquals(now + 2 * Calendar.HOUR_MS, r.atMs)
    }
}
