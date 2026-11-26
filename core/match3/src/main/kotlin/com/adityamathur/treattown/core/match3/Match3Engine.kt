package com.adityamathur.treattown.core.match3

import com.adityamathur.treattown.core.match3.BoardEvent.SpecialActivated
import com.adityamathur.treattown.core.match3.SpecialType.BOMB
import com.adityamathur.treattown.core.match3.SpecialType.KITE
import com.adityamathur.treattown.core.match3.SpecialType.RAINBOW
import com.adityamathur.treattown.core.match3.SpecialType.ROCKET_H
import com.adityamathur.treattown.core.match3.SpecialType.ROCKET_V

/**
 * Deterministic match-3 engine. Pure Kotlin, no Android.
 *
 * Every player action returns a [MoveResult] whose ordered [BoardEvent]s describe exactly
 * what happened, so the renderer can replay it with animation. All randomness comes from
 * one [SeededRandom], so the same seed and the same moves always give the same result.
 *
 * Not thread-safe: call it from one thread (or one coroutine) at a time.
 */
class Match3Engine private constructor(
    private val board: Board,
    val config: EngineConfig,
    private val rng: SeededRandom,
    private var nextTileId: Int,
    score: Int,
) {
    var score: Int = score
        private set

    /** Colours a kite prefers to fly to. The game session sets this from the level goals. */
    var kiteTargetColors: Set<TileColor> = emptySet()

    val rows: Int get() = board.rows
    val cols: Int get() = board.cols

    private val picker = ColourPicker(config.colors, config.spawnWeights)
    private val pendingBlasts = mutableListOf<PendingBlast>()

    /** A bomb's second blast after the cascade. Follows the tile when [tileId] is set. */
    private class PendingBlast(val tileId: Int?, val pos: Pos, val radius: Int)

    fun tileAt(p: Pos): Tile? = board[p]

    fun isPlayable(p: Pos): Boolean = board.isPlayable(p)

    fun boardCopy(): Board = board.copy()

    // ---------------------------------------------------------------- moves

    fun findValidMoves(): List<Move> = buildList {
        for (p in board.playablePositions) {
            for (q in listOf(Pos(p.row, p.col + 1), Pos(p.row + 1, p.col))) {
                if (isValidSwap(p, q)) add(Move(p, q))
            }
        }
    }

    fun hasValidMove(): Boolean = board.playablePositions.any { p ->
        isValidSwap(p, Pos(p.row, p.col + 1)) || isValidSwap(p, Pos(p.row + 1, p.col))
    }

    /** A swap is valid if it makes a match, combines two specials, or uses a Rainbow Swirl. */
    fun isValidSwap(a: Pos, b: Pos): Boolean {
        if (!canSwap(a, b)) return false
        val ta = board[a]!!
        val tb = board[b]!!
        if (ta.isRainbow || tb.isRainbow) return true
        if (ta.isSpecial && tb.isSpecial) return true
        swapTiles(a, b)
        val ok = MatchFinder.hasMatchAt(board, a) || MatchFinder.hasMatchAt(board, b)
        swapTiles(a, b)
        return ok
    }

    /** The player drags the tile at [a] onto [b]. Invalid swaps leave the board unchanged. */
    fun trySwap(a: Pos, b: Pos): MoveResult {
        val ctx = MoveContext()
        if (!canSwap(a, b)) return ctx.result(valid = false)
        val dragged = board[a]!!
        val other = board[b]!!
        swapTiles(a, b)

        val step = Step(ctx, depth = 1)
        when {
            dragged.isSpecial && other.isSpecial -> combo(step, a, b, dragged, other)
            dragged.isRainbow -> rainbowWithColour(step, b, dragged, other.color!!)
            other.isRainbow -> rainbowWithColour(step, a, other, dragged.color!!)
            else -> {
                val groups = MatchFinder.findGroups(board, preferredAnchors = listOf(b, a))
                if (groups.isEmpty()) {
                    swapTiles(a, b)
                    ctx.events += BoardEvent.InvalidSwapBounce(a, b)
                    return ctx.result(valid = false)
                }
                step.applyGroups(groups)
            }
        }
        ctx.events.add(0, BoardEvent.Swap(a, b))
        step.finish()
        cascade(ctx, startDepth = 1)
        return ctx.result(valid = true)
    }

    /** Hammer booster: breaks one tile (a special goes off), then the board settles. */
    fun useHammer(p: Pos): MoveResult {
        val ctx = MoveContext()
        val tile = board[p]
        if (!board.isPlayable(p) || tile == null || tile.armed) return ctx.result(valid = false)
        Step(ctx, depth = 1).apply {
            hit(p)
            finish()
        }
        cascade(ctx, startDepth = 1)
        return ctx.result(valid = true)
    }

    /**
     * Turns a random plain tile into a special of [type] (rockets get a random direction).
     * Used by the Treat Bonus, boosters and win-streak rewards. Returns null if no plain
     * tile is left.
     */
    fun placeRandomSpecial(type: SpecialType): BoardEvent.SpecialCreated? {
        val plain = board.playablePositions.filter { board[it]?.let { t -> !t.isSpecial && !t.armed } == true }
        if (plain.isEmpty()) return null
        val p = plain[rng.nextInt(plain.size)]
        val actual = when {
            type == RAINBOW -> RAINBOW
            type.isRocket -> if (rng.nextInt(2) == 0) ROCKET_H else ROCKET_V
            else -> type
        }
        val old = board[p]!!
        val tile = if (actual == RAINBOW) Tile(old.id, null, RAINBOW) else old.copy(special = actual)
        board[p] = tile
        return BoardEvent.SpecialCreated(p, tile, depth = 0)
    }

    fun snapshot(): EngineSnapshot {
        check(pendingBlasts.isEmpty()) { "Snapshot taken mid-move" }
        return EngineSnapshot(
            rows = rows,
            cols = cols,
            mask = board.maskArray().toList(),
            tiles = (0 until rows * cols).map { board[Pos(it / cols, it % cols)] },
            colors = config.colors,
            spawnWeights = config.spawnWeights,
            kiteTargetColors = kiteTargetColors,
            rngState = rng.state,
            nextTileId = nextTileId,
            score = score,
        )
    }

    // ---------------------------------------------------------------- resolution

    private fun canSwap(a: Pos, b: Pos): Boolean =
        a.isAdjacentTo(b) &&
            board.isPlayable(a) && board.isPlayable(b) &&
            board[a]?.armed == false && board[b]?.armed == false

    private fun swapTiles(a: Pos, b: Pos) {
        val t = board[a]
        board[a] = board[b]
        board[b] = t
    }

    private fun cascade(ctx: MoveContext, startDepth: Int) {
        var depth = startDepth
        repeat(MAX_CASCADE_STEPS) {
            applyGravity(ctx.events)
            if (pendingBlasts.isNotEmpty()) {
                depth++
                detonatePending(Step(ctx, depth))
                return@repeat
            }
            val groups = MatchFinder.findGroups(board)
            if (groups.isEmpty()) {
                shuffleIfNeeded(ctx.events)
                return
            }
            depth++
            Step(ctx, depth).apply {
                applyGroups(groups)
                finish()
            }
        }
        error("Cascade did not settle after $MAX_CASCADE_STEPS steps")
    }

    /**
     * One wave of clearing. Cells are "hit" (specials queue up to go off), then every hit
     * tile is removed at once and new specials appear at their anchors.
     */
    private inner class Step(val ctx: MoveContext, val depth: Int) {
        private val hits = LinkedHashSet<Pos>()
        private val queue = ArrayDeque<Pair<Pos, Tile>>()
        private val activated = HashSet<Int>()
        private val kept = HashSet<Int>()
        private val creations = mutableListOf<MatchGroup>()

        fun hit(p: Pos) {
            if (!board.isPlayable(p)) return
            val tile = board[p] ?: return
            hits += p
            if (tile.special != null && activated.add(tile.id)) queue.addLast(p to tile)
        }

        fun isHit(p: Pos): Boolean = p in hits

        /** The tile goes off (or is consumed) without being queued again. */
        fun markActivated(tileId: Int) {
            activated += tileId
        }

        fun forceActivate(p: Pos, tile: Tile) {
            activated += tile.id
            queue.addLast(p to tile)
        }

        /** The tile stays on the board this step (an armed bomb). */
        fun keep(tileId: Int) {
            kept += tileId
        }

        fun applyGroups(groups: List<MatchGroup>) {
            for (g in groups) {
                ctx.events += BoardEvent.Match(g.cells, g.color, depth)
                if (g.special != null) creations += g
            }
            for (g in groups) g.cells.forEach(::hit)
        }

        fun finish() {
            while (queue.isNotEmpty()) {
                val (p, tile) = queue.removeFirst()
                activate(this, p, tile)
            }

            val cleared = hits.mapNotNull { p ->
                val tile = board[p]
                if (tile == null || tile.id in kept) {
                    null
                } else {
                    board[p] = null
                    ClearedTile(p, tile)
                }
            }
            if (cleared.isNotEmpty()) ctx.events += BoardEvent.TilesCleared(cleared, depth)
            cleared.forEach { ctx.onCleared(it.tile) }
            var points = cleared.size * Scoring.TILE_POINTS * depth

            for (g in creations) {
                val anchor = g.anchor ?: continue
                val type = g.special ?: continue
                if (board[anchor] != null) continue
                val tile = Tile(nextTileId++, if (type == RAINBOW) null else g.color, type)
                board[anchor] = tile
                ctx.events += BoardEvent.SpecialCreated(anchor, tile, depth)
                ctx.onCreated(type)
                points += Scoring.creationBonus(type)
            }

            if (cleared.isNotEmpty() || creations.isNotEmpty()) ctx.maxDepth = maxOf(ctx.maxDepth, depth)
            ctx.points += points
            score += points
        }
    }

    private fun activate(step: Step, p: Pos, tile: Tile) {
        val type = tile.special ?: return
        if (tile.armed) return // its second blast is already scheduled
        step.ctx.onActivated(type)
        when (type) {
            ROCKET_H, ROCKET_V -> rocket(step, p, type, tile.id)
            BOMB -> {
                board[p] = tile.copy(armed = true)
                step.keep(tile.id)
                pendingBlasts += PendingBlast(tile.id, p, radius = 1)
                blast(step, p, radius = 1, tileId = tile.id, includeCenter = false, secondBlastPending = true)
            }
            KITE -> kite(step, p, tile.id, carried = null)
            RAINBOW -> {
                val colour = mostCommonColour(step)
                if (colour == null) {
                    step.ctx.events += SpecialActivated(p, tile.id, RAINBOW, emptyList(), step.depth)
                } else {
                    clearColour(step, p, tile.id, colour)
                }
            }
        }
    }

    private fun rocket(step: Step, p: Pos, type: SpecialType, tileId: Int?, comboWith: SpecialType? = null) {
        val affected = if (type == ROCKET_H) board.rowCells(p.row) else board.colCells(p.col)
        step.ctx.events += SpecialActivated(p, tileId, type, affected, step.depth, comboWith = comboWith)
        affected.forEach(step::hit)
    }

    private fun blast(
        step: Step,
        center: Pos,
        radius: Int,
        tileId: Int?,
        includeCenter: Boolean,
        secondBlastPending: Boolean,
        comboWith: SpecialType? = null,
    ) {
        val affected = board.area(center, radius).filter { includeCenter || it != center }
        step.ctx.events += SpecialActivated(
            center, tileId, BOMB, affected, step.depth,
            comboWith = comboWith, secondBlastPending = secondBlastPending,
        )
        affected.forEach(step::hit)
    }

    /** Kite: hit the 4 neighbours, fly to a target and hit it, delivering [carried] there. */
    private fun kite(step: Step, p: Pos, tileId: Int?, carried: SpecialType?) {
        val neighbours = p.neighbours().filter(board::isPlayable)
        val target = chooseKiteTarget(step, excluded = neighbours.toSet() + p)
        step.ctx.events += SpecialActivated(p, tileId, KITE, neighbours, step.depth, target = target, comboWith = carried)
        neighbours.forEach(step::hit)
        if (target == null) return
        step.hit(target)
        when (carried) {
            null, RAINBOW -> Unit
            ROCKET_H, ROCKET_V -> rocket(step, target, carried, tileId = null)
            BOMB -> {
                pendingBlasts += PendingBlast(tileId = null, pos = target, radius = 1)
                blast(step, target, radius = 1, tileId = null, includeCenter = true, secondBlastPending = true)
            }
            KITE -> kite(step, target, tileId = null, carried = null)
        }
    }

    /**
     * Kite target: a tile of a goal colour if any, otherwise any tile. Obstacles take
     * priority once they exist (M3).
     */
    private fun chooseKiteTarget(step: Step, excluded: Set<Pos>): Pos? {
        val candidates = board.playablePositions.filter { p ->
            p !in excluded && !step.isHit(p) && board[p]?.armed == false
        }
        if (candidates.isEmpty()) return null
        val preferred = candidates.filter { board[it]!!.color in kiteTargetColors }
        val pool = preferred.ifEmpty { candidates }
        return pool[rng.nextInt(pool.size)]
    }

    private fun mostCommonColour(step: Step): TileColor? {
        val counts = IntArray(TileColor.entries.size)
        for (p in board.playablePositions) {
            if (step.isHit(p)) continue
            board[p]?.color?.let { counts[it.ordinal]++ }
        }
        return config.colors.filter { counts[it.ordinal] > 0 }.maxByOrNull { counts[it.ordinal] }
    }

    private fun clearColour(step: Step, p: Pos, tileId: Int, colour: TileColor, comboWith: SpecialType? = null) {
        val affected = board.playablePositions.filter { board[it]?.color == colour }
        step.ctx.events += SpecialActivated(p, tileId, RAINBOW, affected, step.depth, comboWith = comboWith)
        affected.forEach(step::hit)
    }

    private fun rainbowWithColour(step: Step, rainbowPos: Pos, rainbow: Tile, colour: TileColor) {
        step.markActivated(rainbow.id)
        step.ctx.onActivated(RAINBOW)
        step.hit(rainbowPos)
        clearColour(step, rainbowPos, rainbow.id, colour)
    }

    /** Two specials swapped together. [dragged] now sits at [b], [other] at [a]. */
    private fun combo(step: Step, a: Pos, b: Pos, dragged: Tile, other: Tile) {
        val t1 = dragged.special!!
        val t2 = other.special!!
        step.markActivated(dragged.id)
        step.markActivated(other.id)
        step.ctx.onActivated(t1)
        step.ctx.onActivated(t2)
        step.hit(a)
        step.hit(b)

        when {
            t1 == RAINBOW && t2 == RAINBOW -> {
                val all = board.playablePositions
                step.ctx.events += SpecialActivated(b, dragged.id, RAINBOW, all, step.depth, comboWith = RAINBOW)
                all.forEach(step::hit)
            }
            t1 == RAINBOW -> rainbowConvert(step, b, dragged, a, other)
            t2 == RAINBOW -> rainbowConvert(step, a, other, b, dragged)
            t1 == KITE -> kite(step, b, dragged.id, carried = t2)
            t2 == KITE -> kite(step, b, other.id, carried = t1)
            t1 == BOMB && t2 == BOMB -> {
                board[b] = dragged.copy(armed = true)
                step.keep(dragged.id)
                pendingBlasts += PendingBlast(dragged.id, b, radius = 2)
                blast(step, b, radius = 2, tileId = dragged.id, includeCenter = false, secondBlastPending = true, comboWith = BOMB)
            }
            t1 == BOMB || t2 == BOMB -> {
                // Rocket + Bomb: 3 rows + 3 columns.
                val affected = ((b.row - 1..b.row + 1).flatMap(board::rowCells) +
                    (b.col - 1..b.col + 1).flatMap(board::colCells)).distinct()
                step.ctx.events += SpecialActivated(b, dragged.id, t1, affected, step.depth, comboWith = t2)
                affected.forEach(step::hit)
            }
            else -> {
                // Rocket + Rocket: cross.
                val affected = (board.rowCells(b.row) + board.colCells(b.col)).distinct()
                step.ctx.events += SpecialActivated(b, dragged.id, t1, affected, step.depth, comboWith = t2)
                affected.forEach(step::hit)
            }
        }
    }

    /** Rainbow + Rocket/Bomb/Kite: every tile of the most common colour becomes that special and goes off. */
    private fun rainbowConvert(step: Step, rainbowPos: Pos, rainbow: Tile, partnerPos: Pos, partner: Tile) {
        val type = partner.special!!
        val colour = mostCommonColour(step)
        val targets = if (colour == null) {
            emptyList()
        } else {
            board.playablePositions.filter { p ->
                !step.isHit(p) && board[p]?.let { it.color == colour && !it.isSpecial } == true
            }
        }
        for (p in targets) {
            val newType = if (type.isRocket) (if (rng.nextInt(2) == 0) ROCKET_H else ROCKET_V) else type
            val converted = board[p]!!.copy(special = newType)
            board[p] = converted
            step.ctx.events += BoardEvent.SpecialCreated(p, converted, step.depth)
        }
        step.ctx.events += SpecialActivated(rainbowPos, rainbow.id, RAINBOW, targets, step.depth, comboWith = type)
        step.forceActivate(partnerPos, partner)
        targets.forEach(step::hit)
    }

    private fun detonatePending(step: Step) {
        val blasts = pendingBlasts.toList()
        pendingBlasts.clear()
        val located = blasts.map { blast ->
            val pos = blast.tileId?.let(board::positionOf) ?: blast.pos
            blast.tileId?.let(step::markActivated)
            blast to pos
        }
        for ((blast, pos) in located) {
            blast(step, pos, blast.radius, blast.tileId, includeCenter = true, secondBlastPending = false)
        }
        step.finish()
    }

    // ---------------------------------------------------------------- gravity and spawns

    /**
     * Tiles fall straight down (through holes) to the lowest free cell, then new tiles
     * spawn from the top. Spawned tiles never form a match among themselves, but they can
     * complete a match with tiles already on the board, which is what drives cascades.
     */
    internal fun applyGravity(events: MutableList<BoardEvent>) {
        val moves = mutableListOf<TileMove>()
        for (c in 0 until board.cols) {
            val column = board.colCells(c)
            var write = column.lastIndex
            for (i in column.indices.reversed()) {
                val tile = board[column[i]] ?: continue
                if (i != write) {
                    board[column[write]] = tile
                    board[column[i]] = null
                    moves += TileMove(tile.id, column[i], column[write])
                }
                write--
            }
        }

        val spawned = mutableListOf<SpawnedTile>()
        val spawnedIds = HashSet<Int>()
        for (c in 0 until board.cols) {
            val empties = board.colCells(c).filter { board[it] == null }
            for (p in empties.asReversed()) {
                val colour = picker.pick(rng) { candidate ->
                    !MatchFinder.wouldMatch(board, p, candidate) { it.id in spawnedIds }
                }
                val tile = Tile(nextTileId++, colour)
                board[p] = tile
                spawnedIds += tile.id
                spawned += SpawnedTile(tile, p, empties.size)
            }
        }
        if (moves.isNotEmpty()) events += BoardEvent.Fall(moves)
        if (spawned.isNotEmpty()) events += BoardEvent.Spawn(spawned)
    }

    // ---------------------------------------------------------------- shuffle

    /** Shuffles when no move is left. Returns true if it shuffled. */
    internal fun shuffleIfNeeded(events: MutableList<BoardEvent>): Boolean {
        if (hasValidMove()) return false
        shuffle(events)
        return true
    }

    /**
     * Rearranges the tiles so the board has no ready-made match and at least one move.
     * Falls back to recolouring plain tiles, and as a last resort (tiny or odd boards)
     * turns one tile into a Rainbow Swirl, which is always a valid move.
     */
    internal fun shuffle(events: MutableList<BoardEvent>) {
        val positions = board.occupiedPositions()
        if (positions.isEmpty()) return
        val originalPos = positions.associate { board[it]!!.id to it }
        val originalColour = positions.associate { board[it]!!.id to board[it]!!.color }
        val tiles = positions.map { board[it]!! }

        fun moves() = positions.mapNotNull { p ->
            val tile = board[p]!!
            val from = originalPos.getValue(tile.id)
            if (from != p) TileMove(tile.id, from, p) else null
        }
        fun recoloured() = positions.mapNotNull { p ->
            val tile = board[p]!!
            if (tile.color != null && tile.color != originalColour[tile.id]) tile.id to tile.color else null
        }.toMap()
        fun settled() = MatchFinder.findGroups(board).isEmpty() && hasValidMove()

        repeat(SHUFFLE_ATTEMPTS) {
            val order = tiles.toMutableList()
            rng.shuffle(order)
            positions.forEachIndexed { i, p -> board[p] = order[i] }
            if (settled()) {
                events += BoardEvent.Shuffle(moves(), emptyMap())
                return
            }
        }

        repeat(SHUFFLE_ATTEMPTS) {
            val plain = positions.filter { board[it]!!.special == null }.map { it to board[it]!! }
            plain.forEach { (p, _) -> board[p] = null }
            for ((p, tile) in plain) {
                val colour = picker.pick(rng) { !MatchFinder.wouldMatch(board, p, it) }
                board[p] = tile.copy(color = colour)
            }
            if (settled()) {
                events += BoardEvent.Shuffle(moves(), recoloured())
                return
            }
        }

        events += BoardEvent.Shuffle(moves(), recoloured())
        val rescue = positions.filter { board[it]!!.special == null }.ifEmpty { positions }
        val p = rescue[rng.nextInt(rescue.size)]
        val rainbow = Tile(board[p]!!.id, null, RAINBOW)
        board[p] = rainbow
        events += BoardEvent.SpecialCreated(p, rainbow, depth = 0)
    }

    companion object {
        private const val MAX_CASCADE_STEPS = 500
        private const val SHUFFLE_ATTEMPTS = 200
        private const val GENERATION_ATTEMPTS = 100

        /**
         * New level board: no ready-made matches and at least one valid move.
         * [preset] tiles (from the level file) are kept as they are.
         */
        fun create(
            rows: Int,
            cols: Int,
            config: EngineConfig,
            seed: Long,
            mask: BooleanArray? = null,
            preset: Map<Pos, Tile> = emptyMap(),
        ): Match3Engine {
            val rng = SeededRandom(seed)
            val picker = ColourPicker(config.colors, config.spawnWeights)
            val firstId = (preset.values.maxOfOrNull { it.id } ?: 0) + 1
            var engine: Match3Engine? = null
            repeat(GENERATION_ATTEMPTS) {
                val board = Board(rows, cols, mask)
                preset.forEach { (p, tile) -> board[p] = tile }
                var id = firstId
                for (p in board.playablePositions) {
                    if (board[p] != null) continue
                    val colour = picker.pick(rng) { !MatchFinder.wouldMatch(board, p, it) }
                    board[p] = Tile(id++, colour)
                }
                val candidate = Match3Engine(board, config, rng, id, 0)
                if (MatchFinder.findGroups(board).isEmpty() && candidate.hasValidMove()) return candidate
                engine = candidate
            }
            return engine!!.also { it.shuffleIfNeeded(mutableListOf()) }
        }

        /** Engine over an exact board (tests, level editor, debug). The board is copied. */
        fun fromBoard(board: Board, config: EngineConfig, seed: Long): Match3Engine =
            Match3Engine(board.copy(), config, SeededRandom(seed), board.maxTileId() + 1, 0)

        fun restore(snapshot: EngineSnapshot): Match3Engine {
            val board = Board(snapshot.rows, snapshot.cols, snapshot.mask.toBooleanArray())
            snapshot.tiles.forEachIndexed { i, tile ->
                if (tile != null) board[Pos(i / snapshot.cols, i % snapshot.cols)] = tile
            }
            return Match3Engine(
                board,
                EngineConfig(snapshot.colors, snapshot.spawnWeights),
                SeededRandom(snapshot.rngState),
                snapshot.nextTileId,
                snapshot.score,
            ).also { it.kiteTargetColors = snapshot.kiteTargetColors }
        }
    }
}
