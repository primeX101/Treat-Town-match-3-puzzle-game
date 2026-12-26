package com.adityamathur.treattown.core.data

import kotlinx.coroutines.flow.StateFlow

// ---------------------------------------------------------------- catalog

enum class ProductKind {
    /** Bought again and again (consumed after granting). */
    CONSUMABLE,

    /** Bought once and kept (acknowledged, never consumed). */
    NON_CONSUMABLE,
}

/**
 * One Play Console in-app product. [id] must match the product ID created in Play Console
 * (see docs/NOTES.md). Contents are fixed: no random rewards.
 */
data class Product(
    val id: String,
    val kind: ProductKind,
    val reward: Reward = Reward(),
    /** Turns interstitial ads off for good. */
    val removesAds: Boolean = false,
    /** The piggy bank: pays out the coins saved in it. */
    val breaksPiggy: Boolean = false,
    /** Can be bought only once (shown only until owned). */
    val oncePerPlayer: Boolean = false,
)

object Catalog {
    val COINS_SMALL = Product("coins_500", ProductKind.CONSUMABLE, Reward(coins = 500))
    val COINS_MEDIUM = Product("coins_1200", ProductKind.CONSUMABLE, Reward(coins = 1200))
    val COINS_LARGE = Product("coins_2800", ProductKind.CONSUMABLE, Reward(coins = 2800))
    val COINS_HUGE = Product("coins_6500", ProductKind.CONSUMABLE, Reward(coins = 6500))
    val STARTER_PACK = Product(
        "starter_pack", ProductKind.NON_CONSUMABLE,
        Reward(
            coins = 1000,
            boosters = mapOf(BoosterType.ROCKET to 2, BoosterType.BOMB to 2, BoosterType.RAINBOW to 2, BoosterType.HAMMER to 2),
            unlimitedLivesMinutes = 60,
        ),
        oncePerPlayer = true,
    )
    val LIVES_1H = Product("lives_1h", ProductKind.CONSUMABLE, Reward(unlimitedLivesMinutes = 60))
    val LIVES_3H = Product("lives_3h", ProductKind.CONSUMABLE, Reward(unlimitedLivesMinutes = 180))
    val BOOSTERS_SMALL = Product(
        "boosters_small", ProductKind.CONSUMABLE,
        Reward(boosters = BoosterType.entries.associateWith { 2 }),
    )
    val BOOSTERS_LARGE = Product(
        "boosters_large", ProductKind.CONSUMABLE,
        Reward(coins = 500, boosters = BoosterType.entries.associateWith { 5 }),
    )
    val PIGGY_BANK = Product("piggy_bank", ProductKind.CONSUMABLE, breaksPiggy = true)
    val REMOVE_ADS = Product("remove_ads", ProductKind.NON_CONSUMABLE, removesAds = true, oncePerPlayer = true)

    val all = listOf(
        REMOVE_ADS, STARTER_PACK, COINS_SMALL, COINS_MEDIUM, COINS_LARGE, COINS_HUGE,
        LIVES_1H, LIVES_3H, BOOSTERS_SMALL, BOOSTERS_LARGE, PIGGY_BANK,
    )
    val coinPacks = listOf(COINS_SMALL, COINS_MEDIUM, COINS_LARGE, COINS_HUGE)
    val livesPacks = listOf(LIVES_1H, LIVES_3H)
    val boosterPacks = listOf(BOOSTERS_SMALL, BOOSTERS_LARGE)

    fun byId(id: String): Product? = all.firstOrNull { it.id == id }

    /** The starter pack is offered once level 10 is beaten. */
    const val STARTER_PACK_LEVEL = 11

    /** In-game boosters for coins in the shop. */
    val boosterCoinPrices: Map<BoosterType, Int> = mapOf(
        BoosterType.HAMMER to 250, BoosterType.HAND_SWAP to 200, BoosterType.SHUFFLE to 150,
        BoosterType.ROCKET to 200, BoosterType.BOMB to 250, BoosterType.RAINBOW to 350,
    )
}

// ---------------------------------------------------------------- granting

object Purchases {
    /** Purchase tokens remembered to make granting idempotent (newest last). */
    const val TOKENS_KEPT = 200

    /** The piggy bank can be broken once it holds at least this many coins. */
    const val PIGGY_MIN_BREAK = 500

    fun canBuy(p: PlayerProgress, product: Product): Boolean = when {
        product.removesAds -> !p.removeAds
        product == Catalog.STARTER_PACK -> !p.starterPackOwned && p.highestUnlocked >= Catalog.STARTER_PACK_LEVEL
        product.breaksPiggy -> p.piggyCoins >= PIGGY_MIN_BREAK
        else -> true
    }

    /**
     * Gives the contents of a completed purchase. Returns null if this [token] was already
     * granted (a retry after a crash, or the same purchase seen again on app start).
     */
    fun grant(p: PlayerProgress, product: Product, token: String, clock: GameClock): PlayerProgress? {
        if (token in p.grantedPurchases) return null
        var next = p.grant(product.reward, clock)
        if (product.breaksPiggy) next = next.copy(coins = next.coins + next.piggyCoins, piggyCoins = 0)
        if (product.removesAds) next = next.copy(removeAds = true)
        if (product == Catalog.STARTER_PACK) next = next.copy(starterPackOwned = true)
        return next.copy(grantedPurchases = (next.grantedPurchases + token).takeLast(TOKENS_KEPT))
    }

    /**
     * App-start verification: owned non-consumables decide the flags, so a refunded
     * remove_ads turns ads back on and a restored one turns them off.
     */
    fun syncOwned(p: PlayerProgress, ownedIds: Set<String>): PlayerProgress = p.copy(
        removeAds = Catalog.REMOVE_ADS.id in ownedIds,
        starterPackOwned = p.starterPackOwned || Catalog.STARTER_PACK.id in ownedIds,
    )
}

