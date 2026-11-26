package com.adityamathur.treattown.core.match3

/**
 * Text layout format used by level files, tests, the level editor and debug logs.
 *
 * One line per row, cells separated by whitespace. A cell is a base token plus optional
 * `/` modifiers:
 * - `P O G C R B` dessert colours (Cupcake, Donut, Macaron, Cookie, Cherry, Blueberry Muffin)
 * - colour + `h`/`v`/`b`/`k` a special of that colour: rocket (horizontal/vertical), bomb, kite
 * - `*` Rainbow Swirl, `@` gift box
 * - `.` playable cell (empty in tests; a random dessert in level files)
 * - `#` hole (not part of the board)
 * - `X1`..`X3` crate with 1–3 layers (`X` = 1), `~` syrup, `J1`..`J5` cookie jar (`J` = 3)
 * - modifiers: `/L` chain on the tile, `/F1` or `/F2` frosting under the cell
 *
 * Example: `P/L` a chained cupcake, `./F2` double frosting under a random tile.
 */
object BoardParser {
    const val HOLE = "#"
    const val EMPTY = "."
    const val RAINBOW = "*"
    const val GIFT = "@"
    const val SYRUP = "~"

    fun parse(layout: String, firstId: Int = 1): Board {
        val rowsTokens = layout.trimIndent().lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.split(Regex("\\s+")) }
        require(rowsTokens.isNotEmpty()) { "Layout is empty" }
        val cols = rowsTokens.first().size
        require(rowsTokens.all { it.size == cols }) { "Every row needs $cols cells" }

        val rows = rowsTokens.size
        val mask = BooleanArray(rows * cols) { i -> rowsTokens[i / cols][i % cols] != HOLE }
        val board = Board(rows, cols, mask)
        var id = firstId
        rowsTokens.forEachIndexed { r, tokens ->
            tokens.forEachIndexed { c, token ->
                if (token == HOLE) return@forEachIndexed
                val p = Pos(r, c)
                val parts = token.split('/')
                val base = parts.first()
                parseBlocker(base)?.let { board.setBlocker(p, it) }
                    ?: parseTile(base, id)?.let {
                        board[p] = it
                        id++
                    }
                for (mod in parts.drop(1)) {
                    when {
                        mod == "L" -> board.setChained(p, true)
                        mod.startsWith("F") -> board.setFrosting(p, mod.drop(1).ifEmpty { "1" }.toInt())
                        else -> throw IllegalArgumentException("Unknown modifier '/$mod' in '$token'")
                    }
                }
            }
        }
        return board
    }

    fun format(board: Board): String = (0 until board.rows).joinToString("\n") { r ->
        (0 until board.cols).joinToString(" ") { c -> cellToken(board, Pos(r, c)) }
    }

    fun cellToken(board: Board, p: Pos): String {
        if (!board.isPlayable(p)) return HOLE
        val base = board.blocker(p)?.let(::blockerToken) ?: board[p]?.let(::token) ?: EMPTY
        val chain = if (board.isChained(p)) "/L" else ""
        val frost = board.frosting(p).let { if (it > 0) "/F$it" else "" }
        return base + chain + frost
    }

    fun token(tile: Tile): String {
        if (tile.gift) return GIFT
        if (tile.isRainbow) return RAINBOW
        val suffix = when (tile.special) {
            null -> ""
            SpecialType.ROCKET_H -> "h"
            SpecialType.ROCKET_V -> "v"
            SpecialType.BOMB -> "b"
            SpecialType.KITE -> "k"
            SpecialType.RAINBOW -> error("unreachable")
        }
        return "${tile.color!!.symbol}$suffix"
    }

    private fun blockerToken(b: Blocker): String = when (b.type) {
        ObstacleType.CRATE -> "X${b.layers}"
        ObstacleType.SYRUP -> SYRUP
        ObstacleType.COOKIE_JAR -> "J${b.layers}"
        else -> error("not a blocker")
    }

    private fun parseBlocker(token: String): Blocker? = when {
        token == SYRUP -> Blocker(ObstacleType.SYRUP, 1)
        token.matches(Regex("X[1-3]?")) -> Blocker(ObstacleType.CRATE, token.drop(1).ifEmpty { "1" }.toInt())
        token.matches(Regex("J[1-5]?")) -> Blocker(ObstacleType.COOKIE_JAR, token.drop(1).ifEmpty { "3" }.toInt())
        else -> null
    }

    private fun parseTile(token: String, id: Int): Tile? = when (token) {
        EMPTY -> null
        RAINBOW -> Tile(id, null, SpecialType.RAINBOW)
        GIFT -> Tile(id, null, gift = true)
        else -> {
            require(token.length <= 2) { "Bad cell token '$token'" }
            val color = requireNotNull(TileColor.fromSymbol(token[0])) { "Unknown colour in '$token'" }
            val special = when (token.getOrNull(1)) {
                null -> null
                'h' -> SpecialType.ROCKET_H
                'v' -> SpecialType.ROCKET_V
                'b' -> SpecialType.BOMB
                'k' -> SpecialType.KITE
                else -> throw IllegalArgumentException("Unknown special in '$token'")
            }
            Tile(id, color, special)
        }
    }
}
