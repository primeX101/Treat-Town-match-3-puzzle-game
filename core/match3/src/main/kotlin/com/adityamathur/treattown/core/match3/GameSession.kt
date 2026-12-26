package com.adityamathur.treattown.core.match3

import kotlinx.serialization.Serializable

enum class SessionStatus { PLAYING, WON, FAILED }

data class GoalProgress(val goal: GoalSpec, val target: Int, val remaining: Int) {
    val current: Int get() = (target - remaining).coerceAtLeast(0)
    val done: Boolean get() = remaining <= 0
}

data class TurnResult(
    val valid: Boolean,
    val events: List<BoardEvent>,
    val status: SessionStatus,
    /** The player's move (before any Treat Bonus). Null for invalid moves. */
    val move: MoveResult?,
    /** Leftover moves turned into Treat Bonus rockets on this turn (0 if not won). */
    val treatBonusMoves: Int,
)

@Serializable
data class SessionSnapshot(
    val levelId: Int,
    val engine: EngineSnapshot,
    val movesLeft: Int,
    val movesUsed: Int,
    val progress: List<Int>,
    val status: SessionStatus,
    val movesLeftAtWin: Int,
    val initialLayers: List<Int> = emptyList(),
)

/**
 * One attempt at a level: the engine plus moves, goals, win/fail and the Treat Bonus.
 * Pure Kotlin; the ViewModel runs it off the main thread and renders its events.
 */
