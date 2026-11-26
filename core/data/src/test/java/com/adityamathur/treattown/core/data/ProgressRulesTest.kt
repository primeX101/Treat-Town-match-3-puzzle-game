package com.adityamathur.treattown.core.data

import com.adityamathur.treattown.core.match3.SpecialType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProgressRulesTest {

    private val clock = object : GameClock {
        override fun wallMs() = 1_000_000_000L
        override fun elapsedMs() = 5_000L
        override fun bootCount() = 1
    }

    @Test
    fun `streak rewards rocket, then bomb, then kite`() {
        assertEquals(emptyList<SpecialType>(), ProgressRules.streakSpecials(0))
        assertEquals(listOf(SpecialType.ROCKET_H), ProgressRules.streakSpecials(1))
        assertEquals(listOf(SpecialType.ROCKET_H, SpecialType.BOMB), ProgressRules.streakSpecials(2))
        assertEquals(listOf(SpecialType.ROCKET_H, SpecialType.BOMB, SpecialType.KITE), ProgressRules.streakSpecials(3))
        assertEquals(3, ProgressRules.streakSpecials(9).size)
    }

    @Test
    fun `each win gives a town star and grows the streak`() {
        var p = PlayerProgress()
        p = ProgressRules.onWin(p, 1)
        p = ProgressRules.onWin(p, 2)
        assertEquals(2, p.townStars)
        assertEquals(2, p.winStreak)
    }

    @Test
    fun `a fail breaks the streak but winning the same level next time wins it back`() {
        var p = PlayerProgress(winStreak = 3)
        p = ProgressRules.onFail(p, 7)
        assertEquals(0, p.winStreak)
        assertEquals(3, p.streakAtRisk)
        p = ProgressRules.onLevelStarted(p, 7) // retry the same level
        p = ProgressRules.onWin(p, 7)
        assertEquals(4, p.winStreak)
        assertEquals(0, p.streakAtRisk)
    }

    @Test
    fun `failing twice on the same level keeps the chance, playing another level ends it`() {
        var p = ProgressRules.onFail(PlayerProgress(winStreak = 2), 7)
        p = ProgressRules.onFail(p, 7)
        assertEquals(2, p.streakAtRisk)
        p = ProgressRules.onLevelStarted(p, 8)
        assertEquals(0, p.streakAtRisk)
        p = ProgressRules.onWin(p, 8)
        assertEquals(1, p.winStreak)
    }

    @Test
    fun `town tasks are restored in order and cost stars`() {
        var p = PlayerProgress(townStars = 2)
        val first = TownCatalog.tasks[0]
        val second = TownCatalog.tasks[1]
        assertNull(ProgressRules.restore(p, second.id), "out of order")
        p = ProgressRules.restore(p, first.id)!!
        assertEquals(2 - first.cost, p.townStars)
        assertEquals(listOf(first.id), p.completedTasks)
        assertNull(ProgressRules.restore(p.copy(townStars = 0), second.id), "not enough stars")
    }

    @Test
    fun `finished chapter chest opens once with fixed contents`() {
        val all = TownCatalog.tasksOf(Chapter.BAKERY_STREET).map { it.id }
        val p = PlayerProgress(completedTasks = all, coins = 0, boosters = emptyMap())
        val claimed = ProgressRules.claimChapter(p, Chapter.BAKERY_STREET, clock)!!
        val reward = TownCatalog.rewards.getValue(Chapter.BAKERY_STREET)
        assertEquals(reward.coins, claimed.coins)
        assertEquals(reward.boosters, claimed.boosters)
        assertNotNull(Lives.status(claimed.lives, clock).unlimitedMsLeft)
        assertNull(ProgressRules.claimChapter(claimed, Chapter.BAKERY_STREET, clock), "only once")
        assertNull(ProgressRules.claimChapter(PlayerProgress(), Chapter.BAKERY_STREET, clock), "not finished")
    }

    @Test
    fun `the home screen moves to the next chapter once the chest is opened`() {
        val bakery = TownCatalog.tasksOf(Chapter.BAKERY_STREET).map { it.id }
        assertEquals(Chapter.BAKERY_STREET, TownCatalog.currentChapter(emptyList(), emptySet()))
        assertEquals(Chapter.BAKERY_STREET, TownCatalog.currentChapter(bakery, emptySet()))
        assertEquals(Chapter.CHOCOLATE_HARBOR, TownCatalog.currentChapter(bakery, setOf(Chapter.BAKERY_STREET.name)))
    }

    @Test
    fun `boosters are spent one at a time and never go negative`() {
        var p = PlayerProgress(boosters = mapOf(BoosterType.HAMMER to 1))
        p = ProgressRules.useBooster(p, BoosterType.HAMMER)!!
        assertNull(ProgressRules.useBooster(p, BoosterType.HAMMER))
    }

    @Test
    fun `catalog has two chapters of 12 tasks with 1 to 3 star costs`() {
        Chapter.entries.forEach { assertEquals(12, TownCatalog.tasksOf(it).size) }
        assertTrue(TownCatalog.tasks.all { it.cost in 1..3 })
        assertEquals(TownCatalog.tasks.size, TownCatalog.tasks.map { it.id }.toSet().size)
    }
}
