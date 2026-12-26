package com.adityamathur.treattown.feature.game.render

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import com.adityamathur.treattown.feature.game.anim.ScorePopup
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import com.adityamathur.treattown.core.match3.TileColor
import com.adityamathur.treattown.feature.game.anim.Particle
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.feature.game.anim.BoardAnimator
import com.adityamathur.treattown.feature.game.anim.Effect
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import com.adityamathur.treattown.core.match3.ObstacleType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

private val BoardPanel = Color(0xFFFFE9F1)
private val CellLight = Color(0xFFFFFFFF).copy(alpha = 0.75f)
private val CellDark = Color(0xFFFFD6E5).copy(alpha = 0.75f)
private val SelectRing = Color(0xFFFFFFFF)

/**
 * Drives [animator] with the display's frame clock while there is work, sleeping when idle.
 * [wake] must receive a signal after anything is enqueued. Returns the frame tick the
 * Canvas reads so it redraws without recomposing.
 */
@Composable
fun rememberAnimationLoop(
    animator: BoardAnimator,
    wake: Channel<Unit>,
    onFinished: (version: Int) -> Unit,
): MutableLongState {
    val tick = remember { mutableLongStateOf(0L) }
    val finished by rememberUpdatedState(onFinished)
    LaunchedEffect(animator) {
        var last = -1L
        while (isActive) {
            if (animator.isIdle && !animator.hasActiveEffects) {
                if (animator.consumeFinished()) finished(animator.version)
                wake.receive()
                last = -1L
            }
            withFrameNanos { now ->
                val dt = if (last < 0) 16f else ((now - last) / 1_000_000f).coerceIn(0f, 50f)
                last = now
                if (animator.advance(dt)) tick.longValue++
            }
            if (animator.isIdle && animator.consumeFinished()) finished(animator.version)
        }
    }
    return tick
}

