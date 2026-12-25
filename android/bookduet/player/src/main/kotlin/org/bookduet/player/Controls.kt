package org.bookduet.player

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player as SoundPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import org.bookduet.store.Books
import org.bookduet.store.Work

/** Answers the phone's own controls and cars: which buttons there are, and which books. */
@OptIn(UnstableApi::class)
@Inject
internal class Controls(
    private val context: Context,
    private val player: Player,
    private val books: Books,
    private val lastBook: LastBook,
    private val scope: CoroutineScope
) : MediaLibrarySession.Callback {

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(Sleep)
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands.build()).build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle
    ): ListenableFuture<SessionResult> {
        if (customCommand != Sleep) return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        player.sleepOrNot()
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    /** A play button after the app was ended or the phone started anew. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
        val work = lastBook.work?.let { books.work(it).first() } ?: throw UnsupportedOperationException("No last book")
        MediaSession.MediaItemsWithStartPosition(listOf(work.asItem()), 0, 0)
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>
    ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems)

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (!maySee(browser)) {
            return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
        }
        val root = item(
            Root,
            MediaMetadata.Builder().setTitle(context.getString(R.string.car_your_books)),
            folder = true
        )
        return Futures.immediateFuture(LibraryResult.ofItem(root, params))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        if (parentId != Root || !maySee(browser)) {
            return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }
        val size = pageSize.coerceAtMost(LongestList)
        LibraryResult.ofItemList(books.audio(page * size, size).map { it.asItem() }, params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
        if (!maySee(browser)) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
        mediaId.toLongOrNull()?.let { books.work(it).first() }?.let { LibraryResult.ofItem(it.asItem(), null) }
            ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }

    /** The titles of someone's books are for their car and the phone, not for any app that asks. */
    private fun maySee(browser: MediaSession.ControllerInfo) =
        browser.isTrusted || browser.packageName == context.packageName

    private fun Work.asItem() = item(
        "$id",
        MediaMetadata.Builder().setTitle(title).setArtist(author).setArtworkUri(cover?.let(::pictureAt)),
        folder = false
    )

    private fun item(id: String, said: MediaMetadata.Builder, folder: Boolean) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(said.setIsBrowsable(folder).setIsPlayable(!folder).build()).build()

    private companion object {
        const val Root = "books"

        /** As many as a driver should look through. */
        const val LongestList = 100
    }
}

private val Sleep = SessionCommand("org.bookduet.SLEEP", Bundle.EMPTY)

/** Beside play: back, forward, and the sleep timer, to be started in the dark without opening the app. */
@OptIn(UnstableApi::class)
internal fun buttons(context: Context, likes: Likes, sleeping: Boolean): List<CommandButton> = listOf(
    CommandButton.Builder(backIcon(likes.back)).setPlayerCommand(SoundPlayer.COMMAND_SEEK_BACK)
        .setDisplayName(context.getString(R.string.back_by_seconds, likes.back))
        .setSlots(CommandButton.SLOT_BACK).build(),
    CommandButton.Builder(forwardIcon(likes.forward))
        .setPlayerCommand(SoundPlayer.COMMAND_SEEK_FORWARD)
        .setDisplayName(context.getString(R.string.forward_by_seconds, likes.forward))
        .setSlots(CommandButton.SLOT_FORWARD).build(),
    CommandButton.Builder(CommandButton.ICON_UNDEFINED).setCustomIconResId(R.drawable.ic_sleep).setSessionCommand(Sleep)
        .setDisplayName(context.getString(if (sleeping) R.string.sleep_stop else R.string.sleep_start))
        .setSlots(CommandButton.SLOT_OVERFLOW).build()
)

@OptIn(UnstableApi::class)
@Suppress("MagicNumber") // The icons there are.
private fun backIcon(seconds: Int) = when (seconds) {
    5 -> CommandButton.ICON_SKIP_BACK_5
    10 -> CommandButton.ICON_SKIP_BACK_10
    15 -> CommandButton.ICON_SKIP_BACK_15
    30 -> CommandButton.ICON_SKIP_BACK_30
    else -> CommandButton.ICON_SKIP_BACK
}

@OptIn(UnstableApi::class)
@Suppress("MagicNumber")
private fun forwardIcon(seconds: Int) = when (seconds) {
    5 -> CommandButton.ICON_SKIP_FORWARD_5
    10 -> CommandButton.ICON_SKIP_FORWARD_10
    15 -> CommandButton.ICON_SKIP_FORWARD_15
    30 -> CommandButton.ICON_SKIP_FORWARD_30
    else -> CommandButton.ICON_SKIP_FORWARD
}
