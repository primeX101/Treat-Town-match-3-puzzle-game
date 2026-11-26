package com.adityamathur.treattown.core.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MonetizationTest {
    private val clock = object : GameClock {
        override fun wallMs() = 1_795_694_400_000L
        override fun elapsedMs() = 10_000L
        override fun bootCount() = 1
        override fun tzOffsetMs() = 0L
    }

    @Test
    fun `every product id is unique and nothing is random`() {
        assertEquals(Catalog.all.size, Catalog.all.map { it.id }.toSet().size)
        assertEquals(Catalog.STARTER_PACK, Catalog.byId("starter_pack"))
        assertNull(Catalog.byId("mystery_box"))
    }

    @Test
    fun `a purchase token is granted exactly once`() {
        val p = PlayerProgress(coins = 100)
        val once = Purchases.grant(p, Catalog.COINS_MEDIUM, "tok-1", clock)!!
        assertEquals(1300, once.coins)
        assertNull(Purchases.grant(once, Catalog.COINS_MEDIUM, "tok-1", clock), "same token again")
        val twice = Purchases.grant(once, Catalog.COINS_MEDIUM, "tok-2", clock)!!
        assertEquals(2500, twice.coins)
    }

    @Test
    fun `remembered tokens are capped`() {
        var p = PlayerProgress()
        repeat(Purchases.TOKENS_KEPT + 20) { p = Purchases.grant(p, Catalog.COINS_SMALL, "t$it", clock)!! }
        assertEquals(Purchases.TOKENS_KEPT, p.grantedPurchases.size)
        assertEquals("t${Purchases.TOKENS_KEPT + 19}", p.grantedPurchases.last())
    }

    @Test
    fun `breaking the piggy bank pays out its coins`() {
        val p = PlayerProgress(coins = 50, piggyCoins = 1800)
        assertTrue(Purchases.canBuy(p, Catalog.PIGGY_BANK))
        val after = Purchases.grant(p, Catalog.PIGGY_BANK, "piggy", clock)!!
        assertEquals(1850, after.coins)
        assertEquals(0, after.piggyCoins)
        assertFalse(Purchases.canBuy(PlayerProgress(piggyCoins = Purchases.PIGGY_MIN_BREAK - 1), Catalog.PIGGY_BANK))
    }

    @Test
    fun `starter pack after level 10, once`() {
        assertFalse(Purchases.canBuy(PlayerProgress(highestUnlocked = 10), Catalog.STARTER_PACK))
        val p = PlayerProgress(highestUnlocked = 11)
        assertTrue(Purchases.canBuy(p, Catalog.STARTER_PACK))
        val owned = Purchases.grant(p, Catalog.STARTER_PACK, "s", clock)!!
        assertTrue(owned.starterPackOwned)
        assertFalse(Purchases.canBuy(owned, Catalog.STARTER_PACK))
        assertEquals(PlayerProgress().coins + 1000, owned.coins)
    }

    @Test
    fun `remove ads follows what Google Play says is owned`() {
        val bought = Purchases.grant(PlayerProgress(), Catalog.REMOVE_ADS, "ra", clock)!!
        assertTrue(bought.removeAds)
        assertFalse(Purchases.canBuy(bought, Catalog.REMOVE_ADS))
        assertFalse(Purchases.syncOwned(bought, emptySet()).removeAds, "refunded")
        assertTrue(Purchases.syncOwned(PlayerProgress(), setOf("remove_ads")).removeAds, "restored on a new phone")
        assertTrue(Purchases.syncOwned(PlayerProgress(starterPackOwned = true), emptySet()).starterPackOwned, "consumed contents stay")
    }

    @Test
    fun `interstitials only from level 15, 180 s apart, never for remove_ads`() {
        fun ok(level: Int = 20, removeAds: Boolean = false, now: Long = 1_000_000L, last: Long = 0L, enabled: Boolean = true) =
            InterstitialRules.allowed(enabled, level, 15, removeAds, now, last, 180_000L)
        assertTrue(ok())
        assertFalse(ok(level = 14))
        assertFalse(ok(removeAds = true))
        assertFalse(ok(now = 1_000_000L, last = 900_000L), "only 100 s since the last one")
        assertTrue(ok(now = 1_000_000L, last = 820_000L))
        assertFalse(ok(enabled = false), "Remote Config switch")
    }

    @Test
    fun `review only after 3 stars and at most once per 30 days`() {
        assertFalse(ReviewRules.shouldAsk(2, 1_000L, 0))
        assertTrue(ReviewRules.shouldAsk(3, 1_000L, 0))
        val day = 24 * 60 * 60 * 1000L
        assertFalse(ReviewRules.shouldAsk(3, 29 * day, 1))
        assertTrue(ReviewRules.shouldAsk(3, 31 * day, 1))
    }

    @Test
    fun `the daily gift can be doubled once, on the day it was claimed`() {
        val today = 20_000L
        val (claimed, reward) = DailyGift.claim(PlayerProgress(coins = 0), today, clock)!!
        assertEquals(50, reward.coins)
        assertTrue(DailyGift.canDouble(claimed, today))
        val (doubled, again) = DailyGift.double(claimed, today, clock)!!
        assertEquals(reward, again)
        assertEquals(100, doubled.coins)
        assertNull(DailyGift.double(doubled, today, clock))
        assertFalse(DailyGift.canDouble(doubled, today + 1), "the next day needs a new claim")
        assertNotNull(DailyGift.claim(doubled, today + 1, clock))
    }
}
