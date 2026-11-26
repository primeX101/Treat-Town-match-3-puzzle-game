package com.adityamathur.treattown.core.match3

import kotlinx.serialization.Serializable

/**
 * @param colors the 3–6 dessert colours used by the level (levels use 4–6).
 * @param spawnWeights relative spawn weight per colour; missing colours weigh 1.
 * @param giftsToSpawn gift boxes that will drop in from the top during play.
 * @param maxGiftsOnBoard at most this many gift boxes on the board at once.
 */
data class EngineConfig(
    val colors: List<TileColor>,
    val spawnWeights: Map<TileColor, Int> = emptyMap(),
    val giftsToSpawn: Int = 0,
    val maxGiftsOnBoard: Int = 2,
) {
    init {
        require(colors.size in 3..6) { "Levels use 3–6 colours, got ${colors.size}" }
        require(colors.distinct().size == colors.size) { "Duplicate colours" }
        require(giftsToSpawn >= 0 && maxGiftsOnBoard >= 1)
    }
}

data class MoveResult(
    val valid: Boolean,
    val events: List<BoardEvent>,
    val scoreGained: Int,
    /** Deepest cascade reached (1 = no chain reaction). 0 for invalid moves. */
    val cascadeDepth: Int,
    val clearedByColor: Map<TileColor, Int>,
    val specialsCreated: Map<SpecialType, Int>,
    val specialsActivated: Map<SpecialType, Int>,
)

object Scoring {
    const val TILE_POINTS = 20
    const val OBSTACLE_POINTS = 40

    fun creationBonus(type: SpecialType): Int = when (type) {
        SpecialType.ROCKET_H, SpecialType.ROCKET_V -> 60
        SpecialType.KITE -> 80
        SpecialType.BOMB -> 100
        SpecialType.RAINBOW -> 200
    }
}

/** Everything needed to rebuild an engine after process death. Taken between moves. */
@Serializable
data class EngineSnapshot(
    val rows: Int,
    val cols: Int,
    val mask: List<Boolean>,
    val tiles: List<Tile?>,
    val colors: List<TileColor>,
    val spawnWeights: Map<TileColor, Int>,
    val kiteTargetColors: Set<TileColor>,
    val rngState: Long,
    val nextTileId: Int,
    val score: Int,
    val blockers: List<Blocker?> = emptyList(),
    val chains: List<Boolean> = emptyList(),
    val frosting: List<Int> = emptyList(),
    val giftsToSpawn: Int = 0,
    val maxGiftsOnBoard: Int = 2,
    val giftsExited: Int = 0,
)

internal class ColourPicker(
    private val colours: List<TileColor>,
    private val weights: Map<TileColor, Int>,
) {
    fun pick(rng: SeededRandom, allowed: (TileColor) -> Boolean): TileColor {
        val pool = colours.filter(allowed).ifEmpty { colours }
        val w = pool.map { (weights[it] ?: 1).coerceAtLeast(0) }
        val total = w.sum()
        if (total == 0) return pool[rng.nextInt(pool.size)]
        var roll = rng.nextInt(total)
        pool.forEachIndexed { i, colour ->
            roll -= w[i]
            if (roll < 0) return colour
        }
        return pool.last()
    }
}

internal class MoveContext {
    val events = mutableListOf<BoardEvent>()
    var points = 0
    var maxDepth = 0
    var syrupDamaged = false
    private val cleared = linkedMapOf<TileColor, Int>()
    private val created = linkedMapOf<SpecialType, Int>()
    private val activated = linkedMapOf<SpecialType, Int>()

    fun onCleared(tile: Tile) {
        tile.color?.let { cleared[it] = (cleared[it] ?: 0) + 1 }
    }

    fun onCreated(type: SpecialType) {
        created[type] = (created[type] ?: 0) + 1
    }

    fun onActivated(type: SpecialType) {
        activated[type] = (activated[type] ?: 0) + 1
    }

    fun result(valid: Boolean) = MoveResult(
        valid = valid,
        events = events.toList(),
        scoreGained = points,
        cascadeDepth = maxDepth,
        clearedByColor = cleared.toMap(),
        specialsCreated = created.toMap(),
        specialsActivated = activated.toMap(),
    )
}
