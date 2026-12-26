package com.adityamathur.treattown.feature.game.anim

import com.adityamathur.treattown.core.match3.Blocker
import com.adityamathur.treattown.core.match3.Board
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.Move
import com.adityamathur.treattown.core.match3.ObstacleType
import com.adityamathur.treattown.core.match3.Pos
import com.adityamathur.treattown.core.match3.Scoring
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.core.match3.Tile
import com.adityamathur.treattown.core.match3.TileColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where and how one tile is drawn this frame. Positions are in cell units. */
class TileVisual(var tile: Tile, var row: Float, var col: Float) {
    var scale = 1f
    var alpha = 1f
    var scaleX = 1f
    var scaleY = 1f
}

/** A short-lived visual effect (rocket beam, bomb ring, kite flight, rainbow rays). */
class Effect(
    val type: SpecialType,
    val origin: Pos,
    val target: Pos?,
    val cells: List<Pos>,
    val color: TileColor?,
    val durationMs: Float,
) {
    var ageMs = 0f
    val progress: Float get() = (ageMs / durationMs).coerceIn(0f, 1f)

    /** Set for obstacle-hit puffs instead of a special's effect. */
    var obstacle: ObstacleType? = null
}

/**
 * A crumb, sprinkle or berry flying out of a cleared dessert. Positions are in cell units,
 * velocities in cells per second. The renderer picks the shape from [color].
 */
class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val color: TileColor?,
    val size: Float,
    val lifeMs: Float,
    val spin: Float,
    /** Picks one of a few tints (sprinkles come in several colours). */
    val variant: Int,
) {
    var ageMs = 0f
    var angle = 0f
    val progress: Float get() = (ageMs / lifeMs).coerceIn(0f, 1f)
}

/** "+120" floating up from where treats were cleared. Position in cell units. */
class ScorePopup(val x: Float, val y: Float, val points: Int, val big: Boolean) {
    var ageMs = 0f
    val progress: Float get() = (ageMs / DURATION_MS).coerceIn(0f, 1f)

    companion object {
        const val DURATION_MS = 850f
    }
}

enum class CalloutKind { YUM, AWESOME, INCREDIBLE, TREAT_TASTIC, TREAT_BONUS }

class Callout(val kind: CalloutKind) {
    var ageMs = 0f
    val progress: Float get() = (ageMs / DURATION_MS).coerceIn(0f, 1f)

    companion object {
        const val DURATION_MS = 1000f
    }
}

/**
 * Plays [BoardEvent]s in order on a set of [TileVisual]s, driven by a frame clock
 * ([advance] with the frame delta). Pure Kotlin so it can be unit-tested; the Compose
 * Canvas only reads the visuals.
 *
 * When every queued event has played, the visuals match the engine board exactly.
 */
class BoardAnimator {
    var rows = 0
        private set
    var cols = 0
        private set
    private var mask = BooleanArray(0)

    /** Board version these visuals represent (see GameViewModel). */
    var version = -1

    val tiles = LinkedHashMap<Int, TileVisual>()
    val effects = ArrayList<Effect>()
    var callout: Callout? = null
        private set

    /** Obstacle state as currently shown. */
    val blockers = HashMap<Pos, Blocker>()
    val chains = HashSet<Pos>()
    val frosting = HashMap<Pos, Int>()

    /** Idle hint: these two cells pulse until the player touches the board. */
    var hint: Move? = null
        private set
    var hintAgeMs = 0f
        private set

    /** Called when the phase that plays an event starts (HUD counters, sounds, haptics). */
    var onEvent: ((BoardEvent) -> Unit)? = null

    /** Accessibility: no shake, no particles, no squash, quicker phases. */
    var reducedMotion = false

    /** Particle budget; lowered on low-RAM phones (see GameScreen). */
    var maxParticles = MAX_PARTICLES

    val particles = ArrayList<Particle>()
    val popups = ArrayList<ScorePopup>()
    private val random = java.util.Random(11)

    /** Screen shake: strength in cells, decaying over [shakeLeftMs]. */
    private var shakeStrength = 0f
    private var shakeLeftMs = 0f
    private var shakeAgeMs = 0f

    /** Board offset this frame, in cells (x to y). */
    val shakeX: Float get() = if (shakeLeftMs <= 0f) 0f else shakeStrength * (shakeLeftMs / SHAKE_MS) * sin(shakeAgeMs * 0.09f)
    val shakeY: Float get() = if (shakeLeftMs <= 0f) 0f else shakeStrength * (shakeLeftMs / SHAKE_MS) * sin(shakeAgeMs * 0.11f + 1.3f)

