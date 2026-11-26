package com.adityamathur.treattown.core.match3

/**
 * Mutable grid of up to 9x9 cells. Cells outside the [mask] are holes: they never hold
 * anything, break matches, and tiles fall straight through them.
 *
 * Each playable cell holds at most one of: a tile, or a [Blocker] (crate, syrup, jar).
 * A tile may additionally be chained, and any playable cell may have frosting under it.
 */
class Board(val rows: Int, val cols: Int, mask: BooleanArray? = null) {

    private val playable: BooleanArray
    private val cells: Array<Tile?>
    private val blockers: Array<Blocker?>
    private val chains: BooleanArray
    private val frosting: IntArray

    init {
        require(rows in 1..MAX_SIZE && cols in 1..MAX_SIZE) {
            "Board must be between 1x1 and ${MAX_SIZE}x$MAX_SIZE, was ${rows}x$cols"
        }
        playable = if (mask == null) {
            BooleanArray(rows * cols) { true }
        } else {
            require(mask.size == rows * cols) { "Mask has ${mask.size} cells, expected ${rows * cols}" }
            mask.copyOf()
        }
        cells = arrayOfNulls(rows * cols)
        blockers = arrayOfNulls(rows * cols)
        chains = BooleanArray(rows * cols)
        frosting = IntArray(rows * cols)
    }

    /** All playable cells in row-major order (top-left first). */
    val playablePositions: List<Pos> = buildList {
        for (r in 0 until rows) for (c in 0 until cols) if (playable[r * cols + c]) add(Pos(r, c))
    }

    fun inBounds(p: Pos): Boolean = p.row in 0 until rows && p.col in 0 until cols

    fun isPlayable(p: Pos): Boolean = inBounds(p) && playable[index(p)]

    operator fun get(p: Pos): Tile? = if (inBounds(p)) cells[index(p)] else null

    operator fun set(p: Pos, tile: Tile?) {
        require(inBounds(p)) { "$p is outside the board" }
        require(tile == null || playable[index(p)]) { "Cannot place a tile on the hole at $p" }
        require(tile == null || blockers[index(p)] == null) { "Cannot place a tile on the blocker at $p" }
        cells[index(p)] = tile
    }

    fun blocker(p: Pos): Blocker? = if (inBounds(p)) blockers[index(p)] else null

    fun setBlocker(p: Pos, blocker: Blocker?) {
        require(blocker == null || isPlayable(p)) { "Cannot place a blocker on the hole at $p" }
        require(blocker == null || cells[index(p)] == null) { "Cannot place a blocker on the tile at $p" }
        blockers[index(p)] = blocker
        if (blocker != null) chains[index(p)] = false
    }

    fun isChained(p: Pos): Boolean = inBounds(p) && chains[index(p)]

    fun setChained(p: Pos, chained: Boolean) {
        require(!chained || isPlayable(p)) { "Cannot chain the hole at $p" }
        chains[index(p)] = chained
    }

    fun frosting(p: Pos): Int = if (inBounds(p)) frosting[index(p)] else 0

    fun setFrosting(p: Pos, layers: Int) {
        require(layers in 0..2) { "frosting has 0–2 layers" }
        require(layers == 0 || isPlayable(p)) { "Cannot frost the hole at $p" }
        frosting[index(p)] = layers
    }

    /** Cells that never move and stop falling tiles: blockers and chained tiles. */
    fun isFixed(p: Pos): Boolean = blocker(p) != null || isChained(p)

    /** Remaining layers of [type] on the board (gift boxes count the boxes on the board). */
    fun obstacleLayers(type: ObstacleType): Int = playablePositions.sumOf { p ->
        when (type) {
            ObstacleType.CHAIN -> if (isChained(p)) 1 else 0
            ObstacleType.FROSTING -> frosting(p)
            ObstacleType.GIFT_BOX -> if (this[p]?.gift == true) 1 else 0
            else -> blocker(p)?.takeIf { it.type == type }?.layers ?: 0
        }
    }

    fun positionOf(tileId: Int): Pos? = playablePositions.firstOrNull { cells[index(it)]?.id == tileId }

    fun occupiedPositions(): List<Pos> = playablePositions.filter { cells[index(it)] != null }

    fun rowCells(row: Int): List<Pos> = (0 until cols).map { Pos(row, it) }.filter(::isPlayable)

    fun colCells(col: Int): List<Pos> = (0 until rows).map { Pos(it, col) }.filter(::isPlayable)

    /** True if no playable cell lies below [p] in its column (gift boxes exit here). */
    fun isBottomOfColumn(p: Pos): Boolean = (p.row + 1 until rows).none { isPlayable(Pos(it, p.col)) }

    /** Playable cells in the (2r+1)x(2r+1) square around [center]. */
    fun area(center: Pos, radius: Int): List<Pos> = buildList {
        for (r in center.row - radius..center.row + radius) {
            for (c in center.col - radius..center.col + radius) {
                val p = Pos(r, c)
                if (isPlayable(p)) add(p)
            }
        }
    }

    fun maskArray(): BooleanArray = playable.copyOf()

    fun maxTileId(): Int = cells.maxOfOrNull { it?.id ?: 0 } ?: 0

    fun copy(): Board = Board(rows, cols, playable).also { copy ->
        for (p in playablePositions) {
            copy.setBlocker(p, blocker(p))
            copy[p] = this[p]
            copy.setChained(p, isChained(p))
            copy.setFrosting(p, frosting(p))
        }
    }

    fun toLayoutString(): String = BoardParser.format(this)

    override fun toString(): String = toLayoutString()

    private fun index(p: Pos): Int = p.row * cols + p.col

    companion object {
        const val MAX_SIZE = 9
    }
}
