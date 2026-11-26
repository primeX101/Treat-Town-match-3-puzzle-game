package com.adityamathur.treattown.feature.meta.town

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.adityamathur.treattown.core.data.Chapter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Grey = Color(0xFFB8AEA6)
private val DarkGrey = Color(0xFF8C8079)

/**
 * The district scene. Every restoration task changes one part of the picture from its
 * broken look to its restored look. [pop] (0..1) animates the task restored just now.
 * Placeholder art drawn with shapes; replaceable later.
 */
@Composable
fun TownScene(chapter: Chapter, done: Set<String>, popTask: String?, pop: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val ctx = SceneCtx(this, done, popTask, pop)
        when (chapter) {
            Chapter.BAKERY_STREET -> ctx.bakeryStreet()
            Chapter.CHOCOLATE_HARBOR -> ctx.chocolateHarbor()
        }
    }
}

private class SceneCtx(val d: DrawScope, val done: Set<String>, val popTask: String?, val pop: Float) {
    val w = d.size.width
    val h = d.size.height
    fun x(f: Float) = w * f
    fun y(f: Float) = h * f
    fun has(id: String) = id in done

    /** Draws [block] for task [id], bouncing in if it was just restored. */
    fun part(id: String, pivot: Offset, block: DrawScope.(Boolean) -> Unit) {
        val restored = has(id)
        if (restored && id == popTask && pop < 1f) {
            val s = if (pop < 0.6f) pop / 0.6f * 1.15f else 1.15f - 0.15f * ((pop - 0.6f) / 0.4f)
            d.scale(s, pivot) { block(true) }
            sparkle(pivot)
        } else {
            d.block(restored)
        }
    }

    fun sparkle(c: Offset) {
        val r = w * 0.12f * pop
        for (i in 0 until 8) {
            val a = i * PI.toFloat() / 4f
            d.drawCircle(Color(0xFFFFE066).copy(alpha = 1f - pop), radius = w * 0.012f, center = Offset(c.x + cos(a) * r, c.y + sin(a) * r))
        }
    }

    // ------------------------------------------------------------- Bakery Street