// ---------------------------------------------------------------- store (billing)

data class StoreState(
    /** Connected to Google Play Billing and products loaded. */
    val ready: Boolean = false,
    /** Localised price per product ID, straight from Play. */
    val prices: Map<String, String> = emptyMap(),
    /** Purchases waiting for payment (cash, bank transfer…). Granted when they complete. */
    val pending: Set<String> = emptySet(),
    /** The last purchase that went through, for a thank-you card. */
    val lastGranted: String? = null,
    val error: StoreError? = null,
)

enum class StoreError { UNAVAILABLE, FAILED }

/** Google Play Billing, implemented in :app. */
interface Store {
    val state: StateFlow<StoreState>

    /** Connects if needed, loads prices and re-checks every purchase. */
    fun refresh()

    /** Opens Google Play's purchase sheet over the current screen. */
    fun buy(productId: String)

    /** Settings > Restore purchases. */
    fun restore()

    fun clearLastGranted()

    /** Debug builds only: runs the grant path without Google Play. */
    fun debugGrant(productId: String) {}
}

// ---------------------------------------------------------------- ads

enum class AdPlacement(val key: String) {
    EXTRA_MOVES("extra_moves"),
    EXTRA_LIFE("extra_life"),
    DOUBLE_GIFT("double_gift"),
    DOUBLE_COINS("double_coins"),
}

/** Rewarded and interstitial ads with consent, implemented in :app. */
interface Ads {
    /** A rewarded ad is loaded and consent allows showing it. */
    val rewardedReady: StateFlow<Boolean>

    /** Settings must show "Privacy options" (UMP says the user is in a region that needs it). */
    val privacyOptionsRequired: StateFlow<Boolean>

    /** Shows a rewarded ad; [onReward] runs only if the player watched to the end. */
    fun showRewarded(placement: AdPlacement, onReward: () -> Unit)

    /** After a level-complete screen; the rules in [InterstitialRules] decide. */
    fun maybeShowInterstitial(levelId: Int)

    fun showPrivacyOptions()
}

object InterstitialRules {
    fun allowed(
        enabled: Boolean,
        levelId: Int,
        minLevel: Int,
        removeAds: Boolean,
        nowMs: Long,
        lastShownMs: Long,
        minIntervalMs: Long,
    ): Boolean = enabled && !removeAds && levelId >= minLevel && nowMs - lastShownMs >= minIntervalMs
}

// ---------------------------------------------------------------- review

/** Play In-App Review, implemented in :app. */
interface ReviewPrompter {
    fun maybeAsk()
}

object ReviewRules {
    const val MIN_GAP_MS = 30L * 24 * 60 * 60 * 1000

    fun shouldAsk(stars: Int, nowMs: Long, lastAskedMs: Long): Boolean =
        stars >= 3 && (lastAskedMs <= 0 || nowMs - lastAskedMs >= MIN_GAP_MS)
}

// ---------------------------------------------------------------- analytics

/** Firebase Analytics in :app; a no-op until google-services.json is added. */
interface Analytics {
    fun log(event: String, params: Map<String, Any> = emptyMap())
}

/** The event names and parameters from the spec, in one place. */
object Track {
    fun tutorialStep(a: Analytics, n: Int) = a.log("tutorial_step", mapOf("n" to n))
    fun levelStart(a: Analytics, level: Int, attempt: Int, boosters: Int, streak: Int) =
        a.log("level_start", mapOf("level" to level, "attempt" to attempt, "boosters" to boosters, "streak" to streak))
    fun levelComplete(a: Analytics, level: Int, attempt: Int, movesLeft: Int, stars: Int, durationS: Long) =
        a.log("level_complete", mapOf("level" to level, "attempt" to attempt, "moves_left" to movesLeft, "stars" to stars, "duration_s" to durationS))
    fun levelFail(a: Analytics, level: Int, attempt: Int, goalsRemainingPct: Int) =
        a.log("level_fail", mapOf("level" to level, "attempt" to attempt, "goals_remaining_pct" to goalsRemainingPct))
    fun extraMoves(a: Analytics, source: String) = a.log("extra_moves", mapOf("source" to source))
    fun boosterUsed(a: Analytics, type: BoosterType, level: Int) = a.log("booster_used", mapOf("type" to type.name.lowercase(), "level" to level))
    fun lifeEmpty(a: Analytics) = a.log("life_empty")
    fun townTaskComplete(a: Analytics, chapter: String, task: String) = a.log("town_task_complete", mapOf("chapter" to chapter, "task" to task))
    fun questComplete(a: Analytics, id: String) = a.log("quest_complete", mapOf("id" to id))
    fun eventProgress(a: Analytics, event: String, step: Int) = a.log("event_progress", mapOf("event" to event, "step" to step))
    fun adReward(a: Analytics, placement: AdPlacement) = a.log("ad_reward", mapOf("placement" to placement.key))
    fun adInterstitialShown(a: Analytics) = a.log("ad_interstitial_shown")
    fun iapPurchase(a: Analytics, sku: String, value: Double, currency: String) =
        a.log("iap_purchase", mapOf("sku" to sku, "value" to value, "currency" to currency))
    fun modeEnd(a: Analytics, mode: GameMode, won: Boolean, score: Int, stars: Int) =
        a.log("mode_end", mapOf("mode" to mode.name.lowercase(), "won" to won.toString(), "score" to score, "stars" to stars))
    fun notificationOpen(a: Analytics, type: String) = a.log("notification_open", mapOf("type" to type))
}
