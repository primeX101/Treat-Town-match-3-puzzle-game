package com.adityamathur.treattown

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.adityamathur.treattown.feature.game.GamePlaceholder
import com.adityamathur.treattown.feature.meta.TownPlaceholder
import com.adityamathur.treattown.ui.theme.TreatTownTheme
import dagger.hilt.android.AndroidEntryPoint

/** Single Activity. Navigation between screens is added in M2/M3. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TreatTownTheme {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(TreatTownTheme.backgroundBrush)
                        .safeDrawingPadding()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TownPlaceholder()
                    GamePlaceholder()
                }
            }
        }
    }
}
