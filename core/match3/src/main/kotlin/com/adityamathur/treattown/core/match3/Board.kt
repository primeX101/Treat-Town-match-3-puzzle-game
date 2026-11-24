package com.adityamathur.treattown.core.match3

/**
 * Mutable grid of up to 9x9 cells. Cells outside the [mask] are holes: they never hold a
 * tile, break matches, and tiles fall straight through them.
 */
class Board(val rows: Int, val cols: Int, mask: BooleanArray? = null) {

    private val playable: BooleanArray
    private val cells: Array<Tile?>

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
        cells[index(p)] = tile
    }

    fun positionOf(tileId: Int): Pos? = playablePositions.firstOrNull { cells[index(it)]?.id == tileId }

    fun occupiedPositions(): List<Pos> = playablePositions.filter { cells[index(it)] != null }

    fun rowCells(row: Int): List<Pos> = (0 until cols).map { Pos(row, it) }.filter(::isPlayable)

    fun colCells(col: Int): List<Pos> = (0 until rows).map { Pos(it, col) }.filter(::isPlayable)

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
        playablePositions.forEach { copy[it] = this[it] }
    }

    fun toLayoutString(): String = BoardParser.format(this)

    override fun toString(): String = toLayoutString()

    private fun index(p: Pos): Int = p.row * cols + p.col

    companion object {
        const val MAX_SIZE = 9
    }
}
