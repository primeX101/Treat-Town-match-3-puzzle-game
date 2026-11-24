package com.adityamathur.treattown.core.match3

/**
 * Text layout format used by tests, the level editor and debug logs.
 *
 * One line per row, cells separated by whitespace:
 * - `P O G C R B` dessert colours (Cupcake, Donut, Macaron, Cookie, Cherry, Blueberry Muffin)
 * - colour + `h`/`v`/`b`/`k` a special of that colour: rocket (horizontal/vertical), bomb, kite
 * - `*` Rainbow Swirl
 * - `.` empty playable cell
 * - `#` hole (not part of the board)
 */
object BoardParser {
    const val HOLE = "#"
    const val EMPTY = "."
    const val RAINBOW = "*"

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
                parseTile(token, id)?.let {
                    board[Pos(r, c)] = it
                    id++
                }
            }
        }
        return board
    }

    fun format(board: Board): String = (0 until board.rows).joinToString("\n") { r ->
        (0 until board.cols).joinToString(" ") { c ->
            val p = Pos(r, c)
            when {
                !board.isPlayable(p) -> HOLE
                else -> board[p]?.let(::token) ?: EMPTY
            }
        }
    }

    fun token(tile: Tile): String {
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

    private fun parseTile(token: String, id: Int): Tile? = when (token) {
        HOLE, EMPTY -> null
        RAINBOW -> Tile(id, null, SpecialType.RAINBOW)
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
