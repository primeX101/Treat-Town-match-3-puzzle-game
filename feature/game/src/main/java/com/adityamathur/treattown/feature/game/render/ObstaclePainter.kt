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
import com.adityamathur.treattown.core.match3.ObstacleType

/** Placeholder obstacle art (shapes and gradients, original). Each look differs in shape too. */
object ObstaclePainter {

    fun DrawScope.drawObstacle(type: ObstacleType, layers: Int) {
        when (type) {
            ObstacleType.CRATE -> crate(layers)
            ObstacleType.SYRUP -> syrup()
            ObstacleType.COOKIE_JAR -> cookieJar(layers)
            ObstacleType.FROSTING -> frosting(layers)
            ObstacleType.CHAIN -> chain()
            ObstacleType.GIFT_BOX -> gift()
        }
    }

    /** Wooden crate; more layers = more planks and darker wood. */
    private fun DrawScope.crate(layers: Int) {
        val s = size.minDimension
        val wood = when (layers) {
            1 -> Color(0xFFD9A66B)
            2 -> Color(0xFFB98348)
            else -> Color(0xFF94622F)
        }
        val dark = Color(0xFF5E3A17)
        drawRoundRect(wood, topLeft = Offset(s * 0.06f, s * 0.06f), size = Size(s * 0.88f, s * 0.88f), cornerRadius = CornerRadius(s * 0.1f))
        drawRoundRect(dark, topLeft = Offset(s * 0.06f, s * 0.06f), size = Size(s * 0.88f, s * 0.88f), cornerRadius = CornerRadius(s * 0.1f), style = Stroke(s * 0.06f))
        drawLine(dark, Offset(s * 0.14f, s * 0.14f), Offset(s * 0.86f, s * 0.86f), s * 0.06f)
        if (layers >= 2) drawLine(dark, Offset(s * 0.86f, s * 0.14f), Offset(s * 0.14f, s * 0.86f), s * 0.06f)
        if (layers >= 3) {
            drawLine(dark, Offset(s * 0.1f, s * 0.5f), Offset(s * 0.9f, s * 0.5f), s * 0.05f)
        }
        for (corner in listOf(0.16f to 0.16f, 0.84f to 0.16f, 0.16f to 0.84f, 0.84f to 0.84f)) {
            drawCircle(Color(0xFF3A2410), radius = s * 0.035f, center = Offset(s * corner.first, s * corner.second))
        }
    }

    /** Glossy caramel syrup blob. */
    private fun DrawScope.syrup() {
        val s = size.minDimension
        val blob = Path().apply {
            moveTo(s * 0.1f, s * 0.55f)
            cubicTo(s * 0.05f, s * 0.2f, s * 0.4f, s * 0.05f, s * 0.55f, s * 0.12f)
            cubicTo(s * 0.8f, s * 0.05f, s * 0.98f, s * 0.35f, s * 0.9f, s * 0.6f)
            cubicTo(s * 0.95f, s * 0.9f, s * 0.6f, s * 0.95f, s * 0.45f, s * 0.9f)
            cubicTo(s * 0.2f, s * 0.95f, s * 0.05f, s * 0.8f, s * 0.1f, s * 0.55f)
            close()
        }
        drawPath(blob, Brush.radialGradient(listOf(Color(0xFFC07A3E), Color(0xFF7A3E17)), center = Offset(s * 0.4f, s * 0.35f), radius = s * 0.6f))
        drawOval(Color.White.copy(alpha = 0.45f), topLeft = Offset(s * 0.25f, s * 0.22f), size = Size(s * 0.28f, s * 0.12f))
        drawCircle(Color.White.copy(alpha = 0.35f), radius = s * 0.04f, center = Offset(s * 0.65f, s * 0.3f))
    }

    /** Glass jar with a lid and cookies; dots on the lid show the layers left. */
    private fun DrawScope.cookieJar(layers: Int) {
        val s = size.minDimension
        drawRoundRect(Color(0xFFD7F0FF).copy(alpha = 0.9f), topLeft = Offset(s * 0.16f, s * 0.24f), size = Size(s * 0.68f, s * 0.68f), cornerRadius = CornerRadius(s * 0.16f))
        drawRoundRect(Color(0xFF7FB6D6), topLeft = Offset(s * 0.16f, s * 0.24f), size = Size(s * 0.68f, s * 0.68f), cornerRadius = CornerRadius(s * 0.16f), style = Stroke(s * 0.04f))
        for ((x, y) in listOf(0.38f to 0.66f, 0.62f to 0.7f, 0.5f to 0.48f)) {
            drawCircle(Color(0xFFC68B4F), radius = s * 0.12f, center = Offset(s * x, s * y))
            drawCircle(Color(0xFF4A2A14), radius = s * 0.025f, center = Offset(s * x, s * y))
        }
        drawRoundRect(Color(0xFFE85D8F), topLeft = Offset(s * 0.12f, s * 0.1f), size = Size(s * 0.76f, s * 0.16f), cornerRadius = CornerRadius(s * 0.06f))
        repeat(layers.coerceAtMost(5)) { i ->
            drawCircle(Color.White, radius = s * 0.03f, center = Offset(s * (0.5f + (i - (layers - 1) / 2f) * 0.1f), s * 0.18f))
        }
    }

