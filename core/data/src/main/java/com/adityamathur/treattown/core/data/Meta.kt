package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.SeededRandom
import com.adityamathur.treattown.core.match3.TileColor
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Local calendar helpers. Days and weeks follow the player's time zone. */
object Calendar {
    const val DAY_MS = 86_400_000L
    const val HOUR_MS = 3_600_000L

    fun epochDay(wallMs: Long, tzOffsetMs: Long): Long = Math.floorDiv(wallMs + tzOffsetMs, DAY_MS)

    /** Weeks start on Monday (epoch day 0 was a Thursday). */
    fun weekIndex(epochDay: Long): Long = Math.floorDiv(epochDay + 3, 7L)

    /** 0 = Monday … 6 = Sunday. */
    fun dayOfWeek(epochDay: Long): Int = Math.floorMod(epochDay + 3, 7L).toInt()

    /** Wall time (UTC ms) of a local [epochDay] at [hour]:00. */
    fun localTimeMs(epochDay: Long, hour: Int, tzOffsetMs: Long): Long = epochDay * DAY_MS + hour * HOUR_MS - tzOffsetMs
}

/** A fixed (never random) bundle of rewards. */
@Serializable
data class Reward(
    val coins: Int = 0,
    val boosters: Map<BoosterType, Int> = emptyMap(),
    val unlimitedLivesMinutes: Int = 0,
)

fun PlayerProgress.grant(reward: Reward, clock: GameClock): PlayerProgress = copy(
    coins = coins + reward.coins,
    boosters = ProgressRules.addBoosters(boosters, reward.boosters),
    lives = if (reward.unlimitedLivesMinutes > 0) Lives.grantUnlimited(lives, reward.unlimitedLivesMinutes * 60_000L, clock) else lives,
)

// ------------------------------------------------------------------ daily gift

/** 7-day login calendar. Missing a day does not reset it; day 7 is the big chest. */
object DailyGift {
    val rewards: List<Reward> = listOf(
        Reward(coins = 50),
        Reward(boosters = mapOf(BoosterType.HAMMER to 1)),
        Reward(coins = 100),
        Reward(boosters = mapOf(BoosterType.ROCKET to 1, BoosterType.BOMB to 1)),
        Reward(coins = 150),
        Reward(boosters = mapOf(BoosterType.SHUFFLE to 1, BoosterType.HAND_SWAP to 1)),
        Reward(coins = 300, boosters = mapOf(BoosterType.RAINBOW to 1), unlimitedLivesMinutes = 60),
    )

    /** Which day (0..6) of the calendar the next gift is. */
    fun nextIndex(p: PlayerProgress): Int = p.giftsClaimed % 7

    /** One gift per local day. A clock set back to an earlier day does not unlock another. */
    fun canClaim(p: PlayerProgress, today: Long): Boolean = today > p.giftLastDay

    fun claim(p: PlayerProgress, today: Long, clock: GameClock): Pair<PlayerProgress, Reward>? {
        if (!canClaim(p, today)) return null
        val reward = rewards[nextIndex(p)]
        return p.grant(reward, clock).copy(giftsClaimed = p.giftsClaimed + 1, giftLastDay = today) to reward
    }

    /** A rewarded ad doubles today's gift, once, on the day it was claimed. */
    fun canDouble(p: PlayerProgress, today: Long): Boolean = p.giftsClaimed > 0 && p.giftLastDay == today && p.giftDoubledDay != today

    fun double(p: PlayerProgress, today: Long, clock: GameClock): Pair<PlayerProgress, Reward>? {
        if (!canDouble(p, today)) return null
        val reward = rewards[(p.giftsClaimed - 1) % 7]
        return p.grant(reward, clock).copy(giftDoubledDay = today) to reward
    }
}

// ------------------------------------------------------------------ quests

