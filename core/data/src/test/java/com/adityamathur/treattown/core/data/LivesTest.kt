package com.adityamathur.treattown.core.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LivesTest {

    private class FakeClock(var wall: Long = 1_000_000_000L, var elapsed: Long = 50_000L, var boot: Int = 7) : GameClock {
        override fun wallMs() = wall
        override fun elapsedMs() = elapsed
        override fun bootCount() = boot
        fun advance(ms: Long) {
            wall += ms
            elapsed += ms
        }
    }

    private val minute = 60_000L

    @Test
    fun `starts full and a level uses one life`() {
        val clock = FakeClock()
        val s = Lives.consume(LivesState(), clock)!!
        assertEquals(4, Lives.status(s, clock).lives)
        assertEquals(30 * minute, Lives.status(s, clock).msToNext)
    }

    @Test
    fun `one life comes back every 30 minutes up to five`() {
        val clock = FakeClock()
        var s = LivesState()
        repeat(5) { s = Lives.consume(s, clock)!! }
        assertEquals(0, Lives.status(s, clock).lives)
        assertNull(Lives.consume(s, clock))

        clock.advance(29 * minute)
        assertEquals(0, Lives.status(s, clock).lives)
        assertEquals(1 * minute, Lives.status(s, clock).msToNext)
        clock.advance(1 * minute)
        assertEquals(1, Lives.status(s, clock).lives)
        clock.advance(10 * 30 * minute)
        assertEquals(5, Lives.status(s, clock).lives)
        assertNull(Lives.status(s, clock).msToNext)
    }

    @Test
    fun `progress towards the next life is kept when lives are used`() {
        val clock = FakeClock()
        var s = Lives.consume(Lives.consume(LivesState(), clock)!!, clock)!! // 3 left
        clock.advance(40 * minute) // one back, 10 min towards the next
        s = Lives.consume(s, clock)!!
        val status = Lives.status(s, clock)
        assertEquals(3, status.lives)
        assertEquals(20 * minute, status.msToNext)
    }

    @Test
    fun `moving the wall clock forward without a reboot gives nothing`() {
        val clock = FakeClock()
        var s = LivesState()
        repeat(5) { s = Lives.consume(s, clock)!! }
        clock.wall += 10 * 60 * minute // user sets the clock 10 hours ahead
        assertEquals(0, Lives.status(s, clock).lives)
    }

    @Test
    fun `moving the wall clock back does not lock the timer`() {
        val clock = FakeClock()
        var s = LivesState()
        repeat(5) { s = Lives.consume(s, clock)!! }
        clock.wall -= 5 * 60 * minute
        clock.elapsed += 30 * minute
        assertEquals(1, Lives.status(s, clock).lives) // boot clock still counts
    }

    @Test
    fun `after a reboot wall time is used and a clock set back never goes negative`() {
        val clock = FakeClock()
        var s = LivesState()
        repeat(5) { s = Lives.consume(s, clock)!! }

        // Reboot: boot clock restarts, an hour passed on the wall clock.
        clock.boot++
        clock.elapsed = 5_000
        clock.wall += 60 * minute
        assertEquals(2, Lives.status(s, clock).lives)

        // Reboot with the wall clock set back before the anchor: no lives, no negative timer.
        val clock2 = FakeClock(wall = clock.wall - 24 * 60 * minute, elapsed = 1_000, boot = clock.boot + 1)
        val status = Lives.status(s, clock2)
        assertEquals(0, status.lives)
        assertTrue(status.msToNext!! in 1..30 * minute)
        // Normalising re-anchors at "now", so the timer runs normally from here.
        s = Lives.normalize(s, clock2)
        clock2.advance(30 * minute)
        assertEquals(1, Lives.status(s, clock2).lives)
    }

    @Test
    fun `adding lives caps at five`() {
        val clock = FakeClock()
        val s = Lives.add(Lives.consume(LivesState(), clock)!!, 10, clock)
        assertEquals(5, Lives.status(s, clock).lives)
    }

    @Test
    fun `unlimited lives let you play without using lives`() {
        val clock = FakeClock()
        var s = LivesState()
        repeat(5) { s = Lives.consume(s, clock)!! }
        s = Lives.grantUnlimited(s, 60 * minute, clock)
        val status = Lives.status(s, clock)
        assertTrue(status.canPlay)
        assertNotNull(status.unlimitedMsLeft)
        assertEquals(s, Lives.consume(s, clock))
        clock.advance(61 * minute)
        assertNull(Lives.status(s, clock).unlimitedMsLeft)
    }

    @Test
    fun `setting the clock back does not extend unlimited lives`() {
        val clock = FakeClock()
        val s = Lives.grantUnlimited(LivesState(), 60 * minute, clock)
        clock.wall -= 10 * minute
        assertNull(Lives.status(s, clock).unlimitedMsLeft)
    }

    @Test
    fun `win coins reward stars and treat bonus`() {
        assertEquals(20, Economy.winCoins(stars = 1, treatBonusMoves = 0))
        assertEquals(40 + 20, Economy.winCoins(stars = 3, treatBonusMoves = 10))
    }
}
