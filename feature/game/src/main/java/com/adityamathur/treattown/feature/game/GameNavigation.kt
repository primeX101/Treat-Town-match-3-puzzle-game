package com.adityamathur.treattown.feature.game

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

/**
 * @param testLevelJson set by the debug level editor: play this level without touching
 *   lives, coins or progress.
 */
@Serializable
data class GameRoute(val levelId: Int, val testLevelJson: String? = null)

fun NavGraphBuilder.gameScreen(
    onExit: () -> Unit,
    onNextLevel: (currentLevel: Int) -> Unit,
) {
    composable<GameRoute> {
        GameScreen(onExit = onExit, onNextLevel = onNextLevel)
    }
}