    /** Icing under a tile; double frosting is thicker with a blue-ish tint. */
    private fun DrawScope.frosting(layers: Int) {
        val s = size.minDimension
        val color = if (layers >= 2) Color(0xFFD6ECFF) else Color(0xFFFFFFFF)
        drawRoundRect(color.copy(alpha = 0.95f), topLeft = Offset(s * 0.02f, s * 0.02f), size = Size(s * 0.96f, s * 0.96f), cornerRadius = CornerRadius(s * 0.2f))
        drawRoundRect(Color(0xFF9CC9F0), topLeft = Offset(s * 0.02f, s * 0.02f), size = Size(s * 0.96f, s * 0.96f), cornerRadius = CornerRadius(s * 0.2f), style = Stroke(s * if (layers >= 2) 0.07f else 0.035f))
        // Drips along the top edge.
        for (i in 0..3) drawCircle(Color(0xFF9CC9F0).copy(alpha = 0.6f), radius = s * 0.045f, center = Offset(s * (0.2f + i * 0.2f), s * 0.1f))
    }

    /** Two crossed chains over a tile. */
    private fun DrawScope.chain() {
        val s = size.minDimension
        val grey = Color(0xFF8A8F9C)
        val light = Color(0xFFD5D9E2)
        for (angle in listOf(45f, -45f)) {
            rotate(angle, Offset(s / 2, s / 2)) {
                for (i in -2..2) {
                    val cx = s / 2 + i * s * 0.17f
                    drawOval(grey, topLeft = Offset(cx - s * 0.1f, s / 2 - s * 0.06f), size = Size(s * 0.2f, s * 0.12f), style = Stroke(s * 0.045f))
                    drawOval(light, topLeft = Offset(cx - s * 0.1f, s / 2 - s * 0.06f), size = Size(s * 0.2f, s * 0.12f), style = Stroke(s * 0.015f))
                }
            }
        }
        drawCircle(Color(0xFFFFC83D), radius = s * 0.09f, center = Offset(s / 2, s / 2))
        drawRoundRect(Color(0xFF8A6A00), topLeft = Offset(s * 0.47f, s * 0.47f), size = Size(s * 0.06f, s * 0.08f), cornerRadius = CornerRadius(s * 0.02f))
    }

    /** Wrapped present with a ribbon and bow. */
    private fun DrawScope.gift() {
        val s = size.minDimension
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFB78CFF), Color(0xFF7B4FD6))), topLeft = Offset(s * 0.14f, s * 0.3f), size = Size(s * 0.72f, s * 0.6f), cornerRadius = CornerRadius(s * 0.08f))
        drawRoundRect(Color(0xFFA27BF0), topLeft = Offset(s * 0.1f, s * 0.24f), size = Size(s * 0.8f, s * 0.16f), cornerRadius = CornerRadius(s * 0.06f))
        drawLine(Color(0xFFFFD447), Offset(s * 0.5f, s * 0.24f), Offset(s * 0.5f, s * 0.9f), s * 0.1f)
        drawLine(Color(0xFFFFD447), Offset(s * 0.14f, s * 0.6f), Offset(s * 0.86f, s * 0.6f), s * 0.08f)
        drawOval(Color(0xFFFFD447), topLeft = Offset(s * 0.28f, s * 0.08f), size = Size(s * 0.22f, s * 0.18f), style = Stroke(s * 0.06f))
        drawOval(Color(0xFFFFD447), topLeft = Offset(s * 0.5f, s * 0.08f), size = Size(s * 0.22f, s * 0.18f), style = Stroke(s * 0.06f))
        drawLine(Color.White.copy(alpha = 0.5f), Offset(s * 0.22f, s * 0.46f), Offset(s * 0.22f, s * 0.8f), s * 0.03f, StrokeCap.Round)
    }
}
