package com.adityamathur.treattown.levelbot

import com.adityamathur.treattown.core.match3.DifficultyBot
import com.adityamathur.treattown.core.match3.GoalSpec
import com.adityamathur.treattown.core.match3.LevelSpec
import java.util.concurrent.ExecutorService
import kotlin.math.roundToInt

data class LevelReport(
    val level: LevelSpec,
    val stats: DifficultyBot.Stats,
    val band: ClosedFloatingPointRange<Double>,
) {
    val inBand: Boolean get() = stats.winRate in band

    fun csvRow(): String = listOf(
        level.id,
        level.difficulty,
        level.moves,
        stats.games,
        "%.3f".format(java.util.Locale.ROOT, stats.winRate),
        "%.2f".format(java.util.Locale.ROOT, stats.avgMovesLeft),
        "%.2f".format(java.util.Locale.ROOT, band.start),
        "%.2f".format(java.util.Locale.ROOT, band.endInclusive),
        inBand,
        level.starScores.joinToString("|"),
    ).joinToString(",")

    companion object {
        const val CSV_HEADER = "level,difficulty,moves,games,win_rate,avg_moves_left,target_min,target_max,in_band,star_scores"
    }
}

/**
 * Finds the move count that puts the bot's win rate into the level's target band, then
 * sets star scores from the scores of winning games.
 */
class Tuner(private val pool: ExecutorService, private val searchGames: Int = 60, private val finalGames: Int = 200) {

    /**
     * Moves stay in a playable range ([MIN_MOVES]..[MAX_MOVES]). Inside it, binary-search
     * the fewest moves that reach the band. If the level is too easy even at the minimum,
     * its goals grow; if it is too hard even at the maximum, they shrink; then search again.
     */
    fun tune(level: LevelSpec, tuneMoves: Boolean, log: (String) -> Unit): LevelReport {
        val band = LevelPlan.targetBand(level.id, level.difficulty)
        var tuned = level
        if (tuneMoves) {
            var candidate = level
            for (round in 0 until MAX_ROUNDS) {
                val cache = HashMap<Int, Double>()
                val current = candidate
                fun rate(m: Int) = cache.getOrPut(m) {
                    DifficultyBot.evaluate(current.copy(moves = m), searchGames, seedBase = 10_000L + level.id * 1_000L + round * 97L, pool = pool).winRate
                }
                var lo = MIN_MOVES
                var hi = MAX_MOVES
                while (lo < hi) {
                    val mid = (lo + hi) / 2
                    if (rate(mid) >= band.start) hi = mid else lo = mid + 1
                }
                val moves = lo
                val r = rate(moves)
                tuned = candidate.copy(moves = moves)
                val adjusted = when {
                    moves == MIN_MOVES && r > band.endInclusive -> scaleGoals(candidate, HARDER)
                    moves == MAX_MOVES && r < band.start -> scaleGoals(candidate, EASIER)
                    else -> null
                }
                log("  level ${level.id} round $round: moves $moves, rate ${"%.2f".format(java.util.Locale.ROOT, r)}" + if (adjusted != null) " -> adjusting goals" else "")
                if (adjusted == null || adjusted == candidate) break
                candidate = adjusted
            }
        }
        var stats = DifficultyBot.evaluate(tuned, finalGames, seedBase = 1L, pool = pool)
        if (tuneMoves) {
            // Refine with the full game count: nudge moves, and when one move jumps across
            // the band, change the goal size by 10% instead.
            var lastStep = 0
            for (i in 0 until REFINE_STEPS) {
                val r = stats.winRate
                if (r in band) break
                tuned = if (r < band.start) {
                    if (lastStep < 0 || tuned.moves >= MAX_MOVES) scaleGoals(tuned, 0.9) else tuned.copy(moves = tuned.moves + 1)
                        .also { lastStep = if (it.moves != tuned.moves) 1 else lastStep }
                } else {
                    if (lastStep > 0 || tuned.moves <= MIN_MOVES) scaleGoals(tuned, 1.1) else tuned.copy(moves = tuned.moves - 1)
                        .also { lastStep = if (it.moves != tuned.moves) -1 else lastStep }
                }
                stats = DifficultyBot.evaluate(tuned, finalGames, seedBase = 1L, pool = pool)
                log("  level ${level.id} refine $i: moves ${tuned.moves}, rate ${"%.3f".format(java.util.Locale.ROOT, stats.winRate)}")
            }
        }
        tuned = tuned.copy(starScores = starScores(tuned, stats)).validate()
        return LevelReport(tuned, stats, band)
    }

    /** Grows or shrinks the scalable goals; adds a collect goal when there is nothing to grow. */
    private fun scaleGoals(level: LevelSpec, factor: Double): LevelSpec {
        var scaled = false
        val goals = level.goals.map { g ->
            when (g) {
                is GoalSpec.Collect -> GoalSpec.Collect(g.color, (g.count * factor).roundToInt().coerceIn(6, 90)).also { scaled = scaled || it != g }
                is GoalSpec.BringDown -> GoalSpec.BringDown((g.count * factor).roundToInt().coerceIn(1, 8)).also { scaled = scaled || it != g }
                is GoalSpec.Score -> GoalSpec.Score(((g.points * factor).roundToInt() / 100 * 100).coerceAtLeast(500)).also { scaled = scaled || it != g }
                is GoalSpec.ClearAll -> g
            }
        }.toMutableList()
        if (!scaled && factor > 1 && goals.size < 3) {
            val used = goals.filterIsInstance<GoalSpec.Collect>().map { it.color }.toSet()
            level.colors.firstOrNull { it !in used }?.let { goals += GoalSpec.Collect(it, 15) }
        }
        return level.copy(goals = goals)
    }

    fun evaluate(level: LevelSpec): LevelReport {
        val band = LevelPlan.targetBand(level.id, level.difficulty)
        return LevelReport(level, DifficultyBot.evaluate(level, finalGames, seedBase = 1L, pool = pool), band)
    }

    /**
     * Star marks from the bot's winning scores: 2 stars around the 40th percentile and 3
     * stars around the 75th (people make fewer specials than the bot, so these sit below
     * the bot's median). The 1-star mark is just a guide on the score bar.
     */
    private fun starScores(level: LevelSpec, stats: DifficultyBot.Stats): List<Int> {
        val scores = stats.winScores
        val scoreGoal = level.goals.filterIsInstance<GoalSpec.Score>().maxOfOrNull { it.points } ?: 0
        if (scores.size < 5) {
            val base = maxOf(scoreGoal, 1_000)
            return listOf(base, base * 2, base * 3).map(::round100)
        }
        fun pct(p: Double) = scores[((scores.size - 1) * p).roundToInt()]
        val one = round100(maxOf(scoreGoal, pct(0.10)))
        val two = maxOf(round100(pct(0.40)), one + 100)
        val three = maxOf(round100(pct(0.75)), two + 100)
        return listOf(one, two, three)
    }

    private fun round100(v: Int) = ((v + 50) / 100) * 100

    companion object {
        const val MIN_MOVES = 15
        const val MAX_MOVES = 40
        const val MAX_ROUNDS = 10
        const val REFINE_STEPS = 10
        const val HARDER = 1.35
        const val EASIER = 0.8
    }
}
