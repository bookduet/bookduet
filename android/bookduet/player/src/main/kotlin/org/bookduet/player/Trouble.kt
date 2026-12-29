package org.bookduet.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.util.Locale
import org.bookduet.library.WhySilent
import org.bookduet.player.text.NoWords
import org.bookduet.sources.SourceProblem

/** Why nothing is heard, as far as it makes a difference to the reader. */
internal sealed interface Trouble {
    data object Connection : Trouble
    data object Login : Trouble
    data object Gone : Trouble
    data object Damaged : Trouble
    data object VoiceFails : Trouble
    data object ServerVoiceFails : Trouble
    data class Silent(val why: WhySilent) : Trouble
    data class NoVoice(val language: Locale, val online: Boolean) : Trouble
}

@OptIn(UnstableApi::class)
internal fun troubleOf(problem: Throwable): Trouble =
    generateSequence(problem) { it.cause }.firstNotNullOfOrNull { cause ->
        when (cause) {
            is NoVoice -> Trouble.NoVoice(cause.language, cause.online)
            is NoWords -> Trouble.Silent(cause.why)
            is CantSay -> Trouble.VoiceFails
            is ServerCantSay -> Trouble.ServerVoiceFails
            is SourceProblem.WrongLogin -> Trouble.Login
            is SourceProblem.Unreachable, is SourceProblem.OtherServer -> Trouble.Connection
            is SourceProblem.NotFound, is FileNotFoundException -> Trouble.Gone
            is HttpDataSource.InvalidResponseCodeException -> troubleOf(cause.responseCode)
            is HttpDataSource.HttpDataSourceException -> Trouble.Connection
            is PlaybackException -> Trouble.Connection.takeIf { cause.errorCode in Network }
            else -> null
        }
    } ?: Trouble.Damaged

private fun troubleOf(answer: Int) = when (answer) {
    HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> Trouble.Login
    HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_GONE -> Trouble.Gone
    else -> Trouble.Connection
}

internal fun Context.say(trouble: Trouble): String = when (trouble) {
    Trouble.Connection -> getString(R.string.no_connection)
    Trouble.Login -> getString(R.string.sign_in_again)
    Trouble.Gone -> getString(R.string.file_gone)
    Trouble.Damaged -> getString(R.string.file_damaged)
    Trouble.VoiceFails -> getString(R.string.voice_fails)
    Trouble.ServerVoiceFails -> getString(R.string.server_voice_fails)
    is Trouble.Silent -> getString(trouble.why.text)
    is Trouble.NoVoice ->
        getString(
            if (trouble.online) R.string.only_online_voice else R.string.no_voice,
            trouble.language.displayLanguage
        )
}

/** How long to wait before each new try. Null once it makes no sense to go on by itself. */
internal class Retries {
    private var tries = 0
    private var waited = 0L

    fun next(): Long? {
        if (waited >= Longest) return null
        return Waits.getOrElse(tries++) { Waits.last() }.also { waited += it }
    }

    fun reset() {
        tries = 0
        waited = 0
    }

    private companion object {
        val Waits = listOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L)
        const val Longest = 10 * 60_000L
    }
}

private val Network = setOf(
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
)