    internal fun shake(strength: Float) {
        if (reducedMotion) return
        shakeStrength = maxOf(strength, if (shakeLeftMs > 0f) shakeStrength else 0f)
        shakeLeftMs = SHAKE_MS
    }

    /** A little burst of bits from a cleared dessert at cell ([row], [col]). */
    internal fun burst(row: Float, col: Float, color: TileColor?, count: Int = 6) {
        if (reducedMotion || particles.size > maxParticles) return
        repeat(count) {
            val angle = random.nextFloat() * 2f * PI.toFloat()
            val speed = 1.5f + random.nextFloat() * 2.5f
            particles += Particle(
                x = col + 0.5f, y = row + 0.5f,
                vx = cos(angle) * speed, vy = sin(angle) * speed - 2f,
                color = color,
                size = 0.07f + random.nextFloat() * 0.06f,
                lifeMs = 420f + random.nextFloat() * 260f,
                spin = (random.nextFloat() - 0.5f) * 12f,
                variant = random.nextInt(4),
            )
        }
    }

    private val phases = ArrayDeque<Phase>()
    private var current: Phase? = null
    private var elapsed = 0f
    private var playedSomething = false

    val isIdle: Boolean get() = current == null && phases.isEmpty()
    val hasActiveEffects: Boolean
        get() = effects.isNotEmpty() || callout != null || hint != null || particles.isNotEmpty() || popups.isNotEmpty() || shakeLeftMs > 0f

    fun isPlayable(row: Int, col: Int): Boolean =
        row in 0 until rows && col in 0 until cols && mask[row * cols + col]

    fun reset(board: Board) {
        rows = board.rows
        cols = board.cols
        mask = board.maskArray()
        tiles.clear()
        effects.clear()
        particles.clear()
        popups.clear()
        shakeLeftMs = 0f
        callout = null
        hint = null
        phases.clear()
        current = null
        elapsed = 0f
        playedSomething = false
        blockers.clear()
        chains.clear()
        frosting.clear()
        for (p in board.playablePositions) {
            board.blocker(p)?.let { blockers[p] = it }
            if (board.isChained(p)) chains += p
            board.frosting(p).takeIf { it > 0 }?.let { frosting[p] = it }
            val tile = board[p] ?: continue
            tiles[tile.id] = TileVisual(tile, p.row.toFloat(), p.col.toFloat())
        }
    }

    fun showHint(move: Move) {
        hint = move
        hintAgeMs = 0f
    }

    fun clearHint() {
        hint = null
    }

    fun enqueue(events: List<BoardEvent>) {
        PhaseBuilder(phases).addAll(events)
    }

    /** Returns true once, when the queue has just finished playing. */
    fun consumeFinished(): Boolean {
        if (isIdle && playedSomething) {
            playedSomething = false
            return true
        }
        return false
    }

    /** Advances time by [dtMs]. Returns true if anything visible changed. */
    fun advance(dtMs: Float): Boolean {
        var changed = hasActiveEffects
        if (hint != null) hintAgeMs += dtMs
        effects.forEach { it.ageMs += dtMs }
        effects.removeAll { it.ageMs >= it.durationMs }
        callout?.let {
            it.ageMs += dtMs
            if (it.ageMs >= Callout.DURATION_MS) callout = null
        }
        if (particles.isNotEmpty()) {
            val dt = dtMs / 1000f
            for (p in particles) {
                p.ageMs += dtMs
                p.vy += GRAVITY * dt
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.angle += p.spin * dt
            }
            particles.removeAll { it.ageMs >= it.lifeMs }
        }
        if (popups.isNotEmpty()) {
            popups.forEach { it.ageMs += dtMs }
            popups.removeAll { it.ageMs >= ScorePopup.DURATION_MS }
        }
        if (shakeLeftMs > 0f) {
            shakeLeftMs -= dtMs
            shakeAgeMs += dtMs
        }

        val motion = if (reducedMotion) REDUCED_MOTION_SPEED else 1f
        var remaining = dtMs * motion * ((current ?: phases.firstOrNull())?.speed ?: 1f)
        while (true) {
            val phase = current ?: (phases.removeFirstOrNull() ?: break).also {
                current = it
                elapsed = 0f
                playedSomething = true
                it.sources.forEach { e -> onEvent?.invoke(e) }
                it.start(this)
            }
            changed = true
            val left = phase.duration - elapsed
            if (remaining < left) {
                elapsed += remaining
                phase.update(this, elapsed / phase.duration)
                break
            }
            remaining -= left
            phase.update(this, 1f)
            phase.end(this)
            current = null
        }
        return changed
    }

