package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.SpecialType

/**
 * Boosters. Pre-level ones put a special on the board at the start; in-game ones are used
 * from the booster bar during play.
 */
enum class BoosterType(val preLevel: Boolean) {
    ROCKET(true), BOMB(true), RAINBOW(true),
    HAMMER(false), HAND_SWAP(false), SHUFFLE(false);

    /** The special a pre-level booster places. */
    val special: SpecialType?
        get() = when (this) {
            ROCKET -> SpecialType.ROCKET_H
            BOMB -> SpecialType.BOMB
            RAINBOW -> SpecialType.RAINBOW
            else -> null
        }
}

/** Story chapters = town districts being restored. Ice Cream Pier and Festival Square come later. */
enum class Chapter { BAKERY_STREET, CHOCOLATE_HARBOR }

/** One restoration task. Texts and scene drawings live in :feature:meta, keyed by [id]. */
data class TownTask(val id: String, val chapter: Chapter, val cost: Int)

/** Fixed chapter-complete chest (no random contents). */
data class ChapterReward(val coins: Int, val boosters: Map<BoosterType, Int>, val unlimitedLivesMinutes: Int)

object TownCatalog {
    val tasks: List<TownTask> = listOf(
        // Bakery Street: 12 tasks, 22 stars.
        TownTask("bakery_rubble", Chapter.BAKERY_STREET, 1),
        TownTask("bakery_path", Chapter.BAKERY_STREET, 1),
        TownTask("bakery_bench", Chapter.BAKERY_STREET, 1),
        TownTask("bakery_walls", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_awning", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_flowers", Chapter.BAKERY_STREET, 1),
        TownTask("bakery_fountain", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_lamps", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_tree", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_lights", Chapter.BAKERY_STREET, 3),
        TownTask("bakery_sign", Chapter.BAKERY_STREET, 2),
        TownTask("bakery_open", Chapter.BAKERY_STREET, 3),
        // Chocolate Harbor: 12 tasks, 30 stars.
        TownTask("harbor_pier", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_water", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_boat", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_crates", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_shop", Chapter.CHOCOLATE_HARBOR, 3),
        TownTask("harbor_sail", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_lighthouse", Chapter.CHOCOLATE_HARBOR, 3),
        TownTask("harbor_beacon", Chapter.CHOCOLATE_HARBOR, 2),
        TownTask("harbor_flags", Chapter.CHOCOLATE_HARBOR, 3),
        TownTask("harbor_lanterns", Chapter.CHOCOLATE_HARBOR, 3),
        TownTask("harbor_cafe", Chapter.CHOCOLATE_HARBOR, 3),
        TownTask("harbor_fountain", Chapter.CHOCOLATE_HARBOR, 3),
    )

    val rewards: Map<Chapter, ChapterReward> = mapOf(
        Chapter.BAKERY_STREET to ChapterReward(
            coins = 300,
            boosters = mapOf(BoosterType.ROCKET to 1, BoosterType.BOMB to 1, BoosterType.RAINBOW to 1, BoosterType.HAMMER to 1),
            unlimitedLivesMinutes = 30,
        ),
        Chapter.CHOCOLATE_HARBOR to ChapterReward(
            coins = 500,
            boosters = mapOf(BoosterType.HAMMER to 2, BoosterType.HAND_SWAP to 1, BoosterType.SHUFFLE to 1, BoosterType.RAINBOW to 1),
            unlimitedLivesMinutes = 60,
        ),
    )

    fun tasksOf(chapter: Chapter): List<TownTask> = tasks.filter { it.chapter == chapter }

    fun task(id: String): TownTask? = tasks.firstOrNull { it.id == id }

    /** Tasks are done in order; this is the next one, or null when everything is restored. */
    fun nextTask(completed: Collection<String>): TownTask? = tasks.firstOrNull { it.id !in completed }

    fun isComplete(chapter: Chapter, completed: Collection<String>): Boolean = tasksOf(chapter).all { it.id in completed }

    /** The chapter shown on the home screen: the first one not finished-and-claimed. */
    fun currentChapter(completed: Collection<String>, claimed: Collection<String>): Chapter =
        Chapter.entries.firstOrNull { !(isComplete(it, completed) && it.name in claimed) } ?: Chapter.entries.last()
}

/** Pure progression rules (stars, streaks, town, boosters). [PlayerRepository] applies them. */
object ProgressRules {

    /** Win streak 1 / 2 / 3+ -> Rocket / Rocket + Bomb / Rocket + Bomb + Kite at level start. */
    fun streakSpecials(streak: Int): List<SpecialType> = listOf(SpecialType.ROCKET_H, SpecialType.BOMB, SpecialType.KITE)
        .take(streak.coerceIn(0, 3))

    /** A new attempt on another level forfeits a streak that was waiting to be won back. */
    fun onLevelStarted(p: PlayerProgress, levelId: Int): PlayerProgress =
        if (p.streakAtRisk > 0 && p.streakAtRiskLevel != levelId) p.copy(streakAtRisk = 0, streakAtRiskLevel = 0) else p

    /** Every win gives 1 town star. Winning back an at-risk streak continues it. */
    fun onWin(p: PlayerProgress, levelId: Int): PlayerProgress {
        val base = if (p.streakAtRisk > 0 && p.streakAtRiskLevel == levelId) p.streakAtRisk else p.winStreak
        return p.copy(townStars = p.townStars + 1, winStreak = base + 1, streakAtRisk = 0, streakAtRiskLevel = 0)
    }

    /** A fail (or quit) breaks the streak, but winning the same level next time wins it back. */
    fun onFail(p: PlayerProgress, levelId: Int): PlayerProgress {
        val atRisk = when {
            p.winStreak > 0 -> p.winStreak
            p.streakAtRiskLevel == levelId -> p.streakAtRisk
            else -> 0
        }
        return p.copy(winStreak = 0, streakAtRisk = atRisk, streakAtRiskLevel = if (atRisk > 0) levelId else 0)
    }

    /** Restores the next task if it is [taskId] and the player has the stars; else null. */
    fun restore(p: PlayerProgress, taskId: String): PlayerProgress? {
        val next = TownCatalog.nextTask(p.completedTasks) ?: return null
        if (next.id != taskId || p.townStars < next.cost) return null
        return p.copy(townStars = p.townStars - next.cost, completedTasks = p.completedTasks + next.id)
    }

    /** Opens a finished chapter's chest once; else null. */
    fun claimChapter(p: PlayerProgress, chapter: Chapter, clock: GameClock): PlayerProgress? {
        if (!TownCatalog.isComplete(chapter, p.completedTasks) || chapter.name in p.claimedChapters) return null
        val reward = TownCatalog.rewards.getValue(chapter)
        val lives = if (reward.unlimitedLivesMinutes > 0) {
            Lives.grantUnlimited(p.lives, reward.unlimitedLivesMinutes * 60_000L, clock)
        } else {
            p.lives
        }
        return p.copy(
            coins = p.coins + reward.coins,
            boosters = addBoosters(p.boosters, reward.boosters),
            lives = lives,
            claimedChapters = p.claimedChapters + chapter.name,
        )
    }

    fun useBooster(p: PlayerProgress, type: BoosterType): PlayerProgress? {
        val have = p.boosters[type] ?: 0
        return if (have <= 0) null else p.copy(boosters = p.boosters + (type to have - 1))
    }

    fun addBoosters(current: Map<BoosterType, Int>, add: Map<BoosterType, Int>): Map<BoosterType, Int> =
        BoosterType.entries.associateWith { (current[it] ?: 0) + (add[it] ?: 0) }.filterValues { it > 0 }
}
