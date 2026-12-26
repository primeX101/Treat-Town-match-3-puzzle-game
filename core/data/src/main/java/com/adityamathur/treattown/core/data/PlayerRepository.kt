package com.adityamathur.treattown.core.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Result of finishing a level. */
data class WinReward(val coins: Int, val firstWin: Boolean, val newStars: Int)

/**
 * Player progress, coins and lives. All writes go through DataStore transactions, so
 * they are atomic and survive process death.
 *
 * A life is used when a level starts and given back when it is won, so only fails and
 * quits cost a life.
 */
@Singleton
class PlayerRepository @Inject constructor(
    private val store: DataStore<PlayerProgress>,
    private val clock: GameClock,
    private val events: EventProvider,
    private val analytics: Analytics,
) {
    val progress: Flow<PlayerProgress> = store.data

    suspend fun current(): PlayerProgress = store.data.first()

    fun livesStatus(p: PlayerProgress): LivesStatus = Lives.status(p.lives, clock)

    /** Uses a life and counts the attempt. False if no life is available. */
    suspend fun startLevel(levelId: Int): Boolean = startLevel(levelId, emptySet()) != null

    /**
     * Uses a life, spends the chosen pre-level boosters and counts the attempt. Returns the
     * specials to place at the start (win-streak reward first, then boosters), or null if
     * no life is available or a booster ran out.
     */
    suspend fun startLevel(levelId: Int, preBoosters: Set<BoosterType>): List<com.adityamathur.treattown.core.match3.SpecialType>? {
        var specials: List<com.adityamathur.treattown.core.match3.SpecialType>? = null
        var started: PlayerProgress? = null
        store.updateData { p ->
            val lives = Lives.consume(p.lives, clock)
            if (lives == null || levelId > p.highestUnlocked) return@updateData p
            var next = ProgressRules.onLevelStarted(p, levelId)
            for (b in preBoosters.filter { it.preLevel }) {
                next = ProgressRules.useBooster(next, b) ?: return@updateData p
            }
            specials = ProgressRules.streakSpecials(next.winStreak) + preBoosters.mapNotNull { it.special }
            next = Quests.record(next, QuestStats(levelsPlayed = 1, boostersUsed = preBoosters.count { it.preLevel }), clock.today())
            next.copy(lives = lives, attempts = next.attempts + (levelId to (next.attempts[levelId] ?: 0) + 1)).also { started = it }
        }
        started?.let { p ->
            val used = preBoosters.filter { it.preLevel }
            Track.levelStart(analytics, levelId, p.attempts[levelId] ?: 1, used.size, p.winStreak)
            used.forEach { Track.boosterUsed(analytics, it, levelId) }
            if (Lives.status(p.lives, clock).lives == 0) Track.lifeEmpty(analytics)
        }
        return specials
    }

    /** Uses one booster; false if none is left. */
    suspend fun useBooster(type: BoosterType, levelId: Int = 0): Boolean {
        var ok = false
        store.updateData { p ->
            ProgressRules.useBooster(p, type)?.let { Quests.record(it, QuestStats(boostersUsed = 1), clock.today()) }?.also { ok = true } ?: p
        }
        if (ok) Track.boosterUsed(analytics, type, levelId)
        return ok
    }

    /** Restores the next town task with stars; false if not affordable or out of order. */
    suspend fun restoreTask(taskId: String): Boolean {
        var ok = false
        store.updateData { p -> ProgressRules.restore(p, taskId)?.also { ok = true } ?: p }
        if (ok) Track.townTaskComplete(analytics, taskId.substringBefore('_'), taskId)
        return ok
    }

    /** Opens a finished chapter's chest; returns its contents, or null if not available. */
    suspend fun claimChapter(chapter: Chapter): ChapterReward? {
        var reward: ChapterReward? = null
        store.updateData { p ->
            ProgressRules.claimChapter(p, chapter, clock)?.also { reward = TownCatalog.rewards[chapter] } ?: p
        }
        return reward
    }

    // ------------------------------------------------------------ daily gift, quests, events

    fun today(): Long = clock.today()

    fun activeEvent(p: PlayerProgress): ActiveEvent? = events.active(p)

    suspend fun claimDailyGift(): Reward? {
        var reward: Reward? = null
        store.updateData { p -> DailyGift.claim(p, clock.today(), clock)?.also { reward = it.second }?.first ?: p }
        return reward
    }

    /** Adds what happened in a turn (specials used, desserts cleared, …) to the daily quests. */
    suspend fun recordQuestStats(stats: QuestStats) {
        if (stats == QuestStats()) return
        store.updateData { p -> Quests.record(p, stats, clock.today()).let { it.copy(stats = it.stats + stats) } }
    }

    // ------------------------------------------------------------ daily challenge, time rush, trophies

    /** Today's challenge level (picked once a day). */
    suspend fun dailyLevel(levelCount: Int): Int =
        store.updateData { p -> DailyChallenge.rollover(p, clock.today(), levelCount) }.dailyLevel

    /** Coins for today's first win; 0 for a replay. [day] is the day the board belongs to. */
    suspend fun recordDailyWin(day: Long): Int {
        var coins = 0
        store.updateData { p -> DailyChallenge.win(p, day)?.also { coins = it.second }?.first ?: p }
        return coins
    }

    suspend fun recordRush(score: Int): RushResult {
        var result: RushResult? = null
        store.updateData { p -> TimeRush.finish(p, score, clock.today()).also { result = it }.progress }
        return result!!
    }

    suspend fun claimTrophy(t: Trophy): Int? {
        var coins: Int? = null
        store.updateData { p -> Trophies.claim(p, t)?.also { coins = it.second }?.first ?: p }
        return coins
    }

    /** Makes sure today's quests exist (called when the quests panel opens). */
    suspend fun refreshQuests() {
        store.updateData { p -> Quests.rollover(p, clock.today()).let { if (it == p) p else it } }
    }

    suspend fun claimQuest(index: Int): Boolean {
        var ok = false
        var type: QuestType? = null
        store.updateData { p -> Quests.claim(p, index, clock.today())?.also { ok = true; type = p.quests.getOrNull(index)?.type } ?: p }
        type?.let { Track.questComplete(analytics, it.name.lowercase()) }
        return ok
    }

    suspend fun claimWeeklyChest(): Reward? {
        var reward: Reward? = null
        store.updateData { p -> Quests.claimWeekly(p, clock.today(), clock)?.also { reward = Quests.weeklyChest } ?: p }
        return reward
    }

    suspend fun claimEventTier(index: Int): Reward? {
        var reward: Reward? = null
        store.updateData { p ->
            Events.claimTier(p, events.active(p), index, clock)?.also { reward = Events.tiers[index].reward } ?: p
        }
        if (reward != null) current().let { p -> Track.eventProgress(analytics, events.active(p)?.config?.id ?: "event", index + 1) }
        return reward
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        store.updateData { p -> p.copy(notificationsEnabled = enabled) }
    }

    suspend fun markNotificationPromptShown() {
        store.updateData { p -> p.copy(notificationPromptShown = true) }
    }

    suspend fun markNotified() {
        store.updateData { p -> p.copy(lastNotificationDay = clock.today()) }
    }

    /** DEV menu: force a live event on (or off with null). */
    suspend fun setDebugEvent(theme: EventTheme?) {
        store.updateData { p -> p.copy(debugEvent = theme) }
    }

    fun nextReminder(p: PlayerProgress): Reminder? =
        Reminders.next(p, clock.wallMs(), clock.tzOffsetMs(), livesStatus(p), events.active(p))

    fun mayNotifyNow(p: PlayerProgress): Boolean = Reminders.mayPost(p, clock.wallMs(), clock.tzOffsetMs())

    suspend fun markStorySeen(id: String) {
        store.updateData { p -> p.copy(seenStory = p.seenStory + id) }
    }

    suspend fun recordWin(levelId: Int, stars: Int, treatBonusMoves: Int): WinReward {
        var reward = WinReward(0, false, 0)
        store.updateData { p ->
            val coins = Economy.winCoins(stars, treatBonusMoves)
            val best = p.stars[levelId] ?: 0
            reward = WinReward(coins, firstWin = (p.wins[levelId] ?: 0) == 0, newStars = (stars - best).coerceAtLeast(0))
            val extras = Quests.record(
                Events.onWin(Piggy.onWin(ProgressRules.onWin(p, levelId), stars), events.active(p), levelId, stars),
                QuestStats(levelsWon = 1, threeStarWins = if (stars >= 3) 1 else 0),
                clock.today(),
            )
            extras.copy(
                coins = p.coins + coins,
                stars = p.stars + (levelId to maxOf(best, stars)),
                highestUnlocked = maxOf(p.highestUnlocked, levelId + 1),
                lives = Lives.add(p.lives, 1, clock), // the life used to start comes back
                consecutiveFails = p.consecutiveFails - levelId,
                wins = p.wins + (levelId to (p.wins[levelId] ?: 0) + 1),
            )
        }
        return reward
    }

    suspend fun recordFail(levelId: Int) {
        store.updateData { p ->
            ProgressRules.onFail(p, levelId)
                .copy(consecutiveFails = p.consecutiveFails + (levelId to (p.consecutiveFails[levelId] ?: 0) + 1))
        }
    }

    /** Spends [amount] coins if the player has them. */
    suspend fun spendCoins(amount: Int): Boolean {
        var ok = false
        store.updateData { p ->
            if (p.coins < amount) {
                p
            } else {
                ok = true
                p.copy(coins = p.coins - amount)
            }
        }
        return ok
    }

    suspend fun addCoins(amount: Int) {
        store.updateData { p -> p.copy(coins = p.coins + amount) }
    }

    suspend fun refillLivesWithCoins(): Boolean {
        var ok = false
        store.updateData { p ->
            if (p.coins < Economy.REFILL_LIVES_COST || Lives.status(p.lives, clock).lives >= Lives.MAX) {
                p
            } else {
                ok = true
                p.copy(coins = p.coins - Economy.REFILL_LIVES_COST, lives = Lives.add(p.lives, Lives.MAX, clock))
            }
        }
        return ok
    }

    // ------------------------------------------------------------ purchases and ad rewards

    /**
     * Grants a completed Play purchase. True if it was granted now; false if this token was
     * already granted (the caller still consumes or acknowledges it).
     */
    suspend fun grantPurchase(productId: String, token: String): Boolean {
        val product = Catalog.byId(productId) ?: return false
        var granted = false
        store.updateData { p -> Purchases.grant(p, product, token, clock)?.also { granted = true } ?: p }
        return granted
    }

    /** Every app start: mirror what Google Play says is owned. */
    suspend fun syncOwnedPurchases(ownedIds: Set<String>) {
        store.updateData { p -> Purchases.syncOwned(p, ownedIds).let { if (it == p) p else it } }
    }

    /** Rewarded ad on the out-of-lives screen. */
    suspend fun addLifeFromAd() {
        store.updateData { p -> p.copy(lives = Lives.add(p.lives, 1, clock)) }
    }

    /** Rewarded ad on the gift panel: the same gift again. */
    suspend fun doubleDailyGift(): Reward? {
        var reward: Reward? = null
        store.updateData { p -> DailyGift.double(p, clock.today(), clock)?.also { reward = it.second }?.first ?: p }
        return reward
    }

    suspend fun buyBoosterWithCoins(type: BoosterType): Boolean {
        val price = Catalog.boosterCoinPrices[type] ?: return false
        var ok = false
        store.updateData { p ->
            if (p.coins < price) p else p.copy(coins = p.coins - price, boosters = ProgressRules.addBoosters(p.boosters, mapOf(type to 1))).also { ok = true }
        }
        return ok
    }

    /** True (and remembered) if an In-App Review may be asked now. */
    suspend fun claimReviewSlot(stars: Int): Boolean {
        var ok = false
        store.updateData { p ->
            if (ReviewRules.shouldAsk(stars, clock.wallMs(), p.lastReviewAskMs)) p.copy(lastReviewAskMs = clock.wallMs()).also { ok = true } else p
        }
        return ok
    }

    val settings: Flow<GameSettings> = store.data.map { it.settings }.distinctUntilChanged()

    suspend fun updateSettings(change: (GameSettings) -> GameSettings) {
        store.updateData { p -> p.copy(settings = change(p.settings)) }
    }

    suspend fun markTutorialSeen(id: String) {
        store.updateData { p -> if (id in p.seenTutorials) p else p.copy(seenTutorials = p.seenTutorials + id) }
    }

    suspend fun markIntroSeen(type: com.adityamathur.treattown.core.match3.ObstacleType) {
        store.updateData { p -> p.copy(seenIntros = p.seenIntros + type) }
    }

    suspend fun grantUnlimitedLives(durationMs: Long) {
        store.updateData { p -> p.copy(lives = Lives.grantUnlimited(p.lives, durationMs, clock)) }
    }
}

internal object PlayerProgressSerializer : Serializer<PlayerProgress> {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    override val defaultValue = PlayerProgress()

    override suspend fun readFrom(input: InputStream): PlayerProgress = try {
        json.decodeFromString(PlayerProgress.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Unreadable player progress", e)
    }

    override suspend fun writeTo(t: PlayerProgress, output: OutputStream) {
        output.write(json.encodeToString(PlayerProgress.serializer(), t).encodeToByteArray())
    }
}

internal class AndroidGameClock(private val context: Context) : GameClock {
    override fun wallMs(): Long = System.currentTimeMillis()
    override fun elapsedMs(): Long = SystemClock.elapsedRealtime()
    override fun bootCount(): Int =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(-1)
}

@Module
@InstallIn(SingletonComponent::class)
internal object DataModule {
    @Provides
    @Singleton
    fun progressStore(@ApplicationContext context: Context): DataStore<PlayerProgress> = DataStoreFactory.create(
        serializer = PlayerProgressSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler { PlayerProgress() },
        produceFile = { context.dataStoreFile("${DataStoreNames.PLAYER_PROGRESS}.json") },
    )

    @Provides
    @Singleton
    fun clock(@ApplicationContext context: Context): GameClock = AndroidGameClock(context)
}