    /** True while the Treat Bonus is playing (a tap may skip it). */
    val isPlayingSkippable: Boolean
        get() = current?.skippable == true || (current == null && phases.firstOrNull()?.skippable == true)

    /** Skips the rest of the Treat Bonus. */
    fun skip() {
        if (!isPlayingSkippable) return
        while (!isIdle) advance(10_000f)
    }

    /** Plays everything instantly (tests, reduced motion). */
    fun finishAll() {
        while (!isIdle) advance(10_000f)
        effects.clear()
        particles.clear()
        popups.clear()
        shakeLeftMs = 0f
        callout = null
    }

    companion object {
        private const val SHAKE_MS = 320f
        private const val GRAVITY = 14f
        const val MAX_PARTICLES = 260
        const val LOW_END_PARTICLES = 80
        private const val REDUCED_MOTION_SPEED = 1.6f
    }

    fun tileIdAt(p: Pos): Int? = tiles.values.firstOrNull {
        it.row.roundToInt() == p.row && it.col.roundToInt() == p.col
    }?.tile?.id

    internal fun showCallout(kind: CalloutKind) {
        val current = callout
        if (current == null || kind == CalloutKind.TREAT_BONUS || kind.ordinal > current.kind.ordinal) {
            callout = Callout(kind)
        }
    }
}

// ------------------------------------------------------------------- phases

internal abstract class Phase(val duration: Float) {
    val sources = ArrayList<BoardEvent>(1)

    /** Playback speed multiplier (the Treat Bonus plays fast). */
    var speed = 1f

    /** Part of the Treat Bonus: a tap skips straight to the result. */
    var skippable = false
    open fun start(a: BoardAnimator) {}
    abstract fun update(a: BoardAnimator, t: Float)
    open fun end(a: BoardAnimator) {}
}

internal class PausePhase(duration: Float) : Phase(duration) {
    override fun update(a: BoardAnimator, t: Float) = Unit
}

internal class SwapPhase(private val from: Pos, private val to: Pos, private val bounce: Boolean) :
    Phase(if (bounce) 280f else 170f) {
    private var idA: Int? = null
    private var idB: Int? = null

    override fun start(a: BoardAnimator) {
        // Visuals still show the pre-swap layout: the dragged tile sits at `from`.
        idA = a.tileIdAt(from)
        idB = a.tileIdAt(to)
    }

    override fun update(a: BoardAnimator, t: Float) {
        val p = if (bounce) Easing.inOutQuad(if (t < 0.5f) t * 2f else (1f - t) * 2f) * 0.45f else Easing.inOutQuad(t)
        val squash = if (a.reducedMotion) 1f else 1f + 0.12f * Easing.bump(t)
        a.tiles[idA]?.let { move(it, from, to, p, squash) }
        a.tiles[idB]?.let { move(it, to, from, p, squash) }
    }

    override fun end(a: BoardAnimator) {
        val final = if (bounce) 0f else 1f
        a.tiles[idA]?.let { move(it, from, to, final, 1f) }
        a.tiles[idB]?.let { move(it, to, from, final, 1f) }
    }

    private fun move(v: TileVisual, start: Pos, end: Pos, p: Float, squash: Float) {
        v.row = lerp(start.row.toFloat(), end.row.toFloat(), p)
        v.col = lerp(start.col.toFloat(), end.col.toFloat(), p)
        val horizontal = start.row == end.row
        v.scaleX = if (horizontal) squash else 1f / squash
        v.scaleY = if (horizontal) 1f / squash else squash
    }
}

internal class MatchPhase(val depth: Int) : Phase(110f) {
    val cells = LinkedHashSet<Pos>()
    private val ids = ArrayList<Int>()

    override fun start(a: BoardAnimator) {
        cells.mapNotNullTo(ids) { a.tileIdAt(it) }
        if (depth >= 4) a.shake(0.06f)
        when {
            depth >= 5 -> a.showCallout(CalloutKind.TREAT_TASTIC)
            depth == 4 -> a.showCallout(CalloutKind.INCREDIBLE)
            depth == 3 -> a.showCallout(CalloutKind.AWESOME)
            depth == 2 -> a.showCallout(CalloutKind.YUM)
        }
    }

