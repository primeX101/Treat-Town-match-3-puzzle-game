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
import kotlinx.coroutines.flow.first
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
        store.updateData { p ->
            val lives = Lives.consume(p.lives, clock)
            if (lives == null || levelId > p.highestUnlocked) return@updateData p
            var next = ProgressRules.onLevelStarted(p, levelId)
            for (b in preBoosters.filter { it.preLevel }) {
                next = ProgressRules.useBooster(next, b) ?: return@updateData p
            }
            specials = ProgressRules.streakSpecials(next.winStreak) + preBoosters.mapNotNull { it.special }
            next.copy(lives = lives, attempts = next.attempts + (levelId to (next.attempts[levelId] ?: 0) + 1))
        }
        return specials
    }

    /** Uses one booster; false if none is left. */
    suspend fun useBooster(type: BoosterType): Boolean {
        var ok = false
        store.updateData { p -> ProgressRules.useBooster(p, type)?.also { ok = true } ?: p }
        return ok
    }

    /** Restores the next town task with stars; false if not affordable or out of order. */
    suspend fun restoreTask(taskId: String): Boolean {
        var ok = false
        store.updateData { p -> ProgressRules.restore(p, taskId)?.also { ok = true } ?: p }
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

    suspend fun markStorySeen(id: String) {
        store.updateData { p -> p.copy(seenStory = p.seenStory + id) }
    }

    suspend fun recordWin(levelId: Int, stars: Int, treatBonusMoves: Int): WinReward {
        var reward = WinReward(0, false, 0)
        store.updateData { p ->
            val coins = Economy.winCoins(stars, treatBonusMoves)
            val best = p.stars[levelId] ?: 0
            reward = WinReward(coins, firstWin = (p.wins[levelId] ?: 0) == 0, newStars = (stars - best).coerceAtLeast(0))
            ProgressRules.onWin(p, levelId).copy(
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