    fun bakeryStreet() = with(d) {
        val bright = done.size >= 6
        drawRect(Brush.verticalGradient(if (bright) listOf(Color(0xFFBFE6FF), Color(0xFFFFF1DA)) else listOf(Color(0xFFD7D3D0), Color(0xFFEDE6E0))))
        // Hills.
        drawOval(if (bright) Color(0xFFBEE7B8) else Color(0xFFCFCBC4), topLeft = Offset(x(-0.2f), y(0.42f)), size = Size(x(0.8f), y(0.4f)))
        drawOval(if (bright) Color(0xFFA9DDA2) else Color(0xFFC4BFB8), topLeft = Offset(x(0.45f), y(0.45f)), size = Size(x(0.8f), y(0.4f)))

        part("bakery_path", Offset(x(0.5f), y(0.85f))) { ok ->
            drawRect(if (ok) Color(0xFFE8D3B8) else Color(0xFFBBA58E), topLeft = Offset(0f, y(0.72f)), size = Size(w, y(0.28f)))
            if (ok) {
                for (r in 0 until 3) for (c in 0 until 12) {
                    drawRoundRect(Color(0xFFD9BE9C), topLeft = Offset(x(c / 12f + (r % 2) * 0.04f), y(0.75f + r * 0.08f)), size = Size(x(0.07f), y(0.05f)), cornerRadius = CornerRadius(x(0.01f)))
                }
            }
        }
        part("bakery_tree", Offset(x(0.1f), y(0.5f))) { ok ->
            drawRect(Color(0xFF8A5528), topLeft = Offset(x(0.085f), y(0.45f)), size = Size(x(0.03f), y(0.28f)))
            if (ok) {
                drawCircle(Color(0xFF6CC17A), radius = x(0.09f), center = Offset(x(0.1f), y(0.4f)))
                for ((dx, dy) in listOf(-0.04f to -0.02f, 0.03f to -0.05f, 0.04f to 0.02f, -0.02f to 0.04f)) {
                    drawCircle(Color(0xFFFF9CC3), radius = x(0.012f), center = Offset(x(0.1f + dx), y(0.4f + dy)))
                }
            } else {
                drawLine(Color(0xFF8A5528), Offset(x(0.1f), y(0.47f)), Offset(x(0.05f), y(0.38f)), x(0.01f))
                drawLine(Color(0xFF8A5528), Offset(x(0.1f), y(0.5f)), Offset(x(0.15f), y(0.4f)), x(0.01f))
            }
        }
        part("bakery_walls", Offset(x(0.45f), y(0.5f))) { ok ->
            drawRect(if (ok) Color(0xFFFFC2D6) else Grey, topLeft = Offset(x(0.22f), y(0.3f)), size = Size(x(0.46f), y(0.43f)))
            // Roof.
            val roof = Path().apply { moveTo(x(0.19f), y(0.31f)); lineTo(x(0.45f), y(0.12f)); lineTo(x(0.71f), y(0.31f)); close() }
            drawPath(roof, if (ok) Color(0xFFB9783F) else DarkGrey)
            if (!ok) {
                drawLine(DarkGrey, Offset(x(0.3f), y(0.35f)), Offset(x(0.36f), y(0.45f)), x(0.006f))
                drawLine(DarkGrey, Offset(x(0.58f), y(0.5f)), Offset(x(0.62f), y(0.6f)), x(0.006f))
            }
        }
        part("bakery_open", Offset(x(0.45f), y(0.6f))) { ok ->
            // Windows and door.
            for (wx in listOf(0.27f, 0.55f)) {
                drawRoundRect(if (ok) Color(0xFFFFE9A8) else Color(0xFF6E6560), topLeft = Offset(x(wx), y(0.42f)), size = Size(x(0.1f), y(0.12f)), cornerRadius = CornerRadius(x(0.01f)))
                if (!ok) {
                    drawLine(Color(0xFFA07A55), Offset(x(wx - 0.01f), y(0.43f)), Offset(x(wx + 0.11f), y(0.53f)), x(0.012f))
                    drawLine(Color(0xFFA07A55), Offset(x(wx + 0.11f), y(0.43f)), Offset(x(wx - 0.01f), y(0.53f)), x(0.012f))
                }
            }
            drawRoundRect(if (ok) Color(0xFF8A5528) else Color(0xFF5E4A40), topLeft = Offset(x(0.41f), y(0.52f)), size = Size(x(0.09f), y(0.21f)), cornerRadius = CornerRadius(x(0.02f)))
            if (ok) {
                drawRoundRect(Color(0xFFFFE9A8), topLeft = Offset(x(0.44f), y(0.54f)), size = Size(x(0.06f), y(0.19f)))
                // Steam from the chimney.
                for (i in 0 until 3) drawCircle(Color.White.copy(alpha = 0.7f), radius = x(0.02f + i * 0.006f), center = Offset(x(0.58f + i * 0.02f), y(0.12f - i * 0.04f)))
            }
            drawRect(if (ok) Color(0xFFB9783F) else DarkGrey, topLeft = Offset(x(0.55f), y(0.14f)), size = Size(x(0.04f), y(0.1f)))
        }
        part("bakery_awning", Offset(x(0.45f), y(0.37f))) { ok ->
            if (ok) {
                for (i in 0 until 8) {
                    drawRect(if (i % 2 == 0) Color(0xFFE85D8F) else Color.White, topLeft = Offset(x(0.21f + i * 0.06f), y(0.33f)), size = Size(x(0.06f), y(0.07f)))
                    drawCircle(if (i % 2 == 0) Color(0xFFE85D8F) else Color.White, radius = x(0.03f), center = Offset(x(0.24f + i * 0.06f), y(0.4f)))
                }
            } else {
                drawLine(DarkGrey, Offset(x(0.22f), y(0.34f)), Offset(x(0.5f), y(0.37f)), x(0.012f))
            }
        }
        part("bakery_sign", Offset(x(0.45f), y(0.26f))) { ok ->
            drawLine(Color(0xFF5E4A40), Offset(x(0.4f), y(0.21f)), Offset(x(0.4f), y(0.24f)), x(0.004f))
            drawLine(Color(0xFF5E4A40), Offset(x(0.5f), y(0.21f)), Offset(x(0.5f), y(0.24f)), x(0.004f))
            if (ok) {
                drawRoundRect(Color(0xFFFFF4E0), topLeft = Offset(x(0.37f), y(0.235f)), size = Size(x(0.16f), y(0.07f)), cornerRadius = CornerRadius(x(0.015f)))
                drawCircle(Color(0xFFE85D8F), radius = x(0.02f), center = Offset(x(0.45f), y(0.265f)))
                drawCircle(Color(0xFFE3243B), radius = x(0.006f), center = Offset(x(0.45f), y(0.245f)))
            } else {
                drawRect(Color(0xFFA08B7A), topLeft = Offset(x(0.38f), y(0.24f)), size = Size(x(0.14f), y(0.05f)))
            }
        }
        part("bakery_flowers", Offset(x(0.33f), y(0.72f))) { ok ->
            for (px in listOf(0.3f, 0.53f)) {
                drawRoundRect(Color(0xFFC6603A), topLeft = Offset(x(px), y(0.67f)), size = Size(x(0.06f), y(0.06f)), cornerRadius = CornerRadius(x(0.01f)))
                if (ok) {
                    for ((dx, c) in listOf(0.01f to Color(0xFFFF6FA5), 0.03f to Color(0xFFFFE066), 0.05f to Color(0xFF4F7FE8))) {
                        drawCircle(c, radius = x(0.012f), center = Offset(x(px + dx), y(0.655f)))
                    }
                }
            }
        }
        part("bakery_bench", Offset(x(0.8f), y(0.72f))) { ok ->
            val c = if (ok) Color(0xFF4F7FE8) else Grey
            drawRect(c, topLeft = Offset(x(0.72f), y(0.69f)), size = Size(x(0.16f), y(0.025f)))
            if (ok) drawRect(c, topLeft = Offset(x(0.72f), y(0.64f)), size = Size(x(0.16f), y(0.02f)))
            drawRect(DarkGrey, topLeft = Offset(x(0.735f), y(0.71f)), size = Size(x(0.01f), y(0.04f)))
            drawRect(DarkGrey, topLeft = Offset(x(0.855f), y(0.71f)), size = Size(x(0.01f), y(0.04f)))
        }
        part("bakery_fountain", Offset(x(0.82f), y(0.55f))) { ok ->
            drawOval(if (ok) Color(0xFFD5D9E2) else DarkGrey, topLeft = Offset(x(0.74f), y(0.55f)), size = Size(x(0.16f), y(0.07f)))
            drawRect(if (ok) Color(0xFFD5D9E2) else DarkGrey, topLeft = Offset(x(0.81f), y(0.46f)), size = Size(x(0.02f), y(0.1f)))
            if (ok) {
                for (sx in listOf(-1f, 1f)) {
                    drawArc(Color(0xFF5BB8F5), if (sx < 0) 180f else 270f, 90f, false, topLeft = Offset(x(0.82f) + sx * x(0.06f) - x(0.06f), y(0.45f)), size = Size(x(0.12f), y(0.16f)), style = Stroke(x(0.008f)))
                }
                drawOval(Color(0xFF8FD3FF), topLeft = Offset(x(0.755f), y(0.56f)), size = Size(x(0.13f), y(0.04f)))
            }
        }
        part("bakery_lamps", Offset(x(0.15f), y(0.6f))) { ok ->
            for (lx in listOf(0.17f, 0.7f)) {
                drawRect(Color(0xFF3B2A4A), topLeft = Offset(x(lx), y(0.48f)), size = Size(x(0.012f), y(0.25f)))
                drawCircle(if (ok) Color(0xFFFFE066) else Color(0xFF6E6560), radius = x(0.022f), center = Offset(x(lx + 0.006f), y(0.47f)))
                if (ok) drawCircle(Color(0xFFFFE066).copy(alpha = 0.3f), radius = x(0.05f), center = Offset(x(lx + 0.006f), y(0.47f)))
            }
        }
        part("bakery_lights", Offset(x(0.5f), y(0.08f))) { ok ->
            if (ok) {
                val path = Path().apply { moveTo(0f, y(0.06f)); quadraticTo(x(0.5f), y(0.2f), w, y(0.06f)) }
                drawPath(path, Color(0xFF5E4A40), style = Stroke(x(0.004f)))
                val colors = listOf(Color(0xFFFF6FA5), Color(0xFFFFE066), Color(0xFF5CCB7A), Color(0xFF4F7FE8))
                for (i in 1 until 14) {
                    val t = i / 14f
                    val px = w * t
                    val py = y(0.06f) + (y(0.2f) - y(0.06f)) * 2 * t * (1 - t) * 1f
                    drawCircle(colors[i % 4], radius = x(0.012f), center = Offset(px, py + y(0.015f)))
                }
            }
        }
        part("bakery_rubble", Offset(x(0.5f), y(0.8f))) { ok ->
            if (!ok) {
                for ((rx, rr) in listOf(0.2f to 0.04f, 0.27f to 0.03f, 0.62f to 0.05f, 0.9f to 0.035f)) {
                    drawCircle(DarkGrey, radius = x(rr), center = Offset(x(rx), y(0.82f)))
                    drawCircle(Grey, radius = x(rr * 0.7f), center = Offset(x(rx + 0.015f), y(0.8f)))
                }
            }
        }
    }

