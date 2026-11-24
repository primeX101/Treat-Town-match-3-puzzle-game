package com.adityamathur.treattown.core.match3

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** The six desserts. [symbol] is used by the text layout format (see [BoardParser]). */
enum class TileColor(val symbol: Char) {
    CUPCAKE('P'),   // pink
    DONUT('O'),     // orange ring
    MACARON('G'),   // green
    COOKIE('C'),    // brown round
    CHERRY('R'),    // red pair
    MUFFIN('B');    // blue muffin

    companion object {
        fun fromSymbol(symbol: Char): TileColor? = entries.firstOrNull { it.symbol == symbol }
    }
}

enum class SpecialType {
    /** Clears its whole row. Created by a horizontal 4-match. */
    ROCKET_H,

    /** Clears its whole column. Created by a vertical 4-match. */
    ROCKET_V,

    /** 3x3 blast, then a second 3x3 blast after the cascade. Created by an L or T match. */
    BOMB,

    /** Clears its 4 neighbours, then flies to a goal tile and hits it. Created by a 2x2 square. */
    KITE,

    /** Swap with a tile to clear every tile of that colour. Created by a 5-match. */
    RAINBOW;

    val isRocket: Boolean get() = this == ROCKET_H || this == ROCKET_V
}

@Serializable
data class Pos(val row: Int, val col: Int) {
    fun isAdjacentTo(other: Pos): Boolean = abs(row - other.row) + abs(col - other.col) == 1

    fun neighbours(): List<Pos> =
        listOf(Pos(row - 1, col), Pos(row + 1, col), Pos(row, col - 1), Pos(row, col + 1))

    override fun toString(): String = "($row,$col)"
}

/**
 * A tile on the board. [id] is unique for the lifetime of an engine so the renderer can
 * follow a tile through swaps, falls and shuffles.
 *
 * Every tile has a colour except a Rainbow Swirl. An [armed] bomb has already blasted
 * once and waits for its second blast; it never takes part in matches.
 */
@Serializable
data class Tile(
    val id: Int,
    val color: TileColor?,
    val special: SpecialType? = null,
    val armed: Boolean = false,
) {
    init {
        require((color == null) == (special == SpecialType.RAINBOW)) {
            "Only a Rainbow Swirl has no colour (id=$id, color=$color, special=$special)"
        }
    }

    val isSpecial: Boolean get() = special != null
    val isRainbow: Boolean get() = special == SpecialType.RAINBOW

    /** Colour used for matching. Rainbows and armed bombs never match. */
    val matchColor: TileColor? get() = if (armed) null else color
}

/** A swap the player could make. */
data class Move(val a: Pos, val b: Pos)