    override fun update(a: BoardAnimator, t: Float) {
        val s = 1f + 0.14f * Easing.bump(t)
        ids.forEach { a.tiles[it]?.scale = s }
    }

    override fun end(a: BoardAnimator) {
        ids.forEach { a.tiles[it]?.scale = 1f }
    }
}

internal class ActivationPhase(private val event: BoardEvent.SpecialActivated) :
    Phase(if (event.type == SpecialType.KITE) 300f else 90f) {
    override fun start(a: BoardAnimator) {
        val color = event.tileId?.let { a.tiles[it]?.tile?.color }
        val life = when (event.type) {
            SpecialType.KITE -> 320f
            SpecialType.RAINBOW -> 420f
            SpecialType.BOMB -> 360f
            else -> 300f
        }
        a.effects += Effect(event.type, event.pos, event.target, event.affected, color, life)
        when {
            event.comboWith != null && event.tileId != null -> a.shake(0.16f) // special + special
            event.type == SpecialType.BOMB || event.type == SpecialType.RAINBOW -> a.shake(0.08f)
        }
    }

    override fun update(a: BoardAnimator, t: Float) = Unit
}

internal class ClearPhase(private val depth: Int) : Phase(160f) {
    val ids = ArrayList<Int>()

    override fun start(a: BoardAnimator) {
        // Fewer bits per tile when a lot clears at once (rainbows, combos).
        val tiles = ids.mapNotNull { a.tiles[it] }
        if (tiles.isNotEmpty()) {
            val x = tiles.sumOf { it.col.toDouble() }.toFloat() / tiles.size + 0.5f
            val y = tiles.sumOf { it.row.toDouble() }.toFloat() / tiles.size + 0.5f
            a.popups += ScorePopup(x, y, tiles.size * Scoring.TILE_POINTS * depth, big = tiles.size >= 8 || depth >= 3)
        }
        val each = if (ids.size > 20) 3 else 6
        ids.forEach { id -> a.tiles[id]?.let { a.burst(it.row, it.col, it.tile.color, each) } }
    }

    override fun update(a: BoardAnimator, t: Float) {
        ids.forEachIndexed { i, id ->
            val local = ((t * 160f - (i % 8) * 6f) / 112f).coerceIn(0f, 1f)
            a.tiles[id]?.let {
                // Quick puff up, then shrink away.
                it.scale = (1f + 0.25f * Easing.bump((local * 2f).coerceAtMost(1f) * 0.5f)) * (1f - Easing.inQuad(local))
                it.alpha = 1f - Easing.inQuad(local)
            }
        }
    }

    override fun end(a: BoardAnimator) {
        ids.forEach { a.tiles.remove(it) }
    }
}

internal class CreatePhase : Phase(170f) {
    val created = ArrayList<Pair<Pos, Tile>>()

    override fun start(a: BoardAnimator) {
        for ((p, tile) in created) {
            val existing = a.tiles[tile.id]
            if (existing != null) {
                existing.tile = tile
            } else {
                a.tiles[tile.id] = TileVisual(tile, p.row.toFloat(), p.col.toFloat()).apply { scale = 0f }
            }
        }
    }

    override fun update(a: BoardAnimator, t: Float) {
        val s = Easing.outBack(t)
        created.forEach { (_, tile) -> a.tiles[tile.id]?.scale = s.coerceAtLeast(0f) }
    }

    override fun end(a: BoardAnimator) {
        created.forEach { (_, tile) -> a.tiles[tile.id]?.scale = 1f }
    }
}