@Composable
fun BoardView(
    animator: BoardAnimator,
    tick: MutableLongState,
    inputEnabled: Boolean,
    onSwap: (Pos, Pos) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    onTouch: () -> Unit = {},
    /** A booster is armed: taps pick cells instead of swapping. */
    selectionMode: Boolean = false,
    onCellTap: (Pos) -> Unit = {},
    /** Cell to outline (the first pick of a Hand Swap). */
    marked: Pos? = null,
    /** Accessibility: a symbol on every dessert. */
    colorBlind: Boolean = false,
    /** Accessibility: no hint pulse (the animator handles shake and particles). */
    reducedMotion: Boolean = false,
    /** A guided tutorial only accepts this swap (either direction). */
    onlyMove: com.adityamathur.treattown.core.match3.Move? = null,
    /** A special was tapped twice: set it off where it stands. */
    onActivate: (Pos) -> Unit = {},
    /** A swipe while the board is still moving: the ids of the two treats. */
    onQueueSwap: (Int, Int) -> Unit = { _, _ -> },
) {
    val activate by rememberUpdatedState(onActivate)
    val queueSwap by rememberUpdatedState(onQueueSwap)
    val textMeasurer = rememberTextMeasurer()
    var pressed by remember { mutableStateOf<Pos?>(null) }
    val allowed by rememberUpdatedState(onlyMove)
    // Only ticks while a tutorial guide is on screen.
    val guideT = if (onlyMove != null) {
        rememberInfiniteTransition(label = "guide")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing)), label = "guideT")
    } else {
        null
    }
    val touched by rememberUpdatedState(onTouch)
    val selecting by rememberUpdatedState(selectionMode)
    val cellTap by rememberUpdatedState(onCellTap)
    val density = LocalDensity.current
    val assets = LocalContext.current.assets
    var selected by remember { mutableStateOf<Pos?>(null) }
    var spritePx by remember { mutableStateOf(0) }
    val sprites = remember(spritePx, colorBlind) { if (spritePx > 0) TileSprites(spritePx, density, assets, colorBlind) else null }
    val enabled by rememberUpdatedState(inputEnabled)
    val rawSwap by rememberUpdatedState(onSwap)
    val swap: (Pos, Pos) -> Unit = { a, b ->
        val only = allowed
        if (only == null || (only.a == a && only.b == b) || (only.a == b && only.b == a)) rawSwap(a, b)
    }
    val rows = animator.rows.coerceAtLeast(1)
    val cols = animator.cols.coerceAtLeast(1)

    Canvas(
        modifier = modifier
            .aspectRatio(cols.toFloat() / rows)
            .semantics { contentDescription = description }
            .pointerInput(rows, cols) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    touched()
                    if (animator.isPlayingSkippable) {
                        animator.skip() // tap skips the Treat Bonus
                        tick.longValue++
                        return@awaitEachGesture
                    }
                    val cell = size.width.toFloat() / cols
                    fun cellAt(o: Offset): Pos? {
                        val p = Pos(floor(o.y / cell).toInt(), floor(o.x / cell).toInt())
                        return if (animator.isPlayable(p.row, p.col)) p else null
                    }
                    val start = cellAt(down.position) ?: return@awaitEachGesture
                    if (selecting) {
                        selected = null
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUp()) break
                        }
                        if (enabled) cellTap(start)
                        return@awaitEachGesture
                    }
                    var dragged = false
                    if (enabled) pressed = start
                    try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val d = change.position - down.position
                        if (!dragged && (abs(d.x) > cell * 0.35f || abs(d.y) > cell * 0.35f)) {
                            dragged = true
                            val target = if (abs(d.x) > abs(d.y)) {
                                Pos(start.row, start.col + if (d.x > 0) 1 else -1)
                            } else {
                                Pos(start.row + if (d.y > 0) 1 else -1, start.col)
                            }
                            selected = null
                            pressed = null
                            if (animator.isPlayable(target.row, target.col)) {
                                if (enabled) {
                                    swap(start, target)
                                } else if (allowed == null) {
                                    val a = animator.tileIdAt(start)
                                    val b = animator.tileIdAt(target)
                                    if (a != null && b != null) queueSwap(a, b)
                                }
                            }
                        }
                        if (change.changedToUp()) break
                    }
                    } finally {
                        pressed = null
                    }
                    if (!dragged) {
                        val first = selected
                        selected = when {
                            first == null -> start
                            first == start -> {
                                val special = animator.tileIdAt(start)?.let { animator.tiles[it]?.tile?.isSpecial } == true
                                if (enabled && special && allowed == null) activate(start)
                                null
                            }
                            abs(first.row - start.row) + abs(first.col - start.col) == 1 -> {
                                if (enabled) swap(first, start)
                                null
                            }
                            else -> start
                        }
                    }
                }
            },
    ) {
        tick.longValue // read so the Canvas redraws on every animation frame
        val cell = size.width / cols
        val px = cell.roundToInt().coerceAtLeast(1)
        if (px != spritePx) spritePx = px
        translate(animator.shakeX * cell, animator.shakeY * cell) {
            drawBoard(animator, cell, sprites, marked, selected, reducedMotion, pressed)
            animator.popups.forEach { drawPopup(it, cell, textMeasurer, reducedMotion) }
        }
        onlyMove?.let { drawGuide(it, cell, guideT?.value ?: 0f) }
    }
}

