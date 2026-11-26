package com.adityamathur.treattown.debugtools

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.adityamathur.treattown.feature.game.GameRoute

/** Debug build: developer tools are available (level editor). */
object DebugTools {
    const val ENABLED = true
    val entryRoute: Any = LevelEditorRoute

    fun NavGraphBuilder.debugDestinations(nav: NavController) {
        composable<LevelEditorRoute> {
            LevelEditorScreen(
                onTestPlay = { json -> nav.navigate(GameRoute(levelId = 0, testLevelJson = json)) },
                onBack = { nav.popBackStack() },
            )
        }
    }
}
