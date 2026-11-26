package com.adityamathur.treattown.feature.game.render

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.feature.game.render.ObstaclePainter.drawObstacle
import com.adityamathur.treattown.core.match3.Tile
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawDessert
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawSpecial
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawSymbol

/**
 * Pre-renders every tile look once per cell size, so a frame only blits bitmaps.
 * (6 colours x 5 looks + rainbow = 31 small bitmaps.)
 *
 * Replaceable art: if `assets/art/tiles/<name>.png` exists (cupcake, donut, macaron,
 * cookie, cherry, muffin) it is used instead of the shape-drawn placeholder.
 */
class TileSprites(
    private val px: Int,
    private val density: Density,
    private val assets: AssetManager?,
    /** Colour-blind mode: every dessert also carries a symbol. */
    private val symbols: Boolean = false,
) {

    private val cache = HashMap<Long, ImageBitmap>()
    private val customArt: Map<TileColor, ImageBitmap> by lazy { loadCustomArt() }

    fun get(tile: Tile): ImageBitmap {
        if (tile.gift) return obstacle(ObstacleType.GIFT_BOX, 1)
        val key = (tile.color?.ordinal ?: 9).toLong() * 16 + (tile.special?.ordinal ?: 8)
        return cache.getOrPut(key) { render(tile.color, tile.special) }
    }

    /** Obstacle art, cached per type and layer count. */
    fun obstacle(type: ObstacleType, layers: Int): ImageBitmap =
        cache.getOrPut(1_000L + type.ordinal * 10L + layers) {
            val image = ImageBitmap(px, px)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat())) {
                drawObstacle(type, layers)
            }
            image
        }

    private fun render(color: TileColor?, special: SpecialType?): ImageBitmap {
        val image = ImageBitmap(px, px)
        val canvas = Canvas(image)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(px.toFloat(), px.toFloat())) {
            if (color != null && special != SpecialType.RAINBOW) {
                val custom = customArt[color]
                val inner = if (special == SpecialType.BOMB) 0.8f else 1f
                scale(inner, Offset(px / 2f, px / 2f)) {
                    if (custom != null) {
                        drawImage(custom, dstSize = IntSize(px, px), dstOffset = IntOffset.Zero)
                    } else {
                        drawDessert(color)
                    }
                }
            }
            if (special != null) drawSpecial(special, color)
            if (symbols && color != null && special != SpecialType.RAINBOW) drawSymbol(color)
        }
        return image
    }

    private fun loadCustomArt(): Map<TileColor, ImageBitmap> {
        val am = assets ?: return emptyMap()
        val names = mapOf(
            TileColor.CUPCAKE to "cupcake", TileColor.DONUT to "donut", TileColor.MACARON to "macaron",
            TileColor.COOKIE to "cookie", TileColor.CHERRY to "cherry", TileColor.MUFFIN to "muffin",
        )
        val available = runCatching { am.list("art/tiles")?.toSet() }.getOrNull().orEmpty()
        return names.mapNotNull { (color, name) ->
            if ("$name.png" !in available) return@mapNotNull null
            runCatching {
                am.open("art/tiles/$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
            }.getOrNull()?.let { color to it }
        }.toMap()
    }
}
