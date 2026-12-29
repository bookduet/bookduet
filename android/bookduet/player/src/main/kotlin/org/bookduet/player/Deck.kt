package org.bookduet.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as SoundPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlin.math.abs
import okhttp3.OkHttpClient

/**
 * Plays a [Reel] as one line of time. It holds only the pieces around the one that is heard, since a book the phone
 * says has thousands of them. For the main thread.
 */
@OptIn(UnstableApi::class)
internal class Deck(private val context: Context, private val http: OkHttpClient, private val listener: Listener) {

    interface Listener {
        /** Something changed that can be seen: playing or not, the piece, the speed. */
        fun changed()

        /** Stopped by the phone, as when headphones are pulled out or another app starts to play. */
        fun stoppedByPhone()

        fun ended()

        fun broke(problem: PlaybackException)
    }

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(Speech, true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private var reel: Reel? = null
    private var sounds: MediaSource.Factory? = null

    /** Where to be once the length of the piece is known, when it was only guessed. */
    private var wanted: Long? = null

    init {
        player.addListener(Heard())
    }

    /** Since the start of the book. */
    val at: Long
        get() {
            val line = reel?.line ?: return 0
            return wanted ?: line.at(Spot(piece, player.currentPosition), length())
        }

    val piece: Int get() = player.currentMediaItem?.piece() ?: 0

    fun load(reel: Reel, at: Long) {
        this.reel?.close()
        this.reel = reel
        sounds = soundsOf(context, http, reel::open)
        player.clearMediaItems()
        seek(at)
    }

    fun clear() {
        // Stopping alone would let the next book start by itself.
        player.pause()
        player.stop()
        player.clearMediaItems()
        reel?.close()
        reel = null
        wanted = null
    }

    fun seek(at: Long) {
        val reel = reel ?: return
        val spot = reel.line.spotAt(at)
        wanted = at.takeIf { reel.guessed && spot.millis > 0 }
        val index = (0 until player.mediaItemCount).find { player.getMediaItemAt(it).piece() == spot.piece }
        if (index != null) {
            player.seekTo(index, spot.millis)
        } else {
            player.setMediaSources(listOf(sourceOf(spot.piece)), 0, spot.millis)
        }
        fill()
        settle()
        if (player.playbackState == SoundPlayer.STATE_IDLE) player.prepare()
    }

    /** Fetches anew what comes after the piece that is heard. In a pause that one may start over too. */
    fun renew() {
        if (reel?.changesHeard == true && !player.playWhenReady && player.mediaItemCount > 0) {
            wanted = null
            player.setMediaSources(listOf(sourceOf(piece)), 0, 0)
            return fill()
        }
        val old = player.mediaItemCount - player.currentMediaItemIndex - 1
        // The new ones first: with nothing behind the piece that is heard, the book would be over.
        fill(from = piece + 1)
        val next = player.currentMediaItemIndex + 1
        player.removeMediaItems(next, next + old)
    }

    /** Tries once more what went wrong, from the same place. */
    fun again() = player.prepare()

    /** The length of the piece that is heard, when it may be another than was guessed. */
    private fun length(): Long? = player.duration.takeIf { reel?.guessed == true && it != C.TIME_UNSET }

    /** Moves to as far in the piece as was meant, now that its length is known. */
    private fun settle() {
        val at = wanted ?: return
        val real = length() ?: return
        val line = checkNotNull(reel).line
        val spot = line.spotAt(at)
        if (spot.piece != piece) return
        wanted = null
        val meant = spot.millis * real / line.lengthOf(spot.piece).coerceAtLeast(1)
        if (abs(meant - player.currentPosition) > Close) player.seekTo(meant)
    }

    /** Puts the next pieces behind the one that is heard, and takes away those long heard. */
    private fun fill(from: Int = player.getMediaItemAt(player.mediaItemCount - 1).piece() + 1) {
        val reel = reel ?: return
        val to = (piece + reel.ahead).coerceAtMost(reel.line.pieces - 1)
        if (from <= to) player.addMediaSources((from..to).map(::sourceOf))
        val old = player.currentMediaItemIndex - 1
        if (old > 0) player.removeMediaItems(0, old)
    }

    private fun sourceOf(piece: Int): MediaSource = checkNotNull(sounds).createMediaSource(itemOf(piece))

    private fun MediaItem.piece() = mediaId.toInt()

    private inner class Heard : SoundPlayer.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            if (reason != SoundPlayer.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            wanted = null
            fill()
        }

        override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
            if (!play && reason != SoundPlayer.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) listener.stoppedByPhone()
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == SoundPlayer.STATE_READY) settle()
            if (state == SoundPlayer.STATE_ENDED && player.mediaItemCount > 0) listener.ended()
        }

        override fun onPlayerError(error: PlaybackException) = listener.broke(error)

        override fun onEvents(player: SoundPlayer, events: SoundPlayer.Events) = listener.changed()
    }

    private companion object {
        /** A jump shorter than this isn't worth the break in the sound. */
        const val Close = 500L

        val Speech: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
    }
}
