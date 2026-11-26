package com.adityamathur.treattown

import android.app.Application
import com.adityamathur.treattown.notifications.ReminderScheduler
import com.adityamathur.treattown.platform.CurrentActivity
import com.adityamathur.treattown.platform.Firebase
import com.adityamathur.treattown.platform.LiveRemoteConfig
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TreatTownApp : Application() {
    @Inject lateinit var currentActivity: CurrentActivity

    @Inject lateinit var remoteConfig: LiveRemoteConfig

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(currentActivity)
        ReminderScheduler.createChannel(this)
        Firebase.setUpCrashlytics(this)
        remoteConfig.start()
    }
}
