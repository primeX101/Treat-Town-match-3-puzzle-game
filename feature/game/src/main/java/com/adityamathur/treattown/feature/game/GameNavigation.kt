package com.adityamathur.treattown.feature.game

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable

@Serializable
data class GameRoute(val levelId: Int)

fun NavGraphBuilder.gameScreen(
    onExit: () -> Unit,
    onNextLevel: (currentLevel: Int) -> Unit,
) {
    composable<GameRoute> {
        GameScreen(onExit = onExit, onNextLevel = onNextLevel)
    }
}
