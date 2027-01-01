package com.rakaat.counter

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/**
 * One ExoPlayer for the whole app (never a new player per tap). It plays local files only.
 * Audio focus is handled by the player: a phone call or another app pauses it, and unplugging
 * headphones pauses it too. The reader releases it when the screen goes away.
 */
object AyahPlayer {
    private var player: ExoPlayer? = null
    var onEnded: (() -> Unit)? = null
    var onError: (() -> Unit)? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) onEnded?.invoke()
        }

        override fun onPlayerError(error: PlaybackException) {
            onError?.invoke()
        }
    }

    private fun get(ctx: Context): ExoPlayer = player ?: ExoPlayer.Builder(ctx.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .also { it.addListener(listener); player = it }

    fun play(ctx: Context, file: File) {
        val p = get(ctx)
        p.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        p.prepare()
        p.play()
    }

    fun stop() {
        player?.stop()
    }

    fun release() {
        player?.removeListener(listener)
        player?.release()
        player = null
        onEnded = null
        onError = null
    }
}