/** Falls and spawns play together, like gravity: far drops take longer. */
internal class FallPhase private constructor(
    private val moves: List<Move>,
    duration: Float,
) : Phase(duration) {

    class Move(val tile: Tile?, val id: Int, val fromRow: Float, val toRow: Int, val col: Int, val ms: Float, val delay: Float)

    override fun start(a: BoardAnimator) {
        for (m in moves) {
            if (m.tile != null) a.tiles[m.id] = TileVisual(m.tile, m.fromRow, m.col.toFloat())
        }
    }

    override fun update(a: BoardAnimator, t: Float) {
        val now = t * duration
        for (m in moves) {
            val v = a.tiles[m.id] ?: continue
            val local = ((now - m.delay) / m.ms).coerceIn(0f, 1f)
            v.row = lerp(m.fromRow, m.toRow.toFloat(), Easing.inQuad(local))
            v.col = m.col.toFloat()
            val land = if (local >= 1f || a.reducedMotion) 0f else ((local - 0.85f) / 0.15f).coerceIn(0f, 1f)
            v.scaleY = 1f - 0.12f * Easing.bump(land)
            v.scaleX = 1f + 0.08f * Easing.bump(land)
        }
    }

    override fun end(a: BoardAnimator) {
        for (m in moves) {
            a.tiles[m.id]?.apply {
                row = m.toRow.toFloat()
                col = m.col.toFloat()
                scaleX = 1f
                scaleY = 1f
            }
        }
    }

    companion object {
        fun of(fall: BoardEvent.Fall?, spawn: BoardEvent.Spawn?): FallPhase {
            val moves = ArrayList<Move>()
            fall?.moves?.forEach {
                val dist = (it.to.row - it.from.row).toFloat()
                moves += Move(null, it.tileId, it.from.row.toFloat(), it.to.row, it.to.col, ms(dist), it.to.col * 10f)
            }
            spawn?.tiles?.forEach {
                val from = (it.pos.row - it.dropRows).toFloat()
                val dist = it.dropRows.toFloat()
                moves += Move(it.tile, it.tile.id, from, it.pos.row, it.pos.col, ms(dist), it.pos.col * 10f)
            }
            val duration = moves.maxOfOrNull { it.ms + it.delay } ?: 0f
            return FallPhase(moves, duration)
        }

        private fun ms(rows: Float) = 70f + 85f * sqrt(rows.coerceAtLeast(0.1f))
    }
}

internal class ShufflePhase(private val event: BoardEvent.Shuffle) : Phase(520f) {
    private var recolored = false

    override fun update(a: BoardAnimator, t: Float) {
        val moveT = Easing.inOutQuad(((t - 0.2f) / 0.6f).coerceIn(0f, 1f))
        val shrink = when {
            t < 0.2f -> 1f - 0.4f * (t / 0.2f)
            t > 0.8f -> 0.6f + 0.4f * ((t - 0.8f) / 0.2f)
            else -> 0.6f
        }
        a.tiles.values.forEach { it.scale = shrink }
        for (m in event.moves) {
            a.tiles[m.tileId]?.apply {
                row = lerp(m.from.row.toFloat(), m.to.row.toFloat(), moveT)
                col = lerp(m.from.col.toFloat(), m.to.col.toFloat(), moveT)
            }
        }
        if (!recolored && t >= 0.5f) {
            recolored = true
            event.recolored.forEach { (id, color) ->
                a.tiles[id]?.let { it.tile = it.tile.copy(color = color) }
            }
        }
    }

    override fun end(a: BoardAnimator) {
        a.tiles.values.forEach { it.scale = 1f }
    }
}

/** Obstacles losing layers. State changes at the start; a puff effect plays on top. */
internal class ObstaclePhase : Phase(90f) {
    val hits = ArrayList<BoardEvent.ObstacleHit>()

    override fun start(a: BoardAnimator) {
        for (h in hits) {
            when (h.type) {
                ObstacleType.CHAIN -> a.chains -= h.pos
                ObstacleType.FROSTING -> if (h.layersLeft > 0) a.frosting[h.pos] = h.layersLeft else a.frosting.remove(h.pos)
                else -> {
                    val b = a.blockers[h.pos]
                    if (h.layersLeft > 0 && b != null) a.blockers[h.pos] = b.copy(layers = h.layersLeft) else a.blockers.remove(h.pos)
                }
            }
            a.effects += Effect(SpecialType.BOMB, h.pos, null, emptyList(), null, 260f).also { it.obstacle = h.type }
        }
    }

    override fun update(a: BoardAnimator, t: Float) = Unit
}

internal class SyrupSpreadPhase(private val event: BoardEvent.SyrupSpread) : Phase(240f) {
    override fun update(a: BoardAnimator, t: Float) {
        event.coveredTile?.let { a.tiles[it.id]?.alpha = 1f - t }
    }

    override fun end(a: BoardAnimator) {
        event.coveredTile?.let { a.tiles.remove(it.id) }
        a.blockers[event.to] = Blocker(ObstacleType.SYRUP, 1)
    }
}

