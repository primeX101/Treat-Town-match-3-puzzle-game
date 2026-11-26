package com.adityamathur.treattown.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.adityamathur.treattown.feature.game.GameRoute
import com.adityamathur.treattown.feature.game.LevelStartRoute
import com.adityamathur.treattown.feature.game.gameScreen
import com.adityamathur.treattown.feature.game.levelStartDialog
import com.adityamathur.treattown.feature.meta.map.MapRoute
import com.adityamathur.treattown.feature.meta.map.mapScreen

/**
 * Map -> level-start popup -> game -> (win) next level's start popup / (any) back to map.
 * The Home/Town view becomes the start destination in M5.
 */
@Composable
fun TreatTownNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = MapRoute) {
        mapScreen(onLevelSelected = { level -> nav.navigate(LevelStartRoute(level)) })
        levelStartDialog(
            onPlay = { level ->
                nav.navigate(GameRoute(level)) { popUpTo(MapRoute) }
            },
            onDismiss = { nav.popBackStack() },
        )
        gameScreen(
            onExit = { nav.popBackStack(MapRoute, inclusive = false) },
            onNextLevel = { current ->
                nav.navigate(LevelStartRoute(current + 1)) { popUpTo(MapRoute) }
            },
        )
    }
}