class GameSession private constructor(
    val level: LevelSpec,
    private val engine: Match3Engine,
    movesLeft: Int,
    movesUsed: Int,
    private val progress: IntArray,
    status: SessionStatus,
    movesLeftAtWin: Int,
    private val initialLayers: IntArray,
) {
    var movesLeft: Int = movesLeft
        private set
    var movesUsed: Int = movesUsed
        private set
    var status: SessionStatus = status
        private set

    /** Moves left at the moment all goals were done (drives Treat Bonus coins). */
    var movesLeftAtWin: Int = movesLeftAtWin
        private set

    init {
        engine.kiteTargetColors = level.goals.filterIsInstance<GoalSpec.Collect>().map { it.color }.toSet()
    }

    val score: Int get() = engine.score

    val goals: List<GoalProgress>
        get() = level.goals.mapIndexed { i, goal -> progressOf(i, goal) }

    /** 0 while playing or failed; 1–3 once won. */
    val stars: Int
        get() = if (status != SessionStatus.WON) 0 else 1 + level.starScores.drop(1).count { score >= it }

    /** Share of goal targets still missing, 0–100 (analytics and the fail screen). */
    val goalsRemainingPct: Int
        get() {
            val g = goals
            val total = g.sumOf { it.target }
            val missing = g.sumOf { it.remaining.coerceAtMost(it.target) }
            return if (total == 0) 0 else (missing * 100 / total)
        }

    fun board(): Board = engine.boardCopy()

    fun tileAt(p: Pos): Tile? = engine.tileAt(p)

    fun findValidMoves(): List<Move> = engine.findValidMoves()

    fun isValidSwap(a: Pos, b: Pos): Boolean = engine.isValidSwap(a, b)

    /** Best move for the idle hint (and bots). */
    fun hint(): Move? = engine.bestMove()

    fun rankMoves(): List<Move> = engine.rankMoves()

    fun swap(a: Pos, b: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val before = remainingByGoal()
        val move = engine.trySwap(a, b)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        movesLeft--
        movesUsed++
        return finishTurn(move, before)
    }

    fun positionOf(tileId: Int): Pos? = engine.boardCopy().positionOf(tileId)

    /** Tapping a special sets it off where it stands. Costs a move, like a swap. */
    fun activateSpecial(p: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val before = remainingByGoal()
        val move = engine.activateSpecial(p)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        movesLeft--
        movesUsed++
        return finishTurn(move, before)
    }

    /** Timed modes: the clock ran out. The score decides the stars. */
    fun finishTimed() {
        if (status == SessionStatus.PLAYING) {
            movesLeft = 0
            status = SessionStatus.WON
        }
    }

    /** Hammer booster: breaks one tile or obstacle layer without using a move. */
    fun useHammer(p: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val before = remainingByGoal()
        val move = engine.useHammer(p)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        return finishTurn(move, before)
    }

    /** Hand Swap booster: swap any two movable tiles without using a move. */
    fun handSwap(a: Pos, b: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val before = remainingByGoal()
        val move = engine.handSwap(a, b)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        return finishTurn(move, before)
    }

    /** Shuffle booster: rearrange the board without using a move. */
    fun shuffleBooster(): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val move = engine.shuffleBooster()
        return TurnResult(move.valid, move.events, status, move, 0)
    }

    /** +5 moves offer after running out. Brings a failed attempt back to life. */
    fun addMoves(count: Int) {
        require(count > 0)
        if (status == SessionStatus.WON) return
        movesLeft += count
        status = SessionStatus.PLAYING
    }

    fun snapshot() = SessionSnapshot(
        levelId = level.id,
        engine = engine.snapshot(),
        movesLeft = movesLeft,
        movesUsed = movesUsed,
        progress = progress.toList(),
        status = status,
        movesLeftAtWin = movesLeftAtWin,
        initialLayers = initialLayers.toList(),
    )

    private fun progressOf(index: Int, goal: GoalSpec): GoalProgress = when (goal) {
        is GoalSpec.Collect -> GoalProgress(goal, goal.count, goal.count - progress[index])
        is GoalSpec.Score -> GoalProgress(goal, goal.points, (goal.points - score).coerceAtLeast(0))
        is GoalSpec.BringDown -> GoalProgress(goal, goal.count, (goal.count - engine.giftsExited).coerceAtLeast(0))
        is GoalSpec.ClearAll -> {
            val remaining = engine.obstacleLayers(goal.obstacle)
            GoalProgress(goal, maxOf(initialLayers[index], remaining), remaining)
        }
    }

    private fun remainingByGoal(): IntArray = IntArray(level.goals.size) { progressOf(it, level.goals[it]).remaining }

    private fun finishTurn(move: MoveResult, before: IntArray): TurnResult {
        val events = countGoals(move.events, before).toMutableList()
        var bonusMoves = 0
        if (goals.all { it.done }) {
            status = SessionStatus.WON
            movesLeftAtWin = movesLeft
            bonusMoves = movesLeft
            if (bonusMoves > 0) events += treatBonus(bonusMoves)
            movesLeft = 0
        } else if (movesLeft <= 0 || !engine.hasAnyAction()) {
            // Out of moves, or a dead board that even a shuffle cannot save.
            status = SessionStatus.FAILED
        }
        return TurnResult(true, events, status, move, bonusMoves)
    }

    /**
     * Inserts GoalCollected events so the HUD can tick while the board animates:
     * after each TilesCleared (collect goals), ObstacleHit (clear-all goals) and
     * GiftExited (bring-down goals).
     */
    private fun countGoals(events: List<BoardEvent>, before: IntArray): List<BoardEvent> {
        val remaining = before.copyOf()
        val out = ArrayList<BoardEvent>(events.size + 4)
        for (event in events) {
            out += event
            level.goals.forEachIndexed { index, goal ->
                when {
                    goal is GoalSpec.Collect && event is BoardEvent.TilesCleared -> {
                        val need = goal.count - progress[index]
                        if (need <= 0) return@forEachIndexed
                        val counted = event.tiles.filter { it.tile.color == goal.color }.take(need)
                        if (counted.isEmpty()) return@forEachIndexed
                        progress[index] += counted.size
                        remaining[index] = goal.count - progress[index]
                        out += BoardEvent.GoalCollected(index, counted.map { it.pos }, counted.map { it.tile }, remaining[index])
                    }
                    goal is GoalSpec.ClearAll && event is BoardEvent.ObstacleHit && event.type == goal.obstacle -> {
                        remaining[index] = (remaining[index] - 1).coerceAtLeast(0)
                        out += BoardEvent.GoalCollected(index, listOf(event.pos), emptyList(), remaining[index])
                    }
                    goal is GoalSpec.ClearAll && event is BoardEvent.SyrupSpread && goal.obstacle == ObstacleType.SYRUP -> {
                        remaining[index]++
                        out += BoardEvent.GoalCollected(index, emptyList(), emptyList(), remaining[index])
                    }
                    goal is GoalSpec.BringDown && event is BoardEvent.GiftExited -> {
                        remaining[index] = (remaining[index] - 1).coerceAtLeast(0)
                        out += BoardEvent.GoalCollected(index, listOf(event.pos), listOf(event.tile), remaining[index])
                    }
                }
            }
        }
        return out
    }

    private fun treatBonus(moves: Int): List<BoardEvent> {
        val events = mutableListOf<BoardEvent>(BoardEvent.TreatBonus(moves))
        repeat(moves) {
            val rocket = engine.placeRandomSpecial(SpecialType.ROCKET_H) ?: return events
            events += rocket
            events += engine.useHammer(rocket.pos).events
        }
        return events
    }

    companion object {
        /**
         * @param startSpecials specials placed on random plain tiles before the first move
         *   (win-streak rewards and pre-level boosters).
         */
        fun start(level: LevelSpec, seed: Long, startSpecials: List<SpecialType> = emptyList()): GameSession {
            val engine = level.buildEngine(level.seed ?: seed)
            startSpecials.forEach { engine.placeRandomSpecial(it) }
            val initial = IntArray(level.goals.size) { i ->
                (level.goals[i] as? GoalSpec.ClearAll)?.let { engine.obstacleLayers(it.obstacle) } ?: 0
            }
            return GameSession(
                level = level,
                engine = engine,
                movesLeft = level.moves,
                movesUsed = 0,
                progress = IntArray(level.goals.size),
                status = SessionStatus.PLAYING,
                movesLeftAtWin = 0,
                initialLayers = initial,
            )
        }

        fun restore(level: LevelSpec, snapshot: SessionSnapshot): GameSession {
            require(level.id == snapshot.levelId) { "Snapshot is for level ${snapshot.levelId}" }
            return GameSession(
                level = level,
                engine = Match3Engine.restore(snapshot.engine),
                movesLeft = snapshot.movesLeft,
                movesUsed = snapshot.movesUsed,
                progress = snapshot.progress.toIntArray(),
                status = snapshot.status,
                movesLeftAtWin = snapshot.movesLeftAtWin,
                initialLayers = IntArray(level.goals.size) { snapshot.initialLayers.getOrElse(it) { 0 } },
            )
        }
    }
}
