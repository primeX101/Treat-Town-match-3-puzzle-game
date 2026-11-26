package com.adityamathur.treattown

import android.app.Application
import android.os.StrictMode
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
        if (BuildConfig.DEBUG) {
            // Debug only: log disk/network work on the main thread (the usual cause of ANRs).
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().penaltyLog().build())
        }
        super.onCreate()
        registerActivityLifecycleCallbacks(currentActivity)
        ReminderScheduler.createChannel(this)
        Firebase.setUpCrashlytics(this)
        remoteConfig.start()
    }
}
