package com.adityamathur.treattown.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The resumed activity, so ads, billing and review can show over the current screen
 * without view models holding an Activity. Weakly held: never leaks.
 */
@Singleton
class CurrentActivity @Inject constructor() : Application.ActivityLifecycleCallbacks {
    private var ref = WeakReference<Activity>(null)

    val activity: Activity? get() = ref.get()?.takeUnless { it.isFinishing || it.isDestroyed }

    override fun onActivityResumed(activity: Activity) {
        ref = WeakReference(activity)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (ref.get() === activity) ref = WeakReference(null)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
