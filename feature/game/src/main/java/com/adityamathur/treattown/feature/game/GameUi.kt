package com.adityamathur.treattown.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.render.DessertPainter.drawDessert
import com.adityamathur.treattown.feature.game.render.ObstaclePainter.drawObstacle
import kotlin.math.cos
import kotlin.math.sin

internal val Cocoa = Color(0xFF4A2E22)
internal val Strawberry = Color(0xFFE85D8F)
internal val StarGold = Color(0xFFFFC83D)
internal val StarEmpty = Color(0xFFE0D2C8)
internal val HardPurple = Color(0xFF8E3FD1)
internal val SuperHardRed = Color(0xFFD7263D)

/** A button that plays a rewarded ad: green, with a small play triangle so it reads as "watch". */
@Composable
fun AdButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3FAE60)),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            val s = size.minDimension
            drawPath(Path().apply { moveTo(s * 0.15f, 0f); lineTo(s, s / 2); lineTo(s * 0.15f, s); close() }, Color.White)
        }
        Spacer(Modifier.size(8.dp))
        Text(text, textAlign = TextAlign.Center)
    }
}

/** Icon for a goal: the dessert, the obstacle, or a gift box. */
@Composable
fun GoalIcon(goal: GoalSpec, size: Dp = 36.dp) {
    when (goal) {
        is GoalSpec.Collect -> Canvas(Modifier.size(size)) { drawDessert(goal.color) }
        is GoalSpec.ClearAll -> Canvas(Modifier.size(size)) {
            drawObstacle(goal.obstacle, if (goal.obstacle == ObstacleType.CRATE) 2 else 2)
        }
        is GoalSpec.BringDown -> Canvas(Modifier.size(size)) { drawObstacle(ObstacleType.GIFT_BOX, 1) }
        is GoalSpec.Score -> Text(stringResource(R.string.game_goal_score, goal.points), color = Cocoa, fontSize = 14.sp)
    }
}

@Composable
fun goalDescription(goal: GoalSpec, remaining: Int): String = when (goal) {
    is GoalSpec.Collect -> stringResource(R.string.game_goal_collect_description, remaining, dessertName(goal.color))
    is GoalSpec.Score -> stringResource(R.string.game_goal_score_description, goal.points)
    is GoalSpec.ClearAll -> stringResource(R.string.game_goal_clear_description, remaining, obstacleName(goal.obstacle))
    is GoalSpec.BringDown -> stringResource(R.string.game_goal_bring_down_description, remaining)
}

@Composable
fun dessertName(color: TileColor): String = stringResource(
    when (color) {
        TileColor.CUPCAKE -> R.string.dessert_cupcake
        TileColor.DONUT -> R.string.dessert_donut
        TileColor.MACARON -> R.string.dessert_macaron
        TileColor.COOKIE -> R.string.dessert_cookie
        TileColor.CHERRY -> R.string.dessert_cherry
        TileColor.MUFFIN -> R.string.dessert_muffin
    },
)

@Composable
fun obstacleName(type: ObstacleType): String = stringResource(
    when (type) {
        ObstacleType.CRATE -> R.string.obstacle_crate
        ObstacleType.CHAIN -> R.string.obstacle_chain
        ObstacleType.FROSTING -> R.string.obstacle_frosting
        ObstacleType.SYRUP -> R.string.obstacle_syrup
        ObstacleType.COOKIE_JAR -> R.string.obstacle_cookie_jar
        ObstacleType.GIFT_BOX -> R.string.obstacle_gift_box
    },
)

internal fun DrawScope.drawStar(center: Offset, radius: Float, color: Color) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = Math.toRadians(-90.0 + i * 36.0)
        val p = Offset(center.x + (r * cos(angle)).toFloat(), center.y + (r * sin(angle)).toFloat())
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color)
}