private fun DrawScope.drawBoard(
    animator: BoardAnimator,
    cell: Float,
    sprites: TileSprites?,
    marked: Pos?,
    selected: Pos?,
    reducedMotion: Boolean,
    pressed: Pos?,
) {
    run {
        drawBoardBackground(animator, cell)
        val tiles = sprites ?: return
        fun blit(image: androidx.compose.ui.graphics.ImageBitmap, p: Pos, alpha: Float = 1f) =
            drawImage(image, topLeft = Offset(p.col * cell + (cell - image.width) / 2f, p.row * cell + (cell - image.height) / 2f), alpha = alpha)

        // Frosting sits under the tiles.
        for ((p, layers) in animator.frosting) blit(tiles.obstacle(ObstacleType.FROSTING, layers), p)

        val hint = animator.hint
        val hintIds = hint?.let { listOfNotNull(tileIdAt(animator, it.a), tileIdAt(animator, it.b)) }.orEmpty()
        val hintPulse = if (reducedMotion) 1.06f else 1f + 0.1f * sin(animator.hintAgeMs / 1000f * 2f * PI.toFloat() * 1.2f).coerceAtLeast(0f)
        clipRect(0f, 0f, size.width, size.height) {
            for (v in animator.tiles.values) {
                if (v.alpha <= 0.01f || v.scale <= 0.01f) continue
                val image = tiles.get(v.tile)
                val held = pressed != null && v.row == pressed.row.toFloat() && v.col == pressed.col.toFloat()
                val pulse = if (v.tile.id in hintIds) hintPulse else if (held) 1.12f else 1f
                translate(v.col * cell, v.row * cell) {
                    scale(v.scale * v.scaleX * pulse, v.scale * v.scaleY * pulse, Offset(cell / 2, cell / 2)) {
                        drawImage(image, topLeft = Offset((cell - image.width) / 2f, (cell - image.height) / 2f), alpha = v.alpha)
                    }
                    if (v.tile.armed) {
                        drawCircle(Color(0xFFFFD447).copy(alpha = 0.6f), radius = cell * 0.48f, center = Offset(cell / 2, cell / 2), style = Stroke(cell * 0.08f))
                    }
                }
            }
            // Blockers and chains are drawn over the tiles (spawns slide in underneath).
            for ((p, b) in animator.blockers) blit(tiles.obstacle(b.type, b.layers), p)
            for (p in animator.chains) blit(tiles.obstacle(ObstacleType.CHAIN, 1), p)
            animator.effects.forEach { drawEffect(it, cell) }
        }
        animator.particles.forEach { drawParticle(it, cell) }
        marked?.let { p ->
            drawRoundRect(
                Color(0xFFFFC83D), topLeft = Offset(p.col * cell + cell * 0.02f, p.row * cell + cell * 0.02f),
                size = Size(cell * 0.96f, cell * 0.96f), cornerRadius = CornerRadius(cell * 0.2f), style = Stroke(cell * 0.09f),
            )
        }
        selected?.let { p ->
            drawRoundRect(
                SelectRing, topLeft = Offset(p.col * cell + cell * 0.04f, p.row * cell + cell * 0.04f),
                size = Size(cell * 0.92f, cell * 0.92f), cornerRadius = CornerRadius(cell * 0.2f), style = Stroke(cell * 0.07f),
            )
        }
    }
}