/** What happened in play, added to quest progress. */
data class QuestStats(
    val levelsPlayed: Int = 0,
    val levelsWon: Int = 0,
    val threeStarWins: Int = 0,
    val rocketsUsed: Int = 0,
    val bombsUsed: Int = 0,
    val rainbowsMade: Int = 0,
    val dessertsCleared: Int = 0,
    val obstaclesBroken: Int = 0,
    val boostersUsed: Int = 0,
    val combos: Int = 0,
) {
    operator fun plus(o: QuestStats) = QuestStats(
        levelsPlayed + o.levelsPlayed, levelsWon + o.levelsWon, threeStarWins + o.threeStarWins,
        rocketsUsed + o.rocketsUsed, bombsUsed + o.bombsUsed, rainbowsMade + o.rainbowsMade,
        dessertsCleared + o.dessertsCleared, obstaclesBroken + o.obstaclesBroken, boostersUsed + o.boostersUsed,
        combos + o.combos,
    )
}

enum class QuestType(val baseTarget: Int, val amount: (QuestStats) -> Int) {
    WIN_LEVELS(3, { it.levelsWon }),
    PLAY_LEVELS(5, { it.levelsPlayed }),
    USE_ROCKETS(5, { it.rocketsUsed }),
    USE_BOMBS(4, { it.bombsUsed }),
    MAKE_RAINBOWS(2, { it.rainbowsMade }),
    CLEAR_DESSERTS(150, { it.dessertsCleared }),
    BREAK_OBSTACLES(20, { it.obstaclesBroken }),
    USE_BOOSTERS(2, { it.boostersUsed }),
    EARN_THREE_STARS(2, { it.threeStarWins }),
    MAKE_COMBOS(2, { it.combos }),
}

@Serializable
data class QuestState(val type: QuestType, val target: Int, val progress: Int = 0, val claimed: Boolean = false) {
    val done: Boolean get() = progress >= target
}

/** 3 daily quests (same for everyone on a given day) and a weekly chest for finishing 15. */
object Quests {
    const val DAILY_COUNT = 3
    const val COINS_PER_QUEST = 50
    const val WEEKLY_GOAL = 15
    val weeklyChest = Reward(coins = 400, boosters = mapOf(BoosterType.HAMMER to 1, BoosterType.RAINBOW to 1, BoosterType.BOMB to 1))

    fun daily(epochDay: Long, playerLevel: Int): List<QuestState> {
        val pool = QuestType.entries.toMutableList()
        // Obstacles only once the player has met crates.
        if (playerLevel < 17) pool.remove(QuestType.BREAK_OBSTACLES)
        SeededRandom(epochDay * 7919 + 17).shuffle(pool)
        val scale = if (playerLevel >= 40) 1.5 else 1.0
        return pool.take(DAILY_COUNT).map { QuestState(it, (it.baseTarget * scale).toInt().coerceAtLeast(1)) }
    }

    /** New day: new quests. New week: weekly progress starts again. */
    fun rollover(p: PlayerProgress, today: Long): PlayerProgress {
        var next = p
        val week = Calendar.weekIndex(today)
        if (p.questWeek != week) next = next.copy(questWeek = week, weeklyDone = 0, weeklyClaimed = false)
        if (p.questDay != today) next = next.copy(questDay = today, quests = daily(today, p.highestUnlocked))
        return next
    }

    fun record(p: PlayerProgress, stats: QuestStats, today: Long): PlayerProgress {
        val rolled = rollover(p, today)
        return rolled.copy(quests = rolled.quests.map { q -> q.copy(progress = (q.progress + q.type.amount(stats)).coerceAtMost(q.target)) })
    }

    fun claim(p: PlayerProgress, index: Int, today: Long): PlayerProgress? {
        val rolled = rollover(p, today)
        val q = rolled.quests.getOrNull(index) ?: return null
        if (!q.done || q.claimed) return null
        return rolled.copy(
            quests = rolled.quests.mapIndexed { i, s -> if (i == index) s.copy(claimed = true) else s },
            coins = rolled.coins + COINS_PER_QUEST,
            weeklyDone = rolled.weeklyDone + 1,
        )
    }

    fun claimWeekly(p: PlayerProgress, today: Long, clock: GameClock): PlayerProgress? {
        val rolled = rollover(p, today)
        if (rolled.weeklyDone < WEEKLY_GOAL || rolled.weeklyClaimed) return null
        return rolled.grant(weeklyChest, clock).copy(weeklyClaimed = true)
    }
}

// ------------------------------------------------------------------ piggy bank

/** Coins pile up on every win; breaking the piggy bank is an in-app purchase (M8). */
object Piggy {
    const val CAPACITY = 2_500

