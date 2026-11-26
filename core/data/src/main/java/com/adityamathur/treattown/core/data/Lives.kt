package com.adityamathur.treattown.core.data

import kotlinx.serialization.Serializable

/** Time sources, injectable so the lives rules can be tested. */
interface GameClock {
    /** Wall-clock time; the user can change it. */
    fun wallMs(): Long

    /** Time since boot; cannot be changed, resets on reboot. */
    fun elapsedMs(): Long

    /** Changes on every reboot (Settings.Global.BOOT_COUNT). */
    fun bootCount(): Int

    /** Offset of local time from UTC right now (daily gift and quest days are local). */
    fun tzOffsetMs(): Long = java.util.TimeZone.getDefault().getOffset(wallMs()).toLong()

    fun today(): Long = Calendar.epochDay(wallMs(), tzOffsetMs())
}

/**
 * Stored lives. [stored] lives were available at the anchor; one more regenerates every
 * [Lives.REGEN_MS] after it. The anchor is kept twice: as wall time (survives reboots) and
 * as time-since-boot (immune to clock changes while the phone stays on).
 */
@Serializable
data class LivesState(
    val stored: Int = Lives.MAX,
    val anchorWallMs: Long = 0,
    val anchorElapsedMs: Long = 0,
    val anchorBoot: Int = -1,
    val unlimitedFromWallMs: Long = 0,
    val unlimitedUntilWallMs: Long = 0,
)

data class LivesStatus(
    val lives: Int,
    /** Time until the next life, or null when full. */
    val msToNext: Long?,
    /** Time left on unlimited lives, or null when not active. */
    val unlimitedMsLeft: Long?,
) {
    val canPlay: Boolean get() = lives > 0 || unlimitedMsLeft != null
}

/**
 * Lives rules: max 5, one back every 30 minutes.
 *
 * Clock safety:
 * - Same boot: elapsed time comes from the monotonic boot clock, so moving the wall
 *   clock forward or back changes nothing.
 * - After a reboot: wall time is used. If the clock went backwards, the timer restarts
 *   from now (no free lives, and no timer stuck in the future).
 */
object Lives {
    const val MAX = 5
    const val REGEN_MS = 30 * 60_000L

    fun status(s: LivesState, clock: GameClock): LivesStatus {
        val unlimited = unlimitedLeft(s, clock)
        if (s.stored >= MAX) return LivesStatus(s.stored, null, unlimited)
        val elapsed = elapsedSinceAnchor(s, clock)
        val lives = (s.stored + elapsed / REGEN_MS).coerceAtMost(MAX.toLong()).toInt()
        val next = if (lives >= MAX) null else REGEN_MS - elapsed % REGEN_MS
        return LivesStatus(lives, next, unlimited)
    }

    /** Folds regenerated lives into [LivesState.stored], keeping progress towards the next one. */
    fun normalize(s: LivesState, clock: GameClock): LivesState {
        if (s.stored >= MAX) return s
        val elapsed = elapsedSinceAnchor(s, clock)
        val gained = (elapsed / REGEN_MS).toInt()
        val lives = (s.stored + gained).coerceAtMost(MAX)
        return if (lives >= MAX) {
            anchorNow(s.copy(stored = MAX), clock)
        } else {
            // Move the anchor forward by the whole periods used up.
            val keep = elapsed - gained * REGEN_MS
            anchorNow(s.copy(stored = lives), clock, backdateMs = keep)
        }
    }

    /** Uses a life to start a level. Returns null if none is available. */
    fun consume(s: LivesState, clock: GameClock): LivesState? {
        if (unlimitedLeft(s, clock) != null) return s
        val n = normalize(s, clock)
        if (n.stored <= 0) return null
        // Starting from full: the regen timer starts now.
        return if (n.stored >= MAX) anchorNow(n.copy(stored = MAX - 1), clock) else n.copy(stored = n.stored - 1)
    }

    fun add(s: LivesState, count: Int, clock: GameClock): LivesState {
        val n = normalize(s, clock)
        val lives = (n.stored + count).coerceAtMost(MAX)
        return if (lives >= MAX) anchorNow(n.copy(stored = MAX), clock) else n.copy(stored = lives)
    }

    fun grantUnlimited(s: LivesState, durationMs: Long, clock: GameClock): LivesState {
        val now = clock.wallMs()
        val left = unlimitedLeft(s, clock) ?: 0
        return s.copy(unlimitedFromWallMs = now, unlimitedUntilWallMs = now + left + durationMs)
    }

    private fun unlimitedLeft(s: LivesState, clock: GameClock): Long? {
        val now = clock.wallMs()
        // A clock set back before the grant does not extend it.
        if (now < s.unlimitedFromWallMs || now >= s.unlimitedUntilWallMs) return null
        return s.unlimitedUntilWallMs - now
    }

    private fun elapsedSinceAnchor(s: LivesState, clock: GameClock): Long {
        if (s.anchorBoot == clock.bootCount() && clock.elapsedMs() >= s.anchorElapsedMs) {
            return clock.elapsedMs() - s.anchorElapsedMs
        }
        return (clock.wallMs() - s.anchorWallMs).coerceAtLeast(0)
    }

    private fun anchorNow(s: LivesState, clock: GameClock, backdateMs: Long = 0) = s.copy(
        anchorWallMs = clock.wallMs() - backdateMs,
        anchorElapsedMs = clock.elapsedMs() - backdateMs,
        anchorBoot = clock.bootCount(),
    )
}
