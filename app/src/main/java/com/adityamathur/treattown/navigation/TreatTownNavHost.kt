package com.adityamathur.treattown.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.adityamathur.treattown.debugtools.DebugTools
import com.adityamathur.treattown.debugtools.DebugTools.debugDestinations
import com.adityamathur.treattown.feature.game.GameRoute
import com.adityamathur.treattown.feature.game.LevelStartRoute
import com.adityamathur.treattown.feature.game.gameScreen
import com.adityamathur.treattown.feature.game.levelStartDialog
import com.adityamathur.treattown.feature.meta.map.MapRoute
import com.adityamathur.treattown.feature.meta.map.mapScreen
import com.adityamathur.treattown.feature.meta.town.TownRoute
import com.adityamathur.treattown.feature.meta.town.townScreen

/**
 * Town (home) -> level-start popup -> game -> (win) next level's popup, or back to where
 * the level was opened (town or map). Debug builds add the level editor (DEV on the map).
 */
@Composable
fun TreatTownNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = TownRoute) {
        townScreen(
            onPlay = { level -> nav.navigate(LevelStartRoute(level)) },
            onMap = { nav.navigate(MapRoute) },
            debugTools = DebugTools.ENABLED,
        )
        mapScreen(
            onLevelSelected = { level -> nav.navigate(LevelStartRoute(level)) },
            onDebugTools = if (DebugTools.ENABLED) ({ nav.navigate(DebugTools.entryRoute) }) else null,
        )
        levelStartDialog(
            onPlay = { level, specials ->
                nav.navigate(GameRoute(level, startSpecials = specials)) {
                    popUpTo<LevelStartRoute> { inclusive = true }
                }
            },
            onDismiss = { nav.popBackStack() },
        )
        gameScreen(
            onExit = { nav.popBackStack() },
            onNextLevel = { current ->
                nav.navigate(LevelStartRoute(current + 1)) {
                    popUpTo<GameRoute> { inclusive = true }
                }
            },
        )
        debugDestinations(nav)
    }
}
