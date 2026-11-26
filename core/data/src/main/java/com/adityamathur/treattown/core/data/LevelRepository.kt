package com.adityamathur.treattown.core.data

import android.content.Context
import com.adityamathur.treattown.core.match3.Difficulty
import com.adityamathur.treattown.core.match3.LevelSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** What the level map needs to know about each level. */
data class LevelSummary(val id: Int, val difficulty: Difficulty, val obstacles: Set<ObstacleType>)

interface LevelRepository {
    suspend fun level(id: Int): LevelSpec
    suspend fun levelCount(): Int
    suspend fun summaries(): List<LevelSummary>
}

/** Reads `assets/levels/level_XXXX.json` (bundled, works offline). */
@Singleton
class AssetLevelRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LevelRepository {

    private val cache = ConcurrentHashMap<Int, LevelSpec>()
    private val summariesLock = Mutex()

    @Volatile
    private var count: Int? = null

    @Volatile
    private var summaryCache: List<LevelSummary>? = null

    override suspend fun level(id: Int): LevelSpec = cache[id] ?: withContext(Dispatchers.IO) {
        context.assets.open("levels/${LevelSpec.fileName(id)}").bufferedReader().use { LevelSpec.parse(it.readText()) }
    }.also { cache[id] = it }

    override suspend fun levelCount(): Int = count ?: withContext(Dispatchers.IO) {
        context.assets.list("levels").orEmpty().count { it.matches(Regex("level_\\d{4}\\.json")) }
    }.also { count = it }

    override suspend fun summaries(): List<LevelSummary> = summaryCache ?: summariesLock.withLock {
        summaryCache ?: withContext(Dispatchers.IO) {
            (1..levelCount()).map { id ->
                val spec = level(id)
                LevelSummary(id, spec.difficulty, spec.obstacles())
            }
        }.also { summaryCache = it }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class LevelModule {
    @Binds
    abstract fun bindLevelRepository(impl: AssetLevelRepository): LevelRepository
}
