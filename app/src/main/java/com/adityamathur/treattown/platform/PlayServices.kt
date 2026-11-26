package com.adityamathur.treattown.platform

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.adityamathur.treattown.core.data.ReviewPrompter
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.review.ReviewManagerFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Play In-App Review. The 30-day limit is ours ([com.adityamathur.treattown.core.data.ReviewRules]);
 * Google Play adds its own quota and may show nothing, which is expected.
 */
@Singleton
class PlayReview @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val activities: CurrentActivity,
) : ReviewPrompter {
    override fun maybeAsk() {
        val activity = activities.activity ?: return
        val manager = ReviewManagerFactory.create(context)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful) manager.launchReviewFlow(activity, task.result) else Log.w("Review", "No review flow: ${task.exception?.message}")
        }
    }
}

/** Play In-App Updates, flexible: downloads in the background, then a "Restart" banner. */
@Singleton
class InAppUpdates @Inject constructor(@param:ApplicationContext context: Context) {
    private val manager: AppUpdateManager = AppUpdateManagerFactory.create(context)

    private val _readyToInstall = MutableStateFlow(false)
    val readyToInstall: StateFlow<Boolean> = _readyToInstall.asStateFlow()

    private val listener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) _readyToInstall.value = true
    }

    /** On app start: offers an available update (Google Play shows its own dialog). */
    fun check(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        manager.registerListener(listener)
        manager.appUpdateInfo.addOnSuccessListener { info ->
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> _readyToInstall.value = true
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) ->
                    manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
            }
        }.addOnFailureListener { Log.i("Updates", "No update info (not installed from Google Play?): ${it.message}") }
    }

    /** Back from the background: an update may have finished downloading meanwhile. */
    fun onResume() {
        manager.appUpdateInfo.addOnSuccessListener { if (it.installStatus() == InstallStatus.DOWNLOADED) _readyToInstall.value = true }
    }

    fun install() = manager.completeUpdate()

    fun stop() = manager.unregisterListener(listener)
}