    fun coinsForWin(stars: Int) = 10 + 5 * stars

    fun onWin(p: PlayerProgress, stars: Int): PlayerProgress =
        p.copy(piggyCoins = (p.piggyCoins + coinsForWin(stars)).coerceAtMost(CAPACITY))

    val isFull: (PlayerProgress) -> Boolean = { it.piggyCoins >= CAPACITY }
}

// ------------------------------------------------------------------ live events

enum class EventTheme { HALLOWEEN, CHRISTMAS, VALENTINES, EASTER, SUMMER_FAIR, DIWALI, LUNAR_NEW_YEAR, WEEKEND_RUSH }

/**
 * One event from Remote Config (`events_json`). Fixed events use [startMs]/[endMs] (UTC);
 * `recurring = "WEEKEND"` runs every Friday 18:00 to Monday 00:00 local time.
 */
@Serializable
data class EventConfig(
    val id: String,
    val theme: EventTheme,
    val startMs: Long = 0,
    val endMs: Long = 0,
    val recurring: String? = null,
    /** Levels worth double event tokens. */
    val featuredLevels: List<Int> = emptyList(),
)

data class ActiveEvent(val config: EventConfig, val instanceId: String, val startMs: Long, val endMs: Long)

data class EventTier(val tokens: Int, val reward: Reward)

object Events {
    val tiers: List<EventTier> = listOf(
        EventTier(50, Reward(coins = 100)),
        EventTier(150, Reward(boosters = mapOf(BoosterType.HAMMER to 1, BoosterType.ROCKET to 1))),
        EventTier(300, Reward(coins = 200)),
        EventTier(500, Reward(unlimitedLivesMinutes = 30)),
        EventTier(800, Reward(coins = 400, boosters = mapOf(BoosterType.RAINBOW to 1, BoosterType.BOMB to 1))),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String?): List<EventConfig> =
        text?.let { runCatching { json.decodeFromString<List<EventConfig>>(it) }.getOrNull() }.orEmpty()

    /** The event running now: fixed events first (in list order), then a recurring weekend one. */
    fun active(configs: List<EventConfig>, nowMs: Long, tzOffsetMs: Long): ActiveEvent? {
        configs.firstOrNull { it.recurring == null && nowMs >= it.startMs && nowMs < it.endMs }?.let {
            return ActiveEvent(it, it.id, it.startMs, it.endMs)
        }
        val weekend = configs.firstOrNull { it.recurring == "WEEKEND" } ?: return null
        val today = Calendar.epochDay(nowMs, tzOffsetMs)
        val dow = Calendar.dayOfWeek(today)
        val friday = today - (dow - 4)
        val start = Calendar.localTimeMs(friday, 18, tzOffsetMs)
        val end = Calendar.localTimeMs(friday + 3, 0, tzOffsetMs)
        if (dow !in 4..6 || nowMs < start || nowMs >= end) return null
        return ActiveEvent(weekend, "${weekend.id}_${Calendar.weekIndex(today)}", start, end)
    }

    /** A debug-forced event (DEV menu) running for the next 3 days. */
    fun forced(theme: EventTheme, nowMs: Long): ActiveEvent =
        ActiveEvent(EventConfig("debug_${theme.name.lowercase()}", theme), "debug_${theme.name}", nowMs - Calendar.HOUR_MS, nowMs + 3 * Calendar.DAY_MS)

    fun tokensForWin(event: ActiveEvent, levelId: Int, stars: Int): Int =
        (10 + 5 * stars) * if (levelId in event.config.featuredLevels) 2 else 1

    /** Tokens and claimed tiers belong to one event instance; a new event starts at zero. */
    fun sync(p: PlayerProgress, event: ActiveEvent?): PlayerProgress =
        if (event == null || p.eventInstance == event.instanceId) p
        else p.copy(eventInstance = event.instanceId, eventTokens = 0, eventClaimed = emptySet())

    fun onWin(p: PlayerProgress, event: ActiveEvent?, levelId: Int, stars: Int): PlayerProgress {
        if (event == null) return p
        val synced = sync(p, event)
        return synced.copy(eventTokens = synced.eventTokens + tokensForWin(event, levelId, stars))
    }

