package org.bookduet.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What Android starts by itself finds the app's one player here. */
interface HasPlayer {
    val playing: PlayerParts
}

/** What the service and the button receiver are made of. */
@Inject
class PlayerParts internal constructor(
    internal val player: Player,
    internal val controls: Controls,
    internal val lastBook: LastBook
)

private val Context.parts get() = (applicationContext as HasPlayer).playing

/**
 * Shows the player to the phone: the notification, the lock screen, headsets, watches and cars. It is in the foreground
 * as long as something is heard, so that Android leaves it alone when the app is swiped away.
 */
@OptIn(UnstableApi::class)
class PlayerService : MediaLibraryService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaLibrarySession

    override fun onCreate() {
        super.onCreate()
        val player = parts.player
        val shown = SessionPlayer(player)
        session = MediaLibrarySession.Builder(this, shown, parts.controls)
            .setBitmapLoader(Pictures(this, scope))
            .setSessionActivity(openPlayer(this))
            .build()
        addSession(session)
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).setChannelName(R.string.playing_channel).build()
                .apply { setSmallIcon(R.drawable.ic_playing) }
        )
        scope.launch { player.now.collect { shown.refresh() } }
        scope.launch {
            combine(player.likes, player.now.map { it?.sleep != null }.distinctUntilChanged()) { likes, sleeping ->
                buttons(this@PlayerService, likes, sleeping)
            }.collect(session::setMediaButtonPreferences)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /** The app was swiped away. A voice goes on; a book that is paused needs no service. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = parts.player
        player.saveNow()
        if (player.now.value?.paused != false) {
            player.stop()
            stopSelf()
        }
    }

    override fun onDestroy() {
        parts.player.saveNow()
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    companion object {
        /** Asks the app to show what is playing. */
        const val Show = "org.bookduet.SHOW_PLAYER"

        private fun openPlayer(context: Context): PendingIntent {
            val app = checkNotNull(
                context.packageManager.getLaunchIntentForPackage(context.packageName)
            ).setAction(Show)
            return PendingIntent.getActivity(
                context,
                0,
                app,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }
}

/** A play button pressed while the app isn't running. Without a last book there is nothing to start for. */
@OptIn(UnstableApi::class)
class PlayButtonReceiver : MediaButtonReceiver() {
    override fun shouldStartForegroundService(context: Context, intent: Intent) = context.parts.lastBook.work != null
}
