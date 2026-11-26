package com.adityamathur.treattown.core.match3

data class TileMove(val tileId: Int, val from: Pos, val to: Pos)

data class ClearedTile(val pos: Pos, val tile: Tile)

/** A new tile entering from above. It starts [dropRows] cells above [pos]. */
data class SpawnedTile(val tile: Tile, val pos: Pos, val dropRows: Int)

/**
 * Ordered output of the engine. The renderer plays the list in sequence.
 * [depth] is the cascade depth: 1 for the player's move, 2+ for chain reactions
 * (used for score multipliers, SFX pitch and combo callouts).
 *
 * ObstacleHit and GoalCollected arrive with obstacles (M3) and goals (M2).
 */
sealed interface BoardEvent {

    data class Swap(val a: Pos, val b: Pos) : BoardEvent

    /** The swap made no match: animate out and back. The board is unchanged. */
    data class InvalidSwapBounce(val a: Pos, val b: Pos) : BoardEvent

    data class Match(val cells: List<Pos>, val color: TileColor, val depth: Int) : BoardEvent

    /**
     * A special went off at [pos] and hit [affected].
     * @param tileId null when the effect has no tile of its own (e.g. carried by a kite,
     *   or the second blast of a carried bomb).
     * @param target where a kite flew to.
     * @param comboWith the other special in a special+special swap, or the special a kite carried.
     * @param secondBlastPending a bomb that will blast again after the cascade.
     */
    data class SpecialActivated(
        val pos: Pos,
        val tileId: Int?,
        val type: SpecialType,
        val affected: List<Pos>,
        val depth: Int,
        val target: Pos? = null,
        val comboWith: SpecialType? = null,
        val secondBlastPending: Boolean = false,
    ) : BoardEvent

    data class TilesCleared(val tiles: List<ClearedTile>, val depth: Int) : BoardEvent

    /** A special appeared at [pos] (from a match, a Rainbow combo or a shuffle rescue). */
    data class SpecialCreated(val pos: Pos, val tile: Tile, val depth: Int) : BoardEvent

    data class Fall(val moves: List<TileMove>) : BoardEvent

    data class Spawn(val tiles: List<SpawnedTile>) : BoardEvent

    /**
     * An obstacle at [pos] lost a layer ([layersLeft] = 0: it is gone). For a chain the
     * tile is freed; for a cookie jar a treat pops out; frosting melts under a cleared tile.
     */
    data class ObstacleHit(val pos: Pos, val type: ObstacleType, val layersLeft: Int, val depth: Int) : BoardEvent

    /** Nothing damaged the syrup this move, so it spread from [from] over the tile at [to]. */
    data class SyrupSpread(val from: Pos, val to: Pos, val coveredTile: Tile?) : BoardEvent

    /** A gift box reached the bottom row and left the board. */
    data class GiftExited(val pos: Pos, val tile: Tile) : BoardEvent

    /** No moves were left. Tiles moved as listed; [recolored] tiles changed colour. */
    data class Shuffle(val moves: List<TileMove>, val recolored: Map<Int, TileColor>) : BoardEvent

    /**
     * Cleared tiles counted towards goal [goalIndex] (emitted by [GameSession] right after
     * the matching [TilesCleared]). [remaining] is what is left of that goal.
     */
    data class GoalCollected(
        val goalIndex: Int,
        val positions: List<Pos>,
        val tiles: List<Tile>,
        val remaining: Int,
    ) : BoardEvent

    /** All goals done: [movesLeft] leftover moves now become rockets that fire. */
    data class TreatBonus(val movesLeft: Int) : BoardEvent
}