    fun claimTier(p: PlayerProgress, event: ActiveEvent?, index: Int, clock: GameClock): PlayerProgress? {
        if (event == null) return null
        val synced = sync(p, event)
        val tier = tiers.getOrNull(index) ?: return null
        if (synced.eventTokens < tier.tokens || index in synced.eventClaimed) return null
        return synced.grant(tier.reward, clock).copy(eventClaimed = synced.eventClaimed + index)
    }
}

// ------------------------------------------------------------------ assistance

/**
 * After repeated fails on the same level, spawns lean a little towards the goal colours.
 * Controlled by Remote Config (`assistance_enabled`, `assistance_fail_threshold`,
 * `assistance_weight`).
 */
object Assistance {
    fun apply(level: LevelSpec, consecutiveFails: Int, enabled: Boolean, threshold: Int, weight: Int): LevelSpec {
        if (!enabled || consecutiveFails < threshold || weight <= 1) return level
        val goalColours = level.goals.filterIsInstance<GoalSpec.Collect>().map { it.color }.toSet()
        if (goalColours.isEmpty()) return level
        val base: (TileColor) -> Int = { level.spawnWeights[it] ?: 1 }
        val weights = level.colors.associateWith { if (it in goalColours) base(it) * weight else base(it) }
        return level.copy(spawnWeights = weights)
    }
}

// ------------------------------------------------------------------ reminders

enum class ReminderType { LIVES_FULL, DAILY_GIFT, EVENT_ENDING }

data class Reminder(val type: ReminderType, val atMs: Long)

/** Local notification planning: at most one a day, never between 22:00 and 09:00. */
object Reminders {
    const val QUIET_START_HOUR = 22
    const val QUIET_END_HOUR = 9

    fun next(p: PlayerProgress, nowMs: Long, tzOffsetMs: Long, lives: LivesStatus, event: ActiveEvent?): Reminder? {
        if (!p.notificationsEnabled) return null
        val today = Calendar.epochDay(nowMs, tzOffsetMs)
        val candidates = mutableListOf<Reminder>()
        if (lives.lives < Lives.MAX && lives.msToNext != null && lives.unlimitedMsLeft == null) {
            candidates += Reminder(ReminderType.LIVES_FULL, nowMs + lives.msToNext + (Lives.MAX - 1 - lives.lives) * Lives.REGEN_MS)
        }
        val giftDay = maxOf(today, p.giftLastDay + 1)
        val giftAt = Calendar.localTimeMs(giftDay, 18, tzOffsetMs).let { if (it <= nowMs) Calendar.localTimeMs(giftDay + 1, 10, tzOffsetMs) else it }
        candidates += Reminder(ReminderType.DAILY_GIFT, giftAt)
        if (event != null && event.endMs - 3 * Calendar.HOUR_MS > nowMs) {
            candidates += Reminder(ReminderType.EVENT_ENDING, event.endMs - 3 * Calendar.HOUR_MS)
        }
        return candidates
            .map { it.copy(atMs = outsideQuietHours(it.atMs, tzOffsetMs)) }
            .map { if (Calendar.epochDay(it.atMs, tzOffsetMs) <= p.lastNotificationDay) it.copy(atMs = Calendar.localTimeMs(p.lastNotificationDay + 1, 10, tzOffsetMs)) else it }
            .minByOrNull { it.atMs }
    }

    /** Whether a reminder due now may be shown (still one a day). */
    fun mayPost(p: PlayerProgress, nowMs: Long, tzOffsetMs: Long): Boolean =
        p.notificationsEnabled && Calendar.epochDay(nowMs, tzOffsetMs) > p.lastNotificationDay

    private fun outsideQuietHours(atMs: Long, tzOffsetMs: Long): Long {
        val day = Calendar.epochDay(atMs, tzOffsetMs)
        val hour = Math.floorMod(atMs + tzOffsetMs, Calendar.DAY_MS) / Calendar.HOUR_MS
        return when {
            hour >= QUIET_START_HOUR -> Calendar.localTimeMs(day + 1, QUIET_END_HOUR, tzOffsetMs)
            hour < QUIET_END_HOUR -> Calendar.localTimeMs(day, QUIET_END_HOUR, tzOffsetMs)
            else -> atMs
        }
    }
}
