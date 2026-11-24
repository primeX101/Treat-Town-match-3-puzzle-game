package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.Assertions.assertTrue

val ALL_COLOURS = EngineConfig(TileColor.entries)

private const val PATTERN = "POGCRB"

/** Colour symbol of the match-free background pattern at [p]. */
fun baseSymbol(p: Pos): Char = PATTERN[(p.col + 2 * p.row) % 6]

/**
 * A match-free board: colour(r, c) = PATTERN[(c + 2r) mod 6]. Rows hold 6 distinct
 * colours in a row and columns cycle through 3, so nothing lines up. [overrides] put
 * specific tokens (see [BoardParser]) on top.
 */
fun patternBoard(rows: Int = 7, cols: Int = 7, overrides: Map<Pos, String> = emptyMap()): Board {
    val layout = (0 until rows).joinToString("\n") { r ->
        (0 until cols).joinToString(" ") { c -> overrides[Pos(r, c)] ?: baseSymbol(Pos(r, c)).toString() }
    }
    return BoardParser.parse(layout).also {
        assertTrue(MatchFinder.findGroups(it).isEmpty(), "Test board has a ready-made match:\n$it")
    }
}

/** Keeps the pattern colour and adds a special suffix (h, v, b, k). */
fun special(p: Pos, suffix: Char): Pair<Pos, String> = p to "${baseSymbol(p)}$suffix"

fun engineOf(board: Board, seed: Long = 1L, config: EngineConfig = ALL_COLOURS) =
    Match3Engine.fromBoard(board, config, seed)

inline fun <reified T : BoardEvent> MoveResult.eventsOf(): List<T> = events.filterIsInstance<T>()

fun MoveResult.activations(): List<BoardEvent.SpecialActivated> = eventsOf()

fun MoveResult.clearedAt(depth: Int): List<ClearedTile> =
    eventsOf<BoardEvent.TilesCleared>().filter { it.depth == depth }.flatMap { it.tiles }

fun MoveResult.clearedPositionsAt(depth: Int): Set<Pos> = clearedAt(depth).map { it.pos }.toSet()

fun MoveResult.allClearedIds(): Set<Int> =
    eventsOf<BoardEvent.TilesCleared>().flatMap { it.tiles }.map { it.tile.id }.toSet()

fun Board.allPositions(): List<Pos> = playablePositions

fun Board.idsWhere(predicate: (Tile) -> Boolean): Set<Int> =
    playablePositions.mapNotNull { this[it] }.filter(predicate).map { it.id }.toSet()

fun rowPositions(row: Int, cols: Int = 7) = (0 until cols).map { Pos(row, it) }

fun colPositions(col: Int, rows: Int = 7) = (0 until rows).map { Pos(it, col) }
