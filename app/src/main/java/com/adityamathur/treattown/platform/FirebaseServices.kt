package com.adityamathur.treattown.platform

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.adityamathur.treattown.BuildConfig
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.BundledRemoteConfig
import com.adityamathur.treattown.core.data.RemoteConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase only runs when app/google-services.json was present at build time. Without it
 * every call here falls back to local behaviour, so the game works fully offline either way.
 */
object Firebase {
    fun available(context: Context): Boolean =
        BuildConfig.FIREBASE_CONFIGURED && FirebaseApp.getApps(context).isNotEmpty()

    /** Crash reports from release builds only. */
    fun setUpCrashlytics(context: Context) {
        if (available(context)) FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = !BuildConfig.DEBUG
    }
}

/** Firebase Analytics (also printed to Logcat in debug builds, tag "Analytics"). */
@Singleton
class FirebaseAnalyticsLogger @Inject constructor(@param:ApplicationContext private val context: Context) : Analytics {
    private val firebase: FirebaseAnalytics? by lazy {
        if (Firebase.available(context)) FirebaseAnalytics.getInstance(context) else null
    }

    override fun log(event: String, params: Map<String, Any>) {
        if (BuildConfig.DEBUG) Log.d("Analytics", "$event $params")
        val bundle = Bundle().apply {
            params.forEach { (k, v) ->
                when (v) {
                    is Int -> putLong(k, v.toLong())
                    is Long -> putLong(k, v)
                    is Double -> putDouble(k, v)
                    is Float -> putDouble(k, v.toDouble())
                    else -> putString(k, v.toString())
                }
            }
        }
        firebase?.logEvent(event, bundle)
    }
}

/**
 * Firebase Remote Config on top of the bundled defaults. Fetched values are activated for
 * the next launch, so a session never changes rules halfway through.
 */
@Singleton
class LiveRemoteConfig @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val bundled: BundledRemoteConfig,
) : RemoteConfig {
    private val firebase: FirebaseRemoteConfig? by lazy {
        if (!Firebase.available(context)) return@lazy null
        FirebaseRemoteConfig.getInstance().apply {
            setConfigSettingsAsync(
                FirebaseRemoteConfigSettings.Builder()
                    .setMinimumFetchIntervalInSeconds(if (BuildConfig.DEBUG) 0 else 3_600)
                    .build(),
            )
            setDefaultsAsync(bundled.all())
        }
    }

    /** Called once at app start: activates last session's fetch, then fetches for next time. */
    fun start() {
        firebase?.let { rc -> rc.activate().addOnCompleteListener { rc.fetch() } }
    }

    override fun string(key: String): String? {
        val rc = firebase ?: return bundled.string(key)
        val value = rc.getValue(key)
        return if (value.source == FirebaseRemoteConfig.VALUE_SOURCE_STATIC) bundled.string(key) else value.asString()
    }
}
