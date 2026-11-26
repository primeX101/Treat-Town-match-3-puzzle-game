package com.adityamathur.treattown.core.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remote-tunable values. The app works fully offline on the bundled defaults
 * (`assets/remote_config_defaults.json`); M8 layers Firebase Remote Config on top.
 */
interface RemoteConfig {
    fun string(key: String): String?
    fun long(key: String, default: Long): Long = string(key)?.toLongOrNull() ?: default
    fun bool(key: String, default: Boolean): Boolean = string(key)?.toBooleanStrictOrNull() ?: default
}

object RemoteKeys {
    const val EVENTS = "events_json"
    const val ASSISTANCE_ENABLED = "assistance_enabled"
    const val ASSISTANCE_FAIL_THRESHOLD = "assistance_fail_threshold"
    const val ASSISTANCE_WEIGHT = "assistance_weight"
    const val INTERSTITIALS_ENABLED = "interstitials_enabled"
    const val INTERSTITIAL_MIN_LEVEL = "interstitial_min_level"
    const val INTERSTITIAL_INTERVAL_S = "interstitial_interval_s"
}

/** Reads the defaults file once. Objects and arrays are returned as JSON text. */
@Singleton
class BundledRemoteConfig @Inject constructor(@param:ApplicationContext private val context: Context) : RemoteConfig {
    private val values: Map<String, String> by lazy {
        runCatching {
            val text = context.assets.open(DEFAULTS_FILE).bufferedReader().use { it.readText() }
            parse(text)
        }.getOrDefault(emptyMap())
    }

    override fun string(key: String): String? = values[key]

    /** All defaults, for Firebase Remote Config's in-app defaults. */
    fun all(): Map<String, Any> = values

    companion object {
        const val DEFAULTS_FILE = "remote_config_defaults.json"

        fun parse(text: String): Map<String, String> =
            Json.parseToJsonElement(text).jsonObject.mapValues { (_, v) -> if (v is JsonPrimitive) v.content else v.toString() }
    }
}

/** The live event running now (or a DEV-forced one), from Remote Config. */
@Singleton
class EventProvider @Inject constructor(private val remote: RemoteConfig, private val clock: GameClock) {
    private val configs: List<EventConfig> by lazy { Events.parse(remote.string(RemoteKeys.EVENTS)) }

    fun active(p: PlayerProgress): ActiveEvent? {
        val now = clock.wallMs()
        p.debugEvent?.let { return Events.forced(it, now) }
        return Events.active(configs, now, clock.tzOffsetMs())
    }
}
