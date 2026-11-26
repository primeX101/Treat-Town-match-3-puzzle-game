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
 * Every tile has a colour except a Rainbow Swirl and a [gift] box. An [armed] bomb has
 * already blasted once and waits for its second blast; it never takes part in matches.
 * A gift box falls like a tile, never matches, and leaves the board at the bottom row.
 */
@Serializable
data class Tile(
    val id: Int,
    val color: TileColor?,
    val special: SpecialType? = null,
    val armed: Boolean = false,
    val gift: Boolean = false,
) {
    init {
        require((color == null) == (special == SpecialType.RAINBOW || gift)) {
            "Only a Rainbow Swirl or a gift box has no colour (id=$id, color=$color, special=$special)"
        }
        require(!gift || special == null) { "A gift box cannot be special" }
    }

    val isSpecial: Boolean get() = special != null
    val isRainbow: Boolean get() = special == SpecialType.RAINBOW

    /** A plain dessert: no special, not a gift, not armed. */
    val isPlain: Boolean get() = special == null && !gift && !armed

    /** Colour used for matching. Rainbows, gifts and armed bombs never match. */
    val matchColor: TileColor? get() = if (armed || gift) null else color
}

enum class ObstacleType {
    /** 1–3 layers, fills a cell, damaged by adjacent matches and specials. */
    CRATE,

    /** Locks the tile in its cell (no swap, no fall) until that tile is matched or hit. */
    CHAIN,

    /** 1–2 layers under a tile, removed by clearing the tile on top. */
    FROSTING,

    /** Fills a cell; spreads to a neighbour on every move that did not damage any syrup. */
    SYRUP,

    /** Fills a cell; each adjacent match or hit takes a layer and drops a treat. */
    COOKIE_JAR,

    /** An item that must fall to the bottom row (BRING_DOWN goal). */
    GIFT_BOX;

    /** Obstacles that fill a whole cell (no tile there). */
    val isBlocker: Boolean get() = this == CRATE || this == SYRUP || this == COOKIE_JAR
}

/** A cell-filling obstacle (crate, syrup, cookie jar). */
@Serializable
data class Blocker(val type: ObstacleType, val layers: Int) {
    init {
        require(type.isBlocker) { "$type does not fill a cell" }
        require(layers in 1..5) { "layers must be 1–5" }
    }
}

/** A swap the player could make. */
data class Move(val a: Pos, val b: Pos)
