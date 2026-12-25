package org.bookduet.player

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.guava.await
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class ControlsTest {
    private val listener = Listener()
    private val controls = with(listener) { Controls(context, player, database.books(), lastBook, scope) }
    private val session =
        MediaLibrarySession.Builder(
            Robolectric.setupService(Service::class.java),
            SessionPlayer(listener.player),
            controls
        )
            .build()

    class Service : MediaLibraryService() {
        override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = null
    }

    @After
    fun close() {
        session.release()
        listener.close()
    }

    @Suppress("MagicNumber")
    private fun app(trusted: Boolean) =
        MediaSession.ControllerInfo.createTestOnlyControllerInfo("some.app", 1, 1, 1, 1, trusted, Bundle.EMPTY, true)

    @Test
    fun `only the phone and a car may read the titles of the books`() {
        val work = listener.recording()
        fun title(trusted: Boolean) = waitFor { controls.onGetItem(session, app(trusted), "$work").await() }

        assertThat(title(trusted = true).value!!.mediaMetadata.title).isEqualTo("Book")
        assertThat(title(trusted = false).value).isNull()
        assertThat(title(trusted = false).resultCode).isEqualTo(SessionError.ERROR_PERMISSION_DENIED)
        val list = waitFor { controls.onGetChildren(session, app(trusted = false), "books", 0, 10, null).await() }
        assertThat(list.value).isNull()
    }
}