/** Tutorial: both cells glow and a fingertip slides from one to the other. */
private fun DrawScope.drawGuide(move: com.adityamathur.treattown.core.match3.Move, cell: Float, t: Float) {
    for (p in listOf(move.a, move.b)) {
        drawRoundRect(
            Color(0xFFFFD447), topLeft = Offset(p.col * cell + cell * 0.02f, p.row * cell + cell * 0.02f),
            size = Size(cell * 0.96f, cell * 0.96f), cornerRadius = CornerRadius(cell * 0.2f), style = Stroke(cell * 0.08f),
        )
    }
    val a = Offset(move.a.col * cell + cell * 0.6f, move.a.row * cell + cell * 0.65f)
    val b = Offset(move.b.col * cell + cell * 0.6f, move.b.row * cell + cell * 0.65f)
    val slide = ((t - 0.15f) / 0.55f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    val alpha = when {
        t < 0.15f -> t / 0.15f
        t > 0.85f -> (1f - t) / 0.15f
        else -> 1f
    }
    val c = Offset(a.x + (b.x - a.x) * slide, a.y + (b.y - a.y) * slide)
    val r = cell * 0.24f
    drawCircle(Color.Black.copy(alpha = 0.18f * alpha), radius = r, center = Offset(c.x + r * 0.15f, c.y + r * 0.2f))
    drawCircle(Color.White.copy(alpha = alpha), radius = r, center = c)
    drawCircle(Color(0xFF4A2E22).copy(alpha = alpha), radius = r, center = c, style = Stroke(cell * 0.05f))
}

private fun DrawScope.drawPopup(p: ScorePopup, cell: Float, measurer: TextMeasurer, reducedMotion: Boolean) {
    val t = p.progress
    val alpha = if (t > 0.6f) (1f - t) / 0.4f else 1f
    val size = cell * if (p.big) 0.52f else 0.36f
    val text = measurer.measure(
        "+${p.points}",
        TextStyle(fontSize = size.toSp(), fontWeight = FontWeight.ExtraBold),
        maxLines = 1,
    )
    val rise = if (reducedMotion) 0f else cell * 0.9f * t
    val x = (p.x * cell - text.size.width / 2f).coerceIn(0f, (this.size.width - text.size.width).coerceAtLeast(0f))
    val y = (p.y * cell - text.size.height / 2f - rise).coerceAtLeast(0f)
    drawText(text, Color.White.copy(alpha = alpha), topLeft = Offset(x, y), drawStyle = Stroke(size * 0.22f))
    drawText(text, (if (p.big) Color(0xFFD4880F) else Color(0xFFE0457B)).copy(alpha = alpha), topLeft = Offset(x, y), drawStyle = Fill)
}

private val SprinkleTints =listOf(Color(0xFFFF7EB0), Color(0xFFFFD447), Color(0xFF7FD3FF), Color.White)

/** Each dessert throws its own bits: sprinkles, donut rings, macaron dots, cookie crumbs, cherry drops, berries. */
private fun DrawScope.drawParticle(p: Particle, cell: Float) {
    val alpha = 1f - p.progress * p.progress
    val c = Offset(p.x * cell, p.y * cell)
    val r = p.size * cell
    when (p.color) {
        TileColor.CUPCAKE -> rotate(p.angle * 57.3f, c) {
            drawLine(SprinkleTints[p.variant].copy(alpha = alpha), Offset(c.x - r, c.y), Offset(c.x + r, c.y), r * 0.7f, cap = StrokeCap.Round)
        }
        TileColor.DONUT -> drawCircle(Color(0xFFFFA24C).copy(alpha = alpha), radius = r * 0.9f, center = c, style = Stroke(r * 0.5f))
        TileColor.MACARON -> drawCircle(Color(0xFF8ED6A0).copy(alpha = alpha), radius = r * 0.8f, center = c)
        TileColor.COOKIE -> rotate(p.angle * 57.3f, c) {
            drawRect(Color(0xFFB07A47).copy(alpha = alpha), topLeft = Offset(c.x - r * 0.7f, c.y - r * 0.5f), size = Size(r * 1.4f, r))
        }
        TileColor.CHERRY -> {
            drawCircle(Color(0xFFE53950).copy(alpha = alpha), radius = r * 0.8f, center = c)
            drawCircle(Color.White.copy(alpha = alpha * 0.7f), radius = r * 0.25f, center = Offset(c.x - r * 0.3f, c.y - r * 0.3f))
        }
        TileColor.MUFFIN -> drawCircle(Color(0xFF3F5FC7).copy(alpha = alpha), radius = r * 0.75f, center = c)
        null -> drawCircle(Color.White.copy(alpha = alpha), radius = r * 0.6f, center = c)
    }
}

private fun DrawScope.drawBoardBackground(animator: BoardAnimator, cell: Float) {
    val pad = cell * 0.06f
    for (r in 0 until animator.rows) {
        for (c in 0 until animator.cols) {
            if (!animator.isPlayable(r, c)) continue
            drawRoundRect(
                BoardPanel, topLeft = Offset(c * cell - pad, r * cell - pad),
                size = Size(cell + pad * 2, cell + pad * 2), cornerRadius = CornerRadius(cell * 0.22f),
            )
        }
    }
    for (r in 0 until animator.rows) {
        for (c in 0 until animator.cols) {
            if (!animator.isPlayable(r, c)) continue
            drawRoundRect(
                if ((r + c) % 2 == 0) CellLight else CellDark,
                topLeft = Offset(c * cell + cell * 0.03f, r * cell + cell * 0.03f),
                size = Size(cell * 0.94f, cell * 0.94f), cornerRadius = CornerRadius(cell * 0.18f),
            )
        }
    }
}

private fun tileIdAt(animator: BoardAnimator, p: Pos): Int? = animator.tiles.values.firstOrNull {
    it.row.roundToInt() == p.row && it.col.roundToInt() == p.col
}?.tile?.id

private fun DrawScope.drawEffect(e: Effect, cell: Float) {
    val t = e.progress
    val fade = 1f - t
    val tint = e.color?.let { DessertPainter.palette.getValue(it) } ?: Color.White
    fun center(p: Pos) = Offset(p.col * cell + cell / 2, p.row * cell + cell / 2)
    val origin = center(e.origin)
    e.obstacle?.let { type ->
        // Crumbs puff out of a hit obstacle.
        val crumb = when (type) {
            ObstacleType.CRATE -> Color(0xFFB98348)
            ObstacleType.SYRUP -> Color(0xFF9A5426)
            ObstacleType.COOKIE_JAR -> Color(0xFFC68B4F)
            ObstacleType.CHAIN -> Color(0xFFB0B5C0)
            else -> Color.White
        }
        for (i in 0 until 6) {
            val angle = i * PI.toFloat() / 3f + 0.4f
            val d = cell * (0.2f + 0.45f * t)
            drawCircle(crumb.copy(alpha = fade), radius = cell * 0.07f * fade + 1f, center = Offset(origin.x + cos(angle) * d, origin.y + sin(angle) * d))
        }
        return
    }
    when (e.type) {
        SpecialType.ROCKET_H, SpecialType.ROCKET_V -> {
            val rows = e.cells.map { it.row }.toSet()
            val cols = e.cells.map { it.col }.toSet()
            val reach = t * size.maxDimension
            // Row beams for every fully hit row, column beams for every fully hit column.
            val beamRows = if (e.type == SpecialType.ROCKET_H || rows.size > 1) rows.filter { r -> e.cells.count { it.row == r } > 1 } else emptyList()
            val beamCols = if (e.type == SpecialType.ROCKET_V || cols.size > 1) cols.filter { c -> e.cells.count { it.col == c } > 1 } else emptyList()
            beamRows.forEach { r ->
                val y = r * cell + cell / 2
                drawLine(tint.copy(alpha = 0.5f * fade), Offset(origin.x - reach, y), Offset(origin.x + reach, y), cell * 0.5f)
                drawLine(Color.White.copy(alpha = fade), Offset(origin.x - reach, y), Offset(origin.x + reach, y), cell * 0.18f)
            }
            beamCols.forEach { c ->
                val x = c * cell + cell / 2
                drawLine(tint.copy(alpha = 0.5f * fade), Offset(x, origin.y - reach), Offset(x, origin.y + reach), cell * 0.5f)
                drawLine(Color.White.copy(alpha = fade), Offset(x, origin.y - reach), Offset(x, origin.y + reach), cell * 0.18f)
            }
        }
        SpecialType.BOMB -> {
            val extent = e.cells.maxOfOrNull { maxOf(abs(it.row - e.origin.row), abs(it.col - e.origin.col)) } ?: 1
            val radius = (extent + 0.6f) * cell * (0.3f + 0.7f * t)
            drawCircle(Color(0xFFFFD447).copy(alpha = 0.45f * fade), radius = radius, center = origin)
            drawCircle(Color.White.copy(alpha = fade), radius = radius, center = origin, style = Stroke(cell * 0.12f))
        }
        SpecialType.KITE -> {
            val target = e.target?.let(::center) ?: origin
            val p = (t / 0.85f).coerceAtMost(1f)
            val pos = Offset(
                origin.x + (target.x - origin.x) * p,
                origin.y + (target.y - origin.y) * p - cell * 1.2f * 4f * p * (1f - p),
            )
            drawLine(Color.White.copy(alpha = 0.6f * fade), origin, pos, cell * 0.06f)
            val k = cell * 0.28f
            val kite = Path().apply {
                moveTo(pos.x, pos.y - k)
                lineTo(pos.x + k * 0.7f, pos.y)
                lineTo(pos.x, pos.y + k)
                lineTo(pos.x - k * 0.7f, pos.y)
                close()
            }
            drawPath(kite, Color.White)
            drawPath(kite, tint, style = Stroke(cell * 0.05f))
            e.cells.forEach { drawCircle(Color.White.copy(alpha = 0.5f * fade), radius = cell * 0.4f * (0.5f + t), center = center(it)) }
        }
        SpecialType.RAINBOW -> {
            e.cells.forEach { p ->
                val c = center(p)
                drawLine(Color.White.copy(alpha = 0.8f * fade), origin, Offset(origin.x + (c.x - origin.x) * t.coerceAtMost(0.6f) / 0.6f, origin.y + (c.y - origin.y) * t.coerceAtMost(0.6f) / 0.6f), cell * 0.08f)
            }
            drawCircle(Color.White.copy(alpha = fade), radius = cell * (0.5f + t), center = origin, style = Stroke(cell * 0.1f))
        }
    }
}
