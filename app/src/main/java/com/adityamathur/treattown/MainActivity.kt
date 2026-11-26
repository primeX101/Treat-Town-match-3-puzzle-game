package com.adityamathur.treattown

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.adityamathur.treattown.audio.MusicPlayer
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.navigation.TreatTownNavHost
import com.adityamathur.treattown.notifications.ReminderScheduler
import com.adityamathur.treattown.ui.theme.TreatTownTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single Activity; every screen is a Compose destination in [TreatTownNavHost].
 * An AppCompatActivity so the in-app language picker also works below Android 13.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var music: MusicPlayer

    @Inject lateinit var player: PlayerRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TreatTownTheme {
                TreatTownNavHost()
            }
        }
        // Music follows the Settings switch while the app is on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    player.settings.map { it.music }.distinctUntilChanged().collect { on -> if (on) music.play() else music.pause() }
                } finally {
                    music.pause()
                }
            }
        }
    }

    /** Plan the next reminder whenever the player leaves the app. */
    override fun onStop() {
        super.onStop()
        lifecycleScope.launch { ReminderScheduler.schedule(applicationContext) }
    }
}
