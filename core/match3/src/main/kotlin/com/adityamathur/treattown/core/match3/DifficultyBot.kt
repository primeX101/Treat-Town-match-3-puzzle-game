package com.adityamathur.treattown.core.match3

import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Greedy auto-player used to measure level difficulty: every turn it plays the engine's
 * best-ranked move (combos and specials first, then goal progress). The same ranking
 * drives the in-game hint, so "bot difficulty" and "hint difficulty" stay consistent.
 */
object DifficultyBot {

    data class Game(val won: Boolean, val movesLeft: Int, val score: Int)

    data class Stats(
        val games: Int,
        val wins: Int,
        /** Average moves left when winning (0 if never won). */
        val avgMovesLeft: Double,
        /** Scores of won games, sorted ascending (for star thresholds). */
        val winScores: List<Int>,
    ) {
        val winRate: Double get() = if (games == 0) 0.0 else wins.toDouble() / games
    }

    fun play(level: LevelSpec, seed: Long): Game {
        val session = GameSession.start(level.copy(seed = null), seed)
        while (session.status == SessionStatus.PLAYING) {
            val move = session.hint() ?: break
            session.swap(move.a, move.b)
        }
        val won = session.status == SessionStatus.WON
        return Game(won, if (won) session.movesLeftAtWin else 0, session.score)
    }

    /** Plays [games] attempts with seeds `seedBase + i`, in parallel on [pool] if given. */
    fun evaluate(level: LevelSpec, games: Int, seedBase: Long = 1L, pool: ExecutorService? = null): Stats {
        val results = if (pool == null) {
            (0 until games).map { play(level, seedBase + it) }
        } else {
            pool.invokeAll((0 until games).map { i -> Callable { play(level, seedBase + i) } }).map { it.get() }
        }
        val wins = results.filter { it.won }
        return Stats(
            games = games,
            wins = wins.size,
            avgMovesLeft = if (wins.isEmpty()) 0.0 else wins.map { it.movesLeft }.average(),
            winScores = wins.map { it.score }.sorted(),
        )
    }

    fun newPool(): ExecutorService = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
}
