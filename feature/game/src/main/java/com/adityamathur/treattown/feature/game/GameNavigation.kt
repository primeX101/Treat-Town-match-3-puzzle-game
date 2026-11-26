package com.adityamathur.treattown.feature.game

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/**
 * @param testLevelJson set by the debug level editor: play this level without touching
 *   lives, coins or progress.
 * @param startSpecials comma-separated [com.adityamathur.treattown.core.match3.SpecialType]
 *   names placed on the board before the first move (win streak + pre-level boosters).
 */
@Serializable
data class GameRoute(val levelId: Int, val testLevelJson: String? = null, val startSpecials: String = "")

fun NavGraphBuilder.gameScreen(
    onExit: () -> Unit,
    onNextLevel: (currentLevel: Int) -> Unit,
) {
    composable<GameRoute> {
        GameScreen(onExit = onExit, onNextLevel = onNextLevel)
    }
}
