package com.adityamathur.treattown.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import com.adityamathur.treattown.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The looping background tune (MediaPlayer). Plays only while the app is on screen, the
 * Music switch is on and no other app holds audio focus (a call, a podcast, music).
 */
@Singleton
class MusicPlayer @Inject constructor(@ApplicationContext private val context: Context) {
    private var player: MediaPlayer? = null
    private var wanted = false
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (wanted) player?.apply { setVolume(VOLUME, VOLUME); start() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.setVolume(VOLUME / 4, VOLUME / 4)
            else -> player?.pause()
        }
    }

    private val focusRequest: AudioFocusRequest? =
        if (Build.VERSION.SDK_INT >= 26) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
        } else {
            null
        }

    /** Starts or resumes the loop. */
    fun play() {
        wanted = true
        // Below Android 8 there is no focus API without deprecated calls: just play.
        if (focusRequest != null && audio.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val p = player ?: MediaPlayer.create(context, R.raw.music_town, attributes, audio.generateAudioSessionId())?.apply {
            isLooping = true
            setVolume(VOLUME, VOLUME)
        }?.also { player = it } ?: return
        if (!p.isPlaying) p.start()
    }

    /** Pauses (app in the background or Music switched off). */
    fun pause() {
        wanted = false
        player?.takeIf { it.isPlaying }?.pause()
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
    }

    private companion object {
        const val VOLUME = 0.45f
    }
}
