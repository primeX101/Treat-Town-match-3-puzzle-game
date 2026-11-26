package com.adityamathur.treattown

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.adityamathur.treattown.notifications.ReminderScheduler
import kotlinx.coroutines.launch
import com.adityamathur.treattown.navigation.TreatTownNavHost
import com.adityamathur.treattown.ui.theme.TreatTownTheme
import dagger.hilt.android.AndroidEntryPoint

/** Single Activity; every screen is a Compose destination in [TreatTownNavHost]. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TreatTownTheme {
                TreatTownNavHost()
            }
        }
    }

    /** Plan the next reminder whenever the player leaves the app. */
    override fun onStop() {
        super.onStop()
        lifecycleScope.launch { ReminderScheduler.schedule(applicationContext) }
    }
}
