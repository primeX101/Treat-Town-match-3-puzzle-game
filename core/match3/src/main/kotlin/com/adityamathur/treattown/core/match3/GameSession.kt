package com.adityamathur.treattown.core.match3

import kotlinx.serialization.Serializable

enum class SessionStatus { PLAYING, WON, FAILED }

data class GoalProgress(val goal: GoalSpec, val current: Int) {
    val target: Int get() = goal.target
    val remaining: Int get() = (target - current).coerceAtLeast(0)
    val done: Boolean get() = current >= target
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
        get() = level.goals.mapIndexed { i, goal ->
            GoalProgress(goal, if (goal is GoalSpec.Score) score else progress[i])
        }

    /** 0 while playing or failed; 1–3 once won. */
    val stars: Int
        get() = if (status != SessionStatus.WON) 0 else 1 + level.starScores.drop(1).count { score >= it }

    /** Share of goal targets still missing, 0–100 (analytics and the fail screen). */
    val goalsRemainingPct: Int
        get() {
            val total = goals.sumOf { it.target }
            val missing = goals.sumOf { it.remaining }
            return if (total == 0) 0 else (missing * 100 / total)
        }

    fun board(): Board = engine.boardCopy()

    fun tileAt(p: Pos): Tile? = engine.tileAt(p)

    fun findValidMoves(): List<Move> = engine.findValidMoves()

    fun isValidSwap(a: Pos, b: Pos): Boolean = engine.isValidSwap(a, b)

    fun swap(a: Pos, b: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val move = engine.trySwap(a, b)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        movesLeft--
        movesUsed++
        return finishTurn(move)
    }

    /** Hammer booster: breaks one tile without using a move. */
    fun useHammer(p: Pos): TurnResult {
        if (status != SessionStatus.PLAYING) return TurnResult(false, emptyList(), status, null, 0)
        val move = engine.useHammer(p)
        if (!move.valid) return TurnResult(false, move.events, status, move, 0)
        return finishTurn(move)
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
    )

    private fun finishTurn(move: MoveResult): TurnResult {
        val events = countGoals(move.events).toMutableList()
        var bonusMoves = 0
        if (goals.all { it.done }) {
            status = SessionStatus.WON
            movesLeftAtWin = movesLeft
            bonusMoves = movesLeft
            if (bonusMoves > 0) events += treatBonus(bonusMoves)
            movesLeft = 0
        } else if (movesLeft <= 0) {
            status = SessionStatus.FAILED
        }
        return TurnResult(true, events, status, move, bonusMoves)
    }

    /** Inserts a GoalCollected right after each TilesCleared that counted towards a goal. */
    private fun countGoals(events: List<BoardEvent>): List<BoardEvent> {
        val out = ArrayList<BoardEvent>(events.size + 4)
        for (event in events) {
            out += event
            if (event !is BoardEvent.TilesCleared) continue
            level.goals.forEachIndexed { index, goal ->
                if (goal !is GoalSpec.Collect) return@forEachIndexed
                val need = goal.count - progress[index]
                if (need <= 0) return@forEachIndexed
                val counted = event.tiles.filter { it.tile.color == goal.color }.take(need)
                if (counted.isEmpty()) return@forEachIndexed
                progress[index] += counted.size
                out += BoardEvent.GoalCollected(
                    goalIndex = index,
                    positions = counted.map { it.pos },
                    tiles = counted.map { it.tile },
                    remaining = goal.count - progress[index],
                )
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
        fun start(level: LevelSpec, seed: Long): GameSession = GameSession(
            level = level,
            engine = level.buildEngine(level.seed ?: seed),
            movesLeft = level.moves,
            movesUsed = 0,
            progress = IntArray(level.goals.size),
            status = SessionStatus.PLAYING,
            movesLeftAtWin = 0,
        )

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
            )
        }
    }
}
