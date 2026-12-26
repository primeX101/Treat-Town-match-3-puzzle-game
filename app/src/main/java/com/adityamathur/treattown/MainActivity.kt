package com.adityamathur.treattown

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.adityamathur.treattown.audio.MusicPlayer
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.ScreenRotation
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.core.data.Track
import com.adityamathur.treattown.navigation.TreatTownNavHost
import com.adityamathur.treattown.notifications.ReminderScheduler
import com.adityamathur.treattown.platform.AdsManager
import com.adityamathur.treattown.platform.InAppUpdates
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

    @Inject lateinit var ads: AdsManager

    @Inject lateinit var store: Store

    @Inject lateinit var updates: InAppUpdates

    @Inject lateinit var analytics: Analytics

    private val updateLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TreatTownTheme {
                TreatTownNavHost(updates)
            }
        }
        if (savedInstanceState == null) {
            // Consent first: no ad is requested before Google's consent check finishes.
            ads.gatherConsent(this)
            // Verify purchases on every app start (grants anything pending, mirrors remove_ads).
            store.refresh()
            updates.check(updateLauncher)
            trackNotificationOpen(intent)
        }
        // Rotation follows the Settings choice. "Auto" turns with the phone to use the whole screen.
        lifecycleScope.launch {
            player.settings.map { it.rotation }.distinctUntilChanged().collect { r ->
                requestedOrientation = when (r) {
                    ScreenRotation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    ScreenRotation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    ScreenRotation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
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

    /** Full screen: the system bars hide and slide back in with a swipe from the edge. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        trackNotificationOpen(intent)
    }

    override fun onResume() {
        super.onResume()
        updates.onResume()
    }

    override fun onDestroy() {
        if (isFinishing) updates.stop()
        super.onDestroy()
    }

    private fun trackNotificationOpen(intent: Intent?) {
        intent?.getStringExtra(ReminderScheduler.EXTRA_TYPE)?.let { type ->
            Track.notificationOpen(analytics, type.lowercase())
            intent.removeExtra(ReminderScheduler.EXTRA_TYPE)
        }
    }

    /** Plan the next reminder whenever the player leaves the app. */
    override fun onStop() {
        super.onStop()
        lifecycleScope.launch { ReminderScheduler.schedule(applicationContext) }
    }
}
