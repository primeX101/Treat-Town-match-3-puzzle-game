package com.adityamathur.treattown.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.adityamathur.treattown.BuildConfig
import com.adityamathur.treattown.R
import com.adityamathur.treattown.debugtools.DebugTools
import com.adityamathur.treattown.debugtools.DebugTools.debugDestinations
import com.adityamathur.treattown.feature.game.GameRoute
import com.adityamathur.treattown.feature.game.LevelStartRoute
import com.adityamathur.treattown.feature.game.gameScreen
import com.adityamathur.treattown.feature.game.levelStartDialog
import com.adityamathur.treattown.feature.meta.map.MapRoute
import com.adityamathur.treattown.feature.meta.map.mapScreen
import com.adityamathur.treattown.feature.meta.settings.SettingsLinks
import com.adityamathur.treattown.feature.meta.settings.SettingsRoute
import com.adityamathur.treattown.feature.meta.settings.settingsScreen
import com.adityamathur.treattown.feature.meta.shop.ShopRoute
import com.adityamathur.treattown.feature.meta.shop.shopScreen
import com.adityamathur.treattown.feature.meta.town.TownRoute
import com.adityamathur.treattown.feature.meta.town.townScreen
import com.adityamathur.treattown.platform.InAppUpdates

/**
 * Town (home) -> level-start popup -> game -> (win) next level's popup, or back to where
 * the level was opened (town or map). Shop and Settings open from the home shortcuts.
 * Debug builds add the level editor (DEV on the map).
 */
@Composable
fun TreatTownNavHost(updates: InAppUpdates) {
    val nav = rememberNavController()
    val updateReady by updates.readyToInstall.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        NavHost(navController = nav, startDestination = TownRoute) {
            townScreen(
                onPlay = { level -> nav.navigate(LevelStartRoute(level)) },
                onMap = { nav.navigate(MapRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
                onShop = { nav.navigate(ShopRoute) },
                debugTools = DebugTools.ENABLED,
            )
            settingsScreen(
                onBack = { nav.popBackStack() },
                links = SettingsLinks(
                    privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                    supportEmail = BuildConfig.SUPPORT_EMAIL,
                    versionName = BuildConfig.VERSION_NAME,
                ),
                debugTools = DebugTools.ENABLED,
            )
            shopScreen(onBack = { nav.popBackStack() }, debugTools = DebugTools.ENABLED)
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
        if (updateReady) UpdateBanner(onRestart = updates::install, modifier = Modifier.align(Alignment.BottomCenter))
    }
}

/** A flexible update finished downloading: one tap restarts into the new version. */
@Composable
private fun UpdateBanner(onRestart: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF4A2E22),
        shadowElevation = 8.dp,
        modifier = modifier.safeDrawingPadding().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Text(stringResource(R.string.update_ready), color = Color.White, modifier = Modifier.weight(1f, fill = false).padding(end = 12.dp))
            Button(
                onClick = onRestart,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE85D8F)),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.update_restart)) }
        }
    }
}
