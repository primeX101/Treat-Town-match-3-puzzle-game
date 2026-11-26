package com.adityamathur.treattown.feature.game

import android.content.Context
import com.adityamathur.treattown.core.match3.LevelSpec
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

interface LevelRepository {
    suspend fun level(id: Int): LevelSpec
    suspend fun levelCount(): Int
}

/** Reads `assets/levels/level_XXXX.json` (bundled, works offline). */
@Singleton
class AssetLevelRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LevelRepository {

    private val cache = ConcurrentHashMap<Int, LevelSpec>()

    @Volatile
    private var count: Int? = null

    override suspend fun level(id: Int): LevelSpec = cache[id] ?: withContext(Dispatchers.IO) {
        context.assets.open("levels/${LevelSpec.fileName(id)}").bufferedReader().use { LevelSpec.parse(it.readText()) }
    }.also { cache[id] = it }

    override suspend fun levelCount(): Int = count ?: withContext(Dispatchers.IO) {
        context.assets.list("levels").orEmpty().count { it.matches(Regex("level_\\d{4}\\.json")) }
    }.also { count = it }
}

@Module
@InstallIn(SingletonComponent::class)
internal abstract class LevelModule {
    @Binds
    abstract fun bindLevelRepository(impl: AssetLevelRepository): LevelRepository
}
