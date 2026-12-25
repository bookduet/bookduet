package org.bookduet.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player as SoundPlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File
import org.bookduet.library.Playing

/**
 * The player as the phone's own controls, a watch or a car see it: a list of chapters, each as long as it is, whatever
 * files or sentences are behind them.
 */
@OptIn(UnstableApi::class)
@Suppress("TooManyFunctions") // One for each button.
internal class SessionPlayer(private val player: Player) : ForwardingSimpleBasePlayer(player.deck.player) {
    private var chapters: List<Playing.Chapter> = emptyList()
    private var items: List<MediaItemData> = emptyList()

    fun refresh() = invalidateState()

    override fun getState(): State {
        val now = player.now.value
        val state = super.getState().buildUpon().setPlayerError(null)
        if (now == null) {
            return state.setPlaylist(emptyList()).setPlaybackState(SoundPlayer.STATE_IDLE)
                .setAvailableCommands(ToStart).build()
        }
        val playing = !now.paused
        return state
            .setAvailableCommands(Commands)
            .setPlaylist(itemsOf(now))
            .setCurrentMediaItemIndex(now.chapterIndex)
            .setContentPositionMs { player.now.value?.let { it.atMillis - it.startOfChapter() } ?: 0 }
            .setContentBufferedPositionMs { player.now.value?.let { it.atMillis - it.startOfChapter() } ?: 0 }
            .setTotalBufferedDurationMs { 0 }
            .setPlayWhenReady(playing, SoundPlayer.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(stateOf(now))
            .setIsLoading(false)
            .setSeekBackIncrementMs(player.likes.value.back * MillisPerSecond)
            .setSeekForwardIncrementMs(player.likes.value.forward * MillisPerSecond)
            .setPlaybackParameters(PlaybackParameters(now.speed))
            .build()
    }

    /** A book that waits for the network or is being opened is still played: the phone must not end the service. */
    private fun stateOf(now: Playing) = when {
        now.finished -> SoundPlayer.STATE_ENDED
        now.paused || player.deck.player.isPlaying -> SoundPlayer.STATE_READY
        else -> SoundPlayer.STATE_BUFFERING
    }

    private fun Playing.startOfChapter() = chapters.getOrNull(chapterIndex)?.atMillis ?: 0

    private fun itemsOf(now: Playing): List<MediaItemData> {
        if (now.chapters === chapters && items.isNotEmpty() && now.chapters.isNotEmpty()) return items
        chapters = now.chapters
        items = now.chapters.ifEmpty { listOf(Playing.Chapter(now.title, 0)) }.mapIndexed { index, chapter ->
            val end = now.chapters.getOrNull(index + 1)?.atMillis ?: now.ofMillis
            val said = MediaMetadata.Builder().setTitle(chapter.title).setArtist(now.title).setAlbumTitle(now.title)
                .setAlbumArtist(now.author).setArtworkUri(now.cover?.let(::pictureAt)).setTrackNumber(index + 1).build()
            MediaItemData.Builder("${now.work}/$index")
                .setMediaItem(MediaItem.Builder().setMediaId("${now.work}").setMediaMetadata(said).build())
                .setMediaMetadata(said)
                .setDurationUs(end?.let { (it - chapter.atMillis) * MicrosPerMilli } ?: Unknown)
                .setIsSeekable(end != null)
                .setIsPlaceholder(end == null)
                .build()
        }
        return items
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> = done {
        if (playWhenReady) player.resume() else player.pause()
    }

    override fun handlePrepare(): ListenableFuture<*> = done {}

    override fun handleStop(): ListenableFuture<*> = done(player::stop)

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> =
        done { player.speed(playbackParameters.speed) }

    /** The buttons of a headset or a steering wheel skip a little: a chapter is too far to go by mistake. */
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = done {
        when (seekCommand) {
            SoundPlayer.COMMAND_SEEK_TO_NEXT, SoundPlayer.COMMAND_SEEK_FORWARD ->
                player.skip(player.likes.value.forward)
            SoundPlayer.COMMAND_SEEK_TO_PREVIOUS, SoundPlayer.COMMAND_SEEK_BACK -> player.skip(-player.likes.value.back)
            else -> player.now.value?.chapters?.getOrNull(mediaItemIndex)
                ?.let { player.seek(it.atMillis + positionMs.coerceAtLeast(0)) }
        }
    }

    /** A book chosen in a car, or the last one for a play button. The item says which by its number. */
    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long
    ): ListenableFuture<*> = done { mediaItems.firstOrNull()?.mediaId?.toLongOrNull()?.let { player.play(it) } }

    private fun done(what: () -> Unit): ListenableFuture<*> {
        what()
        return Futures.immediateVoidFuture()
    }

    private companion object {
        const val MillisPerSecond = 1_000L
        const val MicrosPerMilli = 1_000L
        const val Unknown = C.TIME_UNSET

        val ToStart: SoundPlayer.Commands = SoundPlayer.Commands.Builder().addAll(
            SoundPlayer.COMMAND_PLAY_PAUSE,
            SoundPlayer.COMMAND_PREPARE,
            SoundPlayer.COMMAND_SET_MEDIA_ITEM,
            SoundPlayer.COMMAND_GET_CURRENT_MEDIA_ITEM,
            SoundPlayer.COMMAND_GET_TIMELINE,
            SoundPlayer.COMMAND_GET_METADATA,
            SoundPlayer.COMMAND_RELEASE
        ).build()

        val Commands: SoundPlayer.Commands = ToStart.buildUpon().addAll(
            SoundPlayer.COMMAND_STOP, SoundPlayer.COMMAND_SEEK_TO_DEFAULT_POSITION,
            SoundPlayer.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, SoundPlayer.COMMAND_SEEK_TO_MEDIA_ITEM,
            SoundPlayer.COMMAND_SEEK_TO_PREVIOUS, SoundPlayer.COMMAND_SEEK_TO_NEXT,
            SoundPlayer.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, SoundPlayer.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            SoundPlayer.COMMAND_SEEK_BACK, SoundPlayer.COMMAND_SEEK_FORWARD, SoundPlayer.COMMAND_SET_SPEED_AND_PITCH,
            SoundPlayer.COMMAND_GET_AUDIO_ATTRIBUTES
        ).build()
    }
}

/** A cover is an address, or a file on the phone. */
internal fun pictureAt(cover: String): Uri = if (cover.startsWith("/")) Uri.fromFile(File(cover)) else Uri.parse(cover)
