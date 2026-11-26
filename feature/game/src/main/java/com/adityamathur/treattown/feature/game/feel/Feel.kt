package com.adityamathur.treattown.feature.game.feel

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import com.adityamathur.treattown.core.match3.BoardEvent
import com.adityamathur.treattown.core.match3.SpecialType
import com.adityamathur.treattown.feature.game.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Collections
import java.util.EnumMap
import javax.inject.Inject
import javax.inject.Singleton

enum class Sfx { SWAP, BOUNCE, MATCH, SPECIAL, ROCKET, BOMB, RAINBOW, OBSTACLE, WIN, FAIL, STAR, TAP }

enum class Haptic { LIGHT, MEDIUM, HEAVY, REJECT, CONFIRM }

/** What the player hears and feels for one board event. [rate] is the SoundPool playback rate (pitch). */
data class Cue(val sfx: Sfx, val rate: Float = 1f, val haptic: Haptic? = null)

/** Pure mapping from board events to sounds and haptics (unit tested). */
object FeelCues {
    /** Each cascade step plays the match sound a little higher. */
    fun matchRate(depth: Int): Float = (1f + 0.12f * (depth - 1)).coerceIn(1f, 2f)

    fun cue(e: BoardEvent): Cue? = when (e) {
        is BoardEvent.Swap -> Cue(Sfx.SWAP)
        is BoardEvent.InvalidSwapBounce -> Cue(Sfx.BOUNCE, haptic = Haptic.REJECT)
        is BoardEvent.Match -> Cue(Sfx.MATCH, matchRate(e.depth), if (e.depth >= 2) Haptic.LIGHT else null)
        is BoardEvent.SpecialCreated -> Cue(Sfx.SPECIAL, haptic = Haptic.MEDIUM)
        is BoardEvent.SpecialActivated -> {
            val combo = e.comboWith != null && e.tileId != null
            when (e.type) {
                SpecialType.ROCKET_H, SpecialType.ROCKET_V, SpecialType.KITE ->
                    Cue(Sfx.ROCKET, haptic = if (combo) Haptic.HEAVY else Haptic.MEDIUM)
                SpecialType.BOMB -> Cue(Sfx.BOMB, haptic = Haptic.HEAVY)
                SpecialType.RAINBOW -> Cue(Sfx.RAINBOW, haptic = Haptic.HEAVY)
            }
        }
        is BoardEvent.ObstacleHit -> Cue(Sfx.OBSTACLE)
        is BoardEvent.Shuffle -> Cue(Sfx.SWAP, rate = 0.8f)
        is BoardEvent.GiftExited -> Cue(Sfx.STAR, haptic = Haptic.CONFIRM)
        is BoardEvent.TreatBonus -> Cue(Sfx.SPECIAL, rate = 1.2f, haptic = Haptic.CONFIRM)
        else -> null
    }
}

/** Short sound effects through SoundPool. Muted by the Sound switch in Settings. */
@Singleton
class SoundEffects @Inject constructor(@ApplicationContext private val context: Context) {
    @Volatile
    var enabled: Boolean = true

    private var pool: SoundPool? = null
    private val ids = EnumMap<Sfx, Int>(Sfx::class.java)
    private val loaded: MutableSet<Int> = Collections.synchronizedSet(HashSet())
    private val lastPlayed = EnumMap<Sfx, Long>(Sfx::class.java)

    fun load() {
        if (pool != null) return
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val p = SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(attributes).build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id }
        Sfx.entries.forEach { ids[it] = p.load(context, rawRes(it), 1) }
        pool = p
    }

    fun play(sfx: Sfx, rate: Float = 1f, volume: Float = 0.8f) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[sfx] ?: return
        if (id !in loaded) return
        // Many identical events in one frame (big cascades) would only add noise.
        val now = SystemClock.uptimeMillis()
        if (now - (lastPlayed[sfx] ?: 0L) < MIN_GAP_MS) return
        lastPlayed[sfx] = now
        p.play(id, volume, volume, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    private fun rawRes(sfx: Sfx): Int = when (sfx) {
        Sfx.SWAP -> R.raw.sfx_swap
        Sfx.BOUNCE -> R.raw.sfx_bounce
        Sfx.MATCH -> R.raw.sfx_match
        Sfx.SPECIAL -> R.raw.sfx_special
        Sfx.ROCKET -> R.raw.sfx_rocket
        Sfx.BOMB -> R.raw.sfx_bomb
        Sfx.RAINBOW -> R.raw.sfx_rainbow
        Sfx.OBSTACLE -> R.raw.sfx_obstacle
        Sfx.WIN -> R.raw.sfx_win
        Sfx.FAIL -> R.raw.sfx_fail
        Sfx.STAR -> R.raw.sfx_star
        Sfx.TAP -> R.raw.sfx_tap
    }

    private companion object {
        const val MAX_STREAMS = 8
        const val MIN_GAP_MS = 45L
    }
}

/** Haptics through the view (no VIBRATE permission needed; follows the system touch-feedback setting). */
fun View.perform(haptic: Haptic) {
    val constant = when (haptic) {
        Haptic.LIGHT -> HapticFeedbackConstants.CLOCK_TICK
        Haptic.MEDIUM -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.HEAVY -> HapticFeedbackConstants.LONG_PRESS
        Haptic.REJECT -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        Haptic.CONFIRM -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK
    }
    performHapticFeedback(constant)
}