internal class GiftExitPhase(private val event: BoardEvent.GiftExited) : Phase(260f) {
    override fun update(a: BoardAnimator, t: Float) {
        a.tiles[event.tile.id]?.apply {
            row = event.pos.row + 0.6f * Easing.inQuad(t)
            alpha = 1f - t
        }
    }

    override fun end(a: BoardAnimator) {
        a.tiles.remove(event.tile.id)
    }
}

internal class CalloutPhase(private val kind: CalloutKind, duration: Float) : Phase(duration) {
    override fun start(a: BoardAnimator) = a.showCallout(kind)
    override fun update(a: BoardAnimator, t: Float) = Unit
}

/** Turns the event list into phases, merging events that should play together. */
internal class PhaseBuilder(private val out: ArrayDeque<Phase>) {
    private var lastDepth = 1
    private var inBonus = false

    fun addAll(events: List<BoardEvent>) {
        var i = 0
        while (i < events.size) {
            val before = out.size
            val e = events[i]
            when (e) {
                is BoardEvent.Swap -> add(SwapPhase(e.a, e.b, bounce = false), e)
                is BoardEvent.InvalidSwapBounce -> add(SwapPhase(e.a, e.b, bounce = true), e)
                is BoardEvent.Match -> {
                    val last = out.lastOrNull()
                    if (last is MatchPhase && last.depth == e.depth) {
                        last.cells += e.cells
                        last.sources += e
                    } else {
                        if (e.depth > lastDepth) out.addLast(PausePhase(CASCADE_STAGGER_MS))
                        add(MatchPhase(e.depth).also { it.cells += e.cells }, e)
                    }
                    lastDepth = e.depth
                }
                is BoardEvent.SpecialActivated -> add(ActivationPhase(e), e)
                is BoardEvent.TilesCleared -> add(ClearPhase(e.depth).also { p -> e.tiles.mapTo(p.ids) { it.tile.id } }, e)
                is BoardEvent.SpecialCreated -> {
                    val last = out.lastOrNull()
                    if (last is CreatePhase) {
                        last.created += e.pos to e.tile
                        last.sources += e
                    } else {
                        add(CreatePhase().also { it.created += e.pos to e.tile }, e)
                    }
                }
                is BoardEvent.Fall -> {
                    val spawn = events.getOrNull(i + 1) as? BoardEvent.Spawn
                    val phase = FallPhase.of(e, spawn)
                    phase.sources += e
                    if (spawn != null) {
                        phase.sources += spawn
                        i++
                    }
                    out.addLast(phase)
                }
                is BoardEvent.Spawn -> add(FallPhase.of(null, e), e)
                is BoardEvent.Shuffle -> add(ShufflePhase(e), e)
                is BoardEvent.GoalCollected -> {
                    // Attach to the previous phase so HUD counters tick as tiles vanish.
                    out.lastOrNull()?.sources?.add(e) ?: add(PausePhase(0f), e)
                }
                is BoardEvent.ObstacleHit -> {
                    val last = out.lastOrNull()
                    if (last is ObstaclePhase) {
                        last.hits += e
                        last.sources += e
                    } else {
                        add(ObstaclePhase().also { it.hits += e }, e)
                    }
                }
                is BoardEvent.SyrupSpread -> add(SyrupSpreadPhase(e), e)
                is BoardEvent.GiftExited -> add(GiftExitPhase(e), e)
                is BoardEvent.TreatBonus -> {
                    lastDepth = 1
                    inBonus = true
                    add(CalloutPhase(CalloutKind.TREAT_BONUS, 450f), e)
                }
            }
            if (inBonus) {
                for (k in before until out.size) {
                    val phase = out[k]
                    phase.skippable = true
                    if (phase !is CalloutPhase) phase.speed = BONUS_SPEED
                }
            }
            i++
        }
    }

    private fun add(phase: Phase, source: BoardEvent) {
        phase.sources += source
        out.addLast(phase)
    }

    private companion object {
        const val CASCADE_STAGGER_MS = 80f
        const val BONUS_SPEED = 3f
    }
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal object Easing {
    fun inQuad(t: Float) = t * t
    fun inOutQuad(t: Float) = if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).let { it * it } / 2f
    fun outBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val x = t - 1f
        return 1f + c3 * x * x * x + c1 * x * x
    }

    /** 0 → 1 → 0 hump. */
    fun bump(t: Float) = 4f * t * (1f - t)
}
