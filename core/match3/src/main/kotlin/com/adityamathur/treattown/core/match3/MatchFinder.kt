package com.adityamathur.treattown.core.match3

/**
 * A set of connected same-colour cells that clear together. When [special] is not null a
 * new special of that type is created at [anchor] after the group clears.
 */
data class MatchGroup(
    val cells: List<Pos>,
    val color: TileColor,
    val special: SpecialType?,
    val anchor: Pos?,
)

/**
 * Finds matches: 3+ in a row or column, and 2x2 squares. Runs and squares that share a
 * cell form one group. Special priority: Rainbow Swirl > Bomb > Kite > Rocket.
 */
object MatchFinder {

    private enum class Kind { HORIZONTAL, VERTICAL, SQUARE }

    private class Piece(val kind: Kind, val cells: List<Pos>)

    fun colorAt(board: Board, p: Pos): TileColor? =
        if (board.isPlayable(p)) board[p]?.matchColor else null

    /**
     * @param preferredAnchors cells where a new special should go if they belong to the
     * group, in order of preference (the swapped tiles).
     */
    fun findGroups(board: Board, preferredAnchors: List<Pos> = emptyList()): List<MatchGroup> {
        val pieces = findPieces(board)
        if (pieces.isEmpty()) return emptyList()

        val parent = IntArray(pieces.size) { it }
        fun root(x: Int): Int {
            var i = x
            while (parent[i] != i) {
                parent[i] = parent[parent[i]]
                i = parent[i]
            }
            return i
        }

        val owner = HashMap<Pos, Int>()
        pieces.forEachIndexed { i, piece ->
            for (cell in piece.cells) {
                val other = owner.putIfAbsent(cell, i) ?: continue
                val a = root(i)
                val b = root(other)
                if (a != b) parent[a] = b
            }
        }

        return pieces.indices
            .groupBy(::root)
            .values
            .map { indices -> buildGroup(board, indices.map { pieces[it] }, preferredAnchors) }
    }

    /** True if the tile at [p] is part of any match. Used for fast move validation. */
    fun hasMatchAt(board: Board, p: Pos): Boolean {
        val color = colorAt(board, p) ?: return false
        fun same(r: Int, c: Int) = colorAt(board, Pos(r, c)) == color
        fun extent(dr: Int, dc: Int): Int {
            var n = 0
            var r = p.row + dr
            var c = p.col + dc
            while (same(r, c)) {
                n++
                r += dr
                c += dc
            }
            return n
        }
        if (1 + extent(0, 1) + extent(0, -1) >= 3) return true
        if (1 + extent(1, 0) + extent(-1, 0) >= 3) return true
        return squaresContaining(p).any { (r0, c0) ->
            same(r0, c0) && same(r0, c0 + 1) && same(r0 + 1, c0) && same(r0 + 1, c0 + 1)
        }
    }

    /**
     * True if placing [color] at [p] would complete a match together with existing tiles
     * accepted by [counts]. Used to generate boards and spawns without ready-made matches.
     */
    fun wouldMatch(board: Board, p: Pos, color: TileColor, counts: (Tile) -> Boolean = { true }): Boolean {
        fun same(r: Int, c: Int): Boolean {
            val q = Pos(r, c)
            if (q == p) return true
            if (!board.isPlayable(q)) return false
            val tile = board[q] ?: return false
            return tile.matchColor == color && counts(tile)
        }
        for (s in -2..0) if ((s..s + 2).all { same(p.row, p.col + it) }) return true
        for (s in -2..0) if ((s..s + 2).all { same(p.row + it, p.col) }) return true
        return squaresContaining(p).any { (r0, c0) ->
            same(r0, c0) && same(r0, c0 + 1) && same(r0 + 1, c0) && same(r0 + 1, c0 + 1)
        }
    }

    /** Top-left corners of the four 2x2 squares that contain [p]. */
    private fun squaresContaining(p: Pos): List<Pair<Int, Int>> =
        listOf(p.row - 1 to p.col - 1, p.row - 1 to p.col, p.row to p.col - 1, p.row to p.col)

    private fun findPieces(board: Board): List<Piece> {
        val pieces = mutableListOf<Piece>()
        for (r in 0 until board.rows) {
            var c = 0
            while (c < board.cols) {
                val color = colorAt(board, Pos(r, c))
                var end = c
                if (color != null) {
                    while (end + 1 < board.cols && colorAt(board, Pos(r, end + 1)) == color) end++
                    if (end - c + 1 >= 3) pieces += Piece(Kind.HORIZONTAL, (c..end).map { Pos(r, it) })
                }
                c = end + 1
            }
        }
        for (c in 0 until board.cols) {
            var r = 0
            while (r < board.rows) {
                val color = colorAt(board, Pos(r, c))
                var end = r
                if (color != null) {
                    while (end + 1 < board.rows && colorAt(board, Pos(end + 1, c)) == color) end++
                    if (end - r + 1 >= 3) pieces += Piece(Kind.VERTICAL, (r..end).map { Pos(it, c) })
                }
                r = end + 1
            }
        }
        for (r in 0 until board.rows - 1) {
            for (c in 0 until board.cols - 1) {
                val color = colorAt(board, Pos(r, c)) ?: continue
                if (colorAt(board, Pos(r, c + 1)) == color &&
                    colorAt(board, Pos(r + 1, c)) == color &&
                    colorAt(board, Pos(r + 1, c + 1)) == color
                ) {
                    pieces += Piece(
                        Kind.SQUARE,
                        listOf(Pos(r, c), Pos(r, c + 1), Pos(r + 1, c), Pos(r + 1, c + 1)),
                    )
                }
            }
        }
        return pieces
    }

    private fun buildGroup(board: Board, pieces: List<Piece>, preferred: List<Pos>): MatchGroup {
        val cells = pieces.flatMap { it.cells }.distinct().sortedWith(compareBy({ it.row }, { it.col }))
        val color = colorAt(board, cells.first())!!
        val runs = pieces.filter { it.kind != Kind.SQUARE }
        val horizontals = runs.filter { it.kind == Kind.HORIZONTAL }
        val verticals = runs.filter { it.kind == Kind.VERTICAL }

        val five = runs.firstOrNull { it.cells.size >= 5 }
        val cross = horizontals.firstNotNullOfOrNull { h ->
            verticals.firstNotNullOfOrNull { v -> h.cells.firstOrNull { it in v.cells } }
        }
        val square = pieces.firstOrNull { it.kind == Kind.SQUARE }
        val four = runs.firstOrNull { it.cells.size == 4 }

        val (special, defaultAnchor) = when {
            five != null -> SpecialType.RAINBOW to five.cells[five.cells.size / 2]
            cross != null -> SpecialType.BOMB to cross
            square != null -> SpecialType.KITE to square.cells.maxWith(compareBy({ it.row }, { -it.col }))
            four != null -> {
                val type = if (four.kind == Kind.HORIZONTAL) SpecialType.ROCKET_H else SpecialType.ROCKET_V
                type to four.cells[1]
            }
            else -> null to null
        }
        if (special == null) return MatchGroup(cells, color, null, null)

        val cellSet = cells.toSet()
        fun usable(p: Pos) = p in cellSet && board[p]?.isSpecial == false && !board.isChained(p)
        val anchor = preferred.firstOrNull(::usable)
            ?: defaultAnchor?.takeIf(::usable)
            ?: cells.firstOrNull(::usable)
        return MatchGroup(cells, color, if (anchor != null) special else null, anchor)
    }
}