    // ------------------------------------------------------------- Chocolate Harbor

    fun chocolateHarbor() = with(d) {
        val bright = done.size >= 6
        drawRect(Brush.verticalGradient(if (bright) listOf(Color(0xFFFFD9B8), Color(0xFFBFE6FF)) else listOf(Color(0xFFB9B4B0), Color(0xFFD7D3D0))))
        part("harbor_water", Offset(x(0.5f), y(0.8f))) { ok ->
            drawRect(if (ok) Color(0xFF4FC3D9) else Color(0xFF8C8F7A), topLeft = Offset(0f, y(0.6f)), size = Size(w, y(0.4f)))
            if (ok) for (i in 0 until 6) {
                drawArc(Color.White.copy(alpha = 0.6f), 200f, 140f, false, topLeft = Offset(x(i * 0.17f + 0.02f), y(0.7f + (i % 2) * 0.1f)), size = Size(x(0.1f), y(0.05f)), style = Stroke(x(0.006f), cap = StrokeCap.Round))
            }
        }
        part("harbor_lighthouse", Offset(x(0.85f), y(0.35f))) { ok ->
            val tower = Path().apply { moveTo(x(0.8f), y(0.6f)); lineTo(x(0.83f), y(0.2f)); lineTo(x(0.89f), y(0.2f)); lineTo(x(0.92f), y(0.6f)); close() }
            drawPath(tower, if (ok) Color.White else Grey)
            if (ok) for (i in 0 until 3) drawRect(Color(0xFFE3243B), topLeft = Offset(x(0.815f + i * 0.005f), y(0.28f + i * 0.11f)), size = Size(x(0.09f - i * 0.01f), y(0.04f)))
            drawRect(if (ok) Color(0xFF3B2A4A) else DarkGrey, topLeft = Offset(x(0.825f), y(0.15f)), size = Size(x(0.07f), y(0.06f)))
        }
        part("harbor_beacon", Offset(x(0.86f), y(0.18f))) { ok ->
            if (ok) {
                drawCircle(Color(0xFFFFE066), radius = x(0.02f), center = Offset(x(0.86f), y(0.18f)))
                val beam = Path().apply { moveTo(x(0.86f), y(0.18f)); lineTo(x(0.4f), y(0.08f)); lineTo(x(0.4f), y(0.24f)); close() }
                drawPath(beam, Color(0xFFFFE066).copy(alpha = 0.35f))
            }
        }
        part("harbor_shop", Offset(x(0.25f), y(0.4f))) { ok ->
            drawRect(if (ok) Color(0xFF8A5528) else Grey, topLeft = Offset(x(0.08f), y(0.28f)), size = Size(x(0.32f), y(0.32f)))
            val roof = Path().apply { moveTo(x(0.05f), y(0.29f)); lineTo(x(0.24f), y(0.12f)); lineTo(x(0.43f), y(0.29f)); close() }
            drawPath(roof, if (ok) Color(0xFFFF9CC3) else DarkGrey)
            if (ok) for (i in 0 until 6) drawCircle(Color(0xFF6B4226), radius = x(0.018f), center = Offset(x(0.1f + i * 0.055f), y(0.3f)))
            drawRoundRect(if (ok) Color(0xFFFFE9A8) else Color(0xFF6E6560), topLeft = Offset(x(0.13f), y(0.38f)), size = Size(x(0.08f), y(0.1f)), cornerRadius = CornerRadius(x(0.01f)))
            drawRoundRect(if (ok) Color(0xFFE85D8F) else Color(0xFF5E4A40), topLeft = Offset(x(0.27f), y(0.42f)), size = Size(x(0.08f), y(0.18f)), cornerRadius = CornerRadius(x(0.02f)))
        }
        part("harbor_pier", Offset(x(0.55f), y(0.62f))) { ok ->
            drawRect(if (ok) Color(0xFFC68B4F) else Color(0xFF8C7A6A), topLeft = Offset(x(0.38f), y(0.58f)), size = Size(x(0.42f), y(0.05f)))
            for (i in 0 until 5) {
                val px = 0.4f + i * 0.095f
                if (ok || i % 2 == 0) drawRect(Color(0xFF6B4226), topLeft = Offset(x(px), y(0.6f)), size = Size(x(0.015f), y(0.12f)))
            }
            if (!ok) drawRect(Color(0xFF8C8F7A), topLeft = Offset(x(0.52f), y(0.58f)), size = Size(x(0.08f), y(0.05f)))
        }
        part("harbor_lanterns", Offset(x(0.6f), y(0.52f))) { ok ->
            if (ok) for (i in 0 until 4) {
                val px = x(0.42f + i * 0.11f)
                drawLine(Color(0xFF3B2A4A), Offset(px, y(0.58f)), Offset(px, y(0.48f)), x(0.004f))
                drawRoundRect(Color(0xFFFFB84D), topLeft = Offset(px - x(0.015f), y(0.47f)), size = Size(x(0.03f), y(0.04f)), cornerRadius = CornerRadius(x(0.008f)))
            }
        }
        part("harbor_crates", Offset(x(0.72f), y(0.53f))) { ok ->
            val c = if (ok) Color(0xFFD9A66B) else Grey
            if (ok) {
                for ((cx, cy) in listOf(0.66f to 0.52f, 0.7f to 0.52f, 0.68f to 0.48f)) {
                    drawRect(c, topLeft = Offset(x(cx), y(cy)), size = Size(x(0.04f), y(0.06f)))
                    drawRect(Color(0xFF8A5528), topLeft = Offset(x(cx), y(cy)), size = Size(x(0.04f), y(0.06f)), style = Stroke(x(0.004f)))
                }
            } else {
                drawRect(c, topLeft = Offset(x(0.6f), y(0.54f)), size = Size(x(0.04f), y(0.04f)))
                drawRect(c, topLeft = Offset(x(0.72f), y(0.55f)), size = Size(x(0.03f), y(0.03f)))
            }
        }
        part("harbor_boat", Offset(x(0.25f), y(0.78f))) { ok ->
            val hull = Path().apply { moveTo(x(0.1f), y(0.74f)); lineTo(x(0.4f), y(0.74f)); lineTo(x(0.35f), y(0.84f)); lineTo(x(0.15f), y(0.84f)); close() }
            drawPath(hull, if (ok) Color(0xFFE85D8F) else Color(0xFF6E6560))
            if (ok) drawRect(Color.White, topLeft = Offset(x(0.12f), y(0.76f)), size = Size(x(0.26f), y(0.015f)))
            drawRect(Color(0xFF6B4226), topLeft = Offset(x(0.245f), y(0.6f)), size = Size(x(0.008f), y(0.14f)))
        }
        part("harbor_sail", Offset(x(0.27f), y(0.66f))) { ok ->
            if (ok) {
                val sail = Path().apply { moveTo(x(0.255f), y(0.6f)); lineTo(x(0.36f), y(0.72f)); lineTo(x(0.255f), y(0.72f)); close() }
                drawPath(sail, Color.White)
                drawLine(Color(0xFFFF9CC3), Offset(x(0.265f), y(0.68f)), Offset(x(0.33f), y(0.69f)), x(0.008f))
            }
        }
        part("harbor_flags", Offset(x(0.24f), y(0.1f))) { ok ->
            if (ok) {
                drawLine(Color(0xFF5E4A40), Offset(x(0.05f), y(0.08f)), Offset(x(0.43f), y(0.12f)), x(0.004f))
                val colors = listOf(Color(0xFFFF6FA5), Color(0xFFFFE066), Color(0xFF5CCB7A), Color(0xFF4F7FE8))
                for (i in 0 until 7) {
                    val fx = x(0.07f + i * 0.05f)
                    val fy = y(0.082f + i * 0.0055f)
                    drawPath(Path().apply { moveTo(fx, fy); lineTo(fx + x(0.035f), fy + y(0.004f)); lineTo(fx + x(0.017f), fy + y(0.05f)); close() }, colors[i % 4])
                }
            }
        }
        part("harbor_cafe", Offset(x(0.6f), y(0.42f))) { ok ->
            if (ok) {
                drawLine(Color(0xFF8A8F9C), Offset(x(0.6f), y(0.36f)), Offset(x(0.6f), y(0.56f)), x(0.006f))
                drawArc(Color(0xFF5CCB7A), 180f, 180f, true, topLeft = Offset(x(0.53f), y(0.32f)), size = Size(x(0.14f), y(0.1f)))
                drawOval(Color.White, topLeft = Offset(x(0.565f), y(0.5f)), size = Size(x(0.07f), y(0.025f)))
            }
        }
        part("harbor_fountain", Offset(x(0.5f), y(0.88f))) { ok ->
            drawOval(if (ok) Color(0xFFD5D9E2) else DarkGrey, topLeft = Offset(x(0.44f), y(0.86f)), size = Size(x(0.14f), y(0.06f)))
            drawOval(if (ok) Color(0xFFD5D9E2) else DarkGrey, topLeft = Offset(x(0.47f), y(0.81f)), size = Size(x(0.08f), y(0.04f)))
            if (ok) {
                drawOval(Color(0xFF6B4226), topLeft = Offset(x(0.455f), y(0.865f)), size = Size(x(0.11f), y(0.035f)))
                for (dx in listOf(0.48f, 0.51f, 0.54f)) drawLine(Color(0xFF6B4226), Offset(x(dx), y(0.83f)), Offset(x(dx), y(0.87f)), x(0.008f), StrokeCap.Round)
            }
        }
    }
}
