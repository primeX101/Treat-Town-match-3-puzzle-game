package com.adityamathur.treattown.levelbot

import com.adityamathur.treattown.core.match3.DifficultyBot
import com.adityamathur.treattown.core.match3.LevelSpec
import java.io.File
import kotlin.system.exitProcess
import kotlin.system.measureTimeMillis

/**
 * Treat Town level bot.
 *
 *   ./gradlew :tools:levelbot:run                      # play every level 200x, write the CSV
 *   ./gradlew :tools:levelbot:run --args="tune"        # tune moves + stars, rewrite level files
 *   ./gradlew :tools:levelbot:run --args="generate"    # (re)create levels 11-120, then tune them
 *
 * Options: --from=N --to=N --games=N (final games per level, default 200)
 * Output: tools/levelbot/output/difficulty.csv
 */
fun main(args: Array<String>) {
    val command = args.firstOrNull { !it.startsWith("--") } ?: "run"
    fun opt(name: String) = args.firstOrNull { it.startsWith("--$name=") }?.substringAfter("=")?.toInt()
    val from = opt("from") ?: 1
    val to = opt("to") ?: LevelPlan.LEVEL_COUNT
    val games = opt("games") ?: 200

    val levelsDir = File("app/src/main/assets/levels")
    val output = File("tools/levelbot/output/difficulty.csv")
    require(levelsDir.isDirectory) { "Run from the project root (levels not found at ${levelsDir.absolutePath})" }
    output.parentFile.mkdirs()

    val pool = DifficultyBot.newPool()
    val tuner = Tuner(pool, finalGames = games)
    val reports = mutableListOf<LevelReport>()
    val time = measureTimeMillis {
        if (command == "generate") {
            val generator = LevelGenerator()
            for (id in maxOf(from, 11)..to) {
                File(levelsDir, LevelSpec.fileName(id)).writeText(generator.generate(id).toJson())
            }
            println("Generated levels ${maxOf(from, 11)}..$to")
        }
        for (id in from..to) {
            val file = File(levelsDir, LevelSpec.fileName(id))
            if (!file.exists()) continue
            val level = LevelSpec.parse(file.readText())
            val report = when (command) {
                "run" -> tuner.evaluate(level)
                // Levels 1-10 are hand-made for a first win inside a minute: only their stars are tuned.
                "tune", "generate" -> tuner.tune(level, tuneMoves = id > 10, log = ::println).also { file.writeText(it.level.toJson()) }
                else -> {
                    System.err.println("Unknown command '$command' (use run, tune or generate)")
                    exitProcess(2)
                }
            }
            reports += report
            println(report.csvRow())
        }
    }
    pool.shutdown()

    // Merge with rows for levels not run this time, so the CSV always covers every level.
    val previous = if (output.exists()) output.readLines().drop(1).associateBy { it.substringBefore(",").toInt() } else emptyMap()
    val merged = previous + reports.associate { it.level.id to it.csvRow() }
    output.writeText((listOf(LevelReport.CSV_HEADER) + merged.toSortedMap().values).joinToString("\n") + "\n")

    val outOfBand = reports.filter { !it.inBand }
    println()
    println("Levels: ${reports.size}, in band: ${reports.size - outOfBand.size}, time: ${time / 1000}s")
    if (outOfBand.isNotEmpty()) println("Out of band: " + outOfBand.joinToString { "${it.level.id}(${"%.2f".format(java.util.Locale.ROOT, it.stats.winRate)})" })
    println("Wrote ${output.path}")
}
