package com.adityamathur.treattown.feature.game

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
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

/** "12:05" style countdown. Digits are formatted without locale so they always fit. */
fun formatCountdown(ms: Long): String {
    val totalSeconds = (ms + 999) / 1000
    val m = totalSeconds / 60
    val s = totalSeconds % 60
    return "$m:${s.toString().padStart(2, '0')}"
}
