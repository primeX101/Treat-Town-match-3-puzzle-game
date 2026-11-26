package com.adityamathur.treattown.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.adityamathur.treattown.feature.game.GameRoute
import com.adityamathur.treattown.feature.game.gameScreen
import com.adityamathur.treattown.levels.LevelSelectScreen
import kotlinx.serialization.Serializable

/** Temporary level list (M2). Replaced by the Home/Town view and level map in M3/M5. */
@Serializable
data object LevelSelectRoute

@Composable
fun TreatTownNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = LevelSelectRoute) {
        composable<LevelSelectRoute> {
            LevelSelectScreen(onPlay = { level -> nav.navigate(GameRoute(level)) })
        }
        gameScreen(
            onExit = { nav.popBackStack(LevelSelectRoute, inclusive = false) },
            onNextLevel = { current ->
                nav.navigate(GameRoute(current + 1)) {
                    popUpTo(LevelSelectRoute)
                }
            },
        )
    }
}
