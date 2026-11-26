package com.adityamathur.treattown.feature.game.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.core.match3.TileColor

/**
 * Placeholder dessert art drawn with shapes and gradients (original art, no IP).
 * Each dessert has its own colour AND silhouette so it reads without colour vision.
 * Drop PNGs into assets/art/tiles/ to replace it (see [TileSprites]).
 */
object DessertPainter {

    val palette: Map<TileColor, Color> = mapOf(
        TileColor.CUPCAKE to Color(0xFFFF6FA5),
        TileColor.DONUT to Color(0xFFFF9A3C),
        TileColor.MACARON to Color(0xFF5CCB7A),
        TileColor.COOKIE to Color(0xFFB9783F),
        TileColor.CHERRY to Color(0xFFE3243B),
        TileColor.MUFFIN to Color(0xFF4F7FE8),
    )

    fun DrawScope.drawDessert(color: TileColor) {
        when (color) {
            TileColor.CUPCAKE -> cupcake()
            TileColor.DONUT -> donut()
            TileColor.MACARON -> macaron()
            TileColor.COOKIE -> cookie()
            TileColor.CHERRY -> cherries()
            TileColor.MUFFIN -> muffin()
        }
    }

    /**
     * Colour-blind mode: a white symbol on a dark badge in the bottom-right corner.
     * Cupcake heart, donut ring, macaron triangle, cookie square, cherry star, muffin diamond.
     */
    fun DrawScope.drawSymbol(color: TileColor) {
        val s = size.minDimension
        val c = Offset(s * 0.78f, s * 0.78f)
        val r = s * 0.13f
        drawCircle(Color(0xFF3B2A4A), radius = r * 1.45f, center = c)
        val white = Color.White
        when (color) {
            TileColor.CUPCAKE -> {
                val heart = Path().apply {
                    moveTo(c.x, c.y + r * 0.9f)
                    cubicTo(c.x - r * 1.6f, c.y - r * 0.2f, c.x - r * 0.6f, c.y - r * 1.3f, c.x, c.y - r * 0.35f)
                    cubicTo(c.x + r * 0.6f, c.y - r * 1.3f, c.x + r * 1.6f, c.y - r * 0.2f, c.x, c.y + r * 0.9f)
                    close()
                }
                drawPath(heart, white)
            }
            TileColor.DONUT -> drawCircle(white, radius = r * 0.75f, center = c, style = Stroke(r * 0.4f))
            TileColor.MACARON -> drawPath(
                Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r * 0.95f, c.y + r * 0.7f)
                    lineTo(c.x - r * 0.95f, c.y + r * 0.7f)
                    close()
                },
                white,
            )
            TileColor.COOKIE -> drawRect(white, topLeft = Offset(c.x - r * 0.75f, c.y - r * 0.75f), size = Size(r * 1.5f, r * 1.5f))
            TileColor.CHERRY -> drawPath(
                Path().apply {
                    for (i in 0 until 10) {
                        val a = -Math.PI / 2 + i * Math.PI / 5
                        val rr = if (i % 2 == 0) r * 1.05f else r * 0.45f
                        val x = c.x + (rr * kotlin.math.cos(a)).toFloat()
                        val y = c.y + (rr * kotlin.math.sin(a)).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                },
                white,
            )
            TileColor.MUFFIN -> drawPath(
                Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r * 0.8f, c.y)
                    lineTo(c.x, c.y + r)
                    lineTo(c.x - r * 0.8f, c.y)
                    close()
                },
                white,
            )
        }
    }

    /** Draws the special marker on top of (or instead of) the dessert. */
    fun DrawScope.drawSpecial(special: SpecialType, color: TileColor?) {
        val s = size.minDimension
        val base = color?.let { palette.getValue(it) } ?: Color.White
        when (special) {
            SpecialType.ROCKET_H -> rocketStripes(horizontal = true)
            SpecialType.ROCKET_V -> rocketStripes(horizontal = false)
            SpecialType.BOMB -> {
                drawCircle(Color(0xFF3B2A4A), radius = s * 0.47f, style = Stroke(s * 0.07f))
                drawCircle(Color.White.copy(alpha = 0.9f), radius = s * 0.47f, style = Stroke(s * 0.02f))
                // Fuse spark.
                val spark = Offset(s * 0.82f, s * 0.16f)
                drawLine(Color(0xFF3B2A4A), Offset(s * 0.7f, s * 0.28f), spark, s * 0.05f, StrokeCap.Round)
                drawCircle(Color(0xFFFFD447), radius = s * 0.08f, center = spark)
                drawCircle(Color.White, radius = s * 0.035f, center = spark)
            }
            SpecialType.KITE -> {
                val kite = Path().apply {
                    moveTo(s * 0.22f, s * 0.04f)
                    lineTo(s * 0.38f, s * 0.2f)
                    lineTo(s * 0.22f, s * 0.42f)
                    lineTo(s * 0.06f, s * 0.2f)
                    close()
                }
                drawPath(kite, Color.White)
                drawPath(kite, base, style = Stroke(s * 0.035f))
                drawLine(base, Offset(s * 0.22f, s * 0.04f), Offset(s * 0.22f, s * 0.42f), s * 0.02f)
                drawLine(base, Offset(s * 0.06f, s * 0.2f), Offset(s * 0.38f, s * 0.2f), s * 0.02f)
                drawLine(Color.White, Offset(s * 0.22f, s * 0.42f), Offset(s * 0.3f, s * 0.55f), s * 0.03f, StrokeCap.Round)
            }
            SpecialType.RAINBOW -> rainbowSwirl()
        }
    }

    private fun DrawScope.highlight(cx: Float, cy: Float, r: Float) {
        drawOval(Color.White.copy(alpha = 0.55f), topLeft = Offset(cx - r, cy - r * 0.6f), size = Size(r * 1.4f, r * 0.8f))
    }

    private fun DrawScope.cupcake() {
        val s = size.minDimension
        val wrapper = Path().apply {
            moveTo(s * 0.24f, s * 0.56f)
            lineTo(s * 0.76f, s * 0.56f)
            lineTo(s * 0.67f, s * 0.92f)
            lineTo(s * 0.33f, s * 0.92f)
            close()
        }
        drawPath(wrapper, Color(0xFFF7C6D6))
        for (i in 0..3) {
            val x = s * (0.33f + i * 0.11f)
            drawLine(Color(0xFFE59BB5), Offset(x, s * 0.58f), Offset(x + s * (0.01f - i * 0.01f), s * 0.9f), s * 0.025f)
        }
        val frosting = Brush.verticalGradient(listOf(Color(0xFFFF9CC3), Color(0xFFFF5C98)), startY = s * 0.15f, endY = s * 0.6f)
        drawCircle(frosting, radius = s * 0.17f, center = Offset(s * 0.32f, s * 0.5f))
        drawCircle(frosting, radius = s * 0.17f, center = Offset(s * 0.68f, s * 0.5f))
        drawCircle(frosting, radius = s * 0.22f, center = Offset(s * 0.5f, s * 0.4f))
        drawCircle(frosting, radius = s * 0.13f, center = Offset(s * 0.5f, s * 0.22f))
        drawCircle(Color(0xFFE3243B), radius = s * 0.07f, center = Offset(s * 0.5f, s * 0.1f))
        highlight(s * 0.42f, s * 0.33f, s * 0.08f)
    }

    private fun DrawScope.donut() {
        val s = size.minDimension
        val c = Offset(s / 2, s / 2)
        drawCircle(Color(0xFFE0A86B), radius = s * 0.31f, center = c, style = Stroke(s * 0.26f))
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFFFC07A), Color(0xFFFF8A1F)), center = c, radius = s * 0.44f),
            radius = s * 0.3f, center = c, style = Stroke(s * 0.2f),
        )
        val sprinkles = listOf(Color.White, Color(0xFFFF6FA5), Color(0xFF4F7FE8), Color(0xFFFFE066), Color(0xFF5CCB7A))
        for (i in 0 until 9) {
            val angle = i * 40f + 10f
            rotate(angle, c) {
                val x = s * 0.5f
                val y = s * (if (i % 2 == 0) 0.15f else 0.24f)
                drawLine(sprinkles[i % sprinkles.size], Offset(x - s * 0.03f, y), Offset(x + s * 0.03f, y), s * 0.03f, StrokeCap.Round)
            }
        }
        highlight(s * 0.36f, s * 0.26f, s * 0.07f)
    }

    private fun DrawScope.macaron() {
        val s = size.minDimension
        val shell = Brush.verticalGradient(listOf(Color(0xFF8BE3A4), Color(0xFF3FAE60)))
        val r = CornerRadius(s * 0.2f, s * 0.16f)
        drawRoundRect(shell, topLeft = Offset(s * 0.14f, s * 0.2f), size = Size(s * 0.72f, s * 0.26f), cornerRadius = r)
        drawRoundRect(Color(0xFFFFF4E0), topLeft = Offset(s * 0.17f, s * 0.43f), size = Size(s * 0.66f, s * 0.12f), cornerRadius = CornerRadius(s * 0.06f))
        drawRoundRect(shell, topLeft = Offset(s * 0.14f, s * 0.53f), size = Size(s * 0.72f, s * 0.26f), cornerRadius = r)
        // Ruffled "feet".
        for (i in 0..5) {
            drawCircle(Color(0xFF3FAE60), radius = s * 0.025f, center = Offset(s * (0.22f + i * 0.11f), s * 0.46f))
            drawCircle(Color(0xFF3FAE60), radius = s * 0.025f, center = Offset(s * (0.22f + i * 0.11f), s * 0.54f))
        }
        highlight(s * 0.35f, s * 0.28f, s * 0.08f)
    }

    private fun DrawScope.cookie() {
        val s = size.minDimension
        val c = Offset(s / 2, s / 2)
        drawCircle(Color(0xFF8A5528), radius = s * 0.41f, center = c)
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFE2A86A), Color(0xFFB9783F)), center = c.copy(y = s * 0.42f), radius = s * 0.42f),
            radius = s * 0.38f, center = c,
        )
        val chips = listOf(0.35f to 0.33f, 0.62f to 0.3f, 0.5f to 0.52f, 0.3f to 0.62f, 0.68f to 0.62f, 0.5f to 0.76f)
        chips.forEach { (x, y) -> drawCircle(Color(0xFF4A2A14), radius = s * 0.055f, center = Offset(s * x, s * y)) }
    }

    private fun DrawScope.cherries() {
        val s = size.minDimension
        val stem = Color(0xFF3F8F3A)
        drawLine(stem, Offset(s * 0.35f, s * 0.58f), Offset(s * 0.56f, s * 0.14f), s * 0.04f, StrokeCap.Round)
        drawLine(stem, Offset(s * 0.66f, s * 0.6f), Offset(s * 0.56f, s * 0.14f), s * 0.04f, StrokeCap.Round)
        drawOval(Color(0xFF5CCB7A), topLeft = Offset(s * 0.56f, s * 0.08f), size = Size(s * 0.22f, s * 0.11f))
        val fruit = Brush.radialGradient(listOf(Color(0xFFFF5A6E), Color(0xFFB5122A)), center = Offset(s * 0.4f, s * 0.62f), radius = s * 0.3f)
        drawCircle(fruit, radius = s * 0.19f, center = Offset(s * 0.34f, s * 0.68f))
        drawCircle(fruit, radius = s * 0.19f, center = Offset(s * 0.66f, s * 0.7f))
        highlight(s * 0.3f, s * 0.62f, s * 0.05f)
        highlight(s * 0.62f, s * 0.64f, s * 0.05f)
    }

    private fun DrawScope.muffin() {
        val s = size.minDimension
        val wrapper = Path().apply {
            moveTo(s * 0.18f, s * 0.6f)
            lineTo(s * 0.82f, s * 0.6f)
            lineTo(s * 0.74f, s * 0.9f)
            lineTo(s * 0.26f, s * 0.9f)
            close()
        }
        drawPath(wrapper, Color(0xFFC9DAFA))
        for (i in 0..4) {
            val x = s * (0.28f + i * 0.11f)
            drawLine(Color(0xFF9DB7EE), Offset(x, s * 0.62f), Offset(x, s * 0.88f), s * 0.025f)
        }
        drawOval(
            Brush.verticalGradient(listOf(Color(0xFF86A9F5), Color(0xFF3E6AD6))),
            topLeft = Offset(s * 0.1f, s * 0.16f), size = Size(s * 0.8f, s * 0.54f),
        )
        val berries = listOf(0.3f to 0.38f, 0.5f to 0.28f, 0.68f to 0.4f, 0.42f to 0.52f, 0.6f to 0.56f)
        berries.forEach { (x, y) -> drawCircle(Color(0xFF1F2A6B), radius = s * 0.055f, center = Offset(s * x, s * y)) }
        highlight(s * 0.32f, s * 0.26f, s * 0.07f)
    }

    private fun DrawScope.rocketStripes(horizontal: Boolean) {
        val s = size.minDimension
        val white = Color.White.copy(alpha = 0.92f)
        val dark = Color(0xFF3B2A4A).copy(alpha = 0.55f)
        for (k in listOf(0.38f, 0.62f)) {
            if (horizontal) {
                drawLine(dark, Offset(s * 0.12f, s * k), Offset(s * 0.88f, s * k), s * 0.09f, StrokeCap.Round)
                drawLine(white, Offset(s * 0.12f, s * k), Offset(s * 0.88f, s * k), s * 0.05f, StrokeCap.Round)
            } else {
                drawLine(dark, Offset(s * k, s * 0.12f), Offset(s * k, s * 0.88f), s * 0.09f, StrokeCap.Round)
                drawLine(white, Offset(s * k, s * 0.12f), Offset(s * k, s * 0.88f), s * 0.05f, StrokeCap.Round)
            }
        }
        // Arrow heads at both ends.
        val a = s * 0.1f
        val heads = if (horizontal) {
            listOf(Offset(s * 0.02f, s * 0.5f) to 1f, Offset(s * 0.98f, s * 0.5f) to -1f)
        } else {
            listOf(Offset(s * 0.5f, s * 0.02f) to 1f, Offset(s * 0.5f, s * 0.98f) to -1f)
        }
        heads.forEach { (tip, dir) ->
            val path = Path().apply {
                moveTo(tip.x, tip.y)
                if (horizontal) {
                    lineTo(tip.x + dir * a, tip.y - a * 0.8f)
                    lineTo(tip.x + dir * a, tip.y + a * 0.8f)
                } else {
                    lineTo(tip.x - a * 0.8f, tip.y + dir * a)
                    lineTo(tip.x + a * 0.8f, tip.y + dir * a)
                }
                close()
            }
            drawPath(path, white)
        }
    }

    private fun DrawScope.rainbowSwirl() {
        val s = size.minDimension
        val c = Offset(s / 2, s / 2)
        drawCircle(
            Brush.sweepGradient(
                listOf(
                    Color(0xFFFF6FA5), Color(0xFFFF9A3C), Color(0xFFFFE066), Color(0xFF5CCB7A),
                    Color(0xFF4F7FE8), Color(0xFFA66CFF), Color(0xFFFF6FA5),
                ),
                center = c,
            ),
            radius = s * 0.42f, center = c,
        )
        for (i in 0 until 4) {
            rotate(i * 90f, c) {
                drawArc(
                    Color.White.copy(alpha = 0.75f), startAngle = 0f, sweepAngle = 120f, useCenter = false,
                    topLeft = Offset(s * 0.22f, s * 0.22f), size = Size(s * 0.56f, s * 0.56f),
                    style = Stroke(s * 0.04f, cap = StrokeCap.Round),
                )
            }
        }
        drawCircle(Color.White, radius = s * 0.1f, center = c)
    }
}