/** Booster artwork (placeholder shapes). Pre-level boosters show the special they place. */
@Composable
fun BoosterIcon(type: com.adityamathur.treattown.core.data.BoosterType, size: Dp = 40.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        when (type) {
            com.adityamathur.treattown.core.data.BoosterType.ROCKET -> {
                drawCircle(Color(0xFFFF9CC3), radius = s * 0.45f)
                with(com.adityamathur.treattown.feature.game.render.DessertPainter) { drawSpecial(com.adityamathur.treattown.core.match3.SpecialType.ROCKET_H, TileColor.CUPCAKE) }
            }
            com.adityamathur.treattown.core.data.BoosterType.BOMB -> {
                drawCircle(Color(0xFF8BE3A4), radius = s * 0.35f)
                with(com.adityamathur.treattown.feature.game.render.DessertPainter) { drawSpecial(com.adityamathur.treattown.core.match3.SpecialType.BOMB, TileColor.MACARON) }
            }
            com.adityamathur.treattown.core.data.BoosterType.RAINBOW ->
                with(com.adityamathur.treattown.feature.game.render.DessertPainter) { drawSpecial(com.adityamathur.treattown.core.match3.SpecialType.RAINBOW, null) }
            com.adityamathur.treattown.core.data.BoosterType.HAMMER -> {
                rotateHammer(s)
            }
            com.adityamathur.treattown.core.data.BoosterType.HAND_SWAP -> {
                val c = Color(0xFF4F7FE8)
                drawArc(c, 200f, 140f, false, topLeft = Offset(s * 0.15f, s * 0.15f), size = androidx.compose.ui.geometry.Size(s * 0.7f, s * 0.7f), style = androidx.compose.ui.graphics.drawscope.Stroke(s * 0.1f))
                drawArc(Strawberry, 20f, 140f, false, topLeft = Offset(s * 0.15f, s * 0.15f), size = androidx.compose.ui.geometry.Size(s * 0.7f, s * 0.7f), style = androidx.compose.ui.graphics.drawscope.Stroke(s * 0.1f))
                drawPath(Path().apply { moveTo(s * 0.82f, s * 0.2f); lineTo(s * 0.86f, s * 0.42f); lineTo(s * 0.64f, s * 0.36f); close() }, c)
                drawPath(Path().apply { moveTo(s * 0.18f, s * 0.8f); lineTo(s * 0.14f, s * 0.58f); lineTo(s * 0.36f, s * 0.64f); close() }, Strawberry)
            }
            com.adityamathur.treattown.core.data.BoosterType.SHUFFLE -> {
                val c = Color(0xFF3FAE60)
                drawLine(c, Offset(s * 0.15f, s * 0.3f), Offset(s * 0.8f, s * 0.72f), s * 0.09f)
                drawLine(Color(0xFFFF9A3C), Offset(s * 0.15f, s * 0.72f), Offset(s * 0.8f, s * 0.3f), s * 0.09f)
                drawPath(Path().apply { moveTo(s * 0.92f, s * 0.8f); lineTo(s * 0.68f, s * 0.82f); lineTo(s * 0.8f, s * 0.6f); close() }, c)
                drawPath(Path().apply { moveTo(s * 0.92f, s * 0.22f); lineTo(s * 0.8f, s * 0.42f); lineTo(s * 0.68f, s * 0.2f); close() }, Color(0xFFFF9A3C))
            }
        }
    }
}

private fun DrawScope.rotateHammer(s: Float) {
    rotate(-35f, Offset(s / 2, s / 2)) {
        drawRoundRect(Color(0xFFB9783F), topLeft = Offset(s * 0.45f, s * 0.3f), size = androidx.compose.ui.geometry.Size(s * 0.1f, s * 0.62f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.04f))
        drawRoundRect(Color(0xFF8A8F9C), topLeft = Offset(s * 0.2f, s * 0.12f), size = androidx.compose.ui.geometry.Size(s * 0.6f, s * 0.24f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.06f))
        drawRoundRect(Color(0xFFD5D9E2), topLeft = Offset(s * 0.24f, s * 0.15f), size = androidx.compose.ui.geometry.Size(s * 0.52f, s * 0.06f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.03f))
    }
}

@Composable
fun boosterName(type: com.adityamathur.treattown.core.data.BoosterType): String = stringResource(
    when (type) {
        com.adityamathur.treattown.core.data.BoosterType.ROCKET -> R.string.booster_rocket
        com.adityamathur.treattown.core.data.BoosterType.BOMB -> R.string.booster_bomb
        com.adityamathur.treattown.core.data.BoosterType.RAINBOW -> R.string.booster_rainbow
        com.adityamathur.treattown.core.data.BoosterType.HAMMER -> R.string.booster_hammer
        com.adityamathur.treattown.core.data.BoosterType.HAND_SWAP -> R.string.booster_hand_swap
        com.adityamathur.treattown.core.data.BoosterType.SHUFFLE -> R.string.booster_shuffle
    },
)

/** "12:05" style countdown. Digits are formatted without locale so they always fit. */
fun formatCountdown(ms: Long): String {
    val totalSeconds = (ms + 999) / 1000
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "$m:${s.toString().padStart(2, '0')}"
}
