package org.bookduet.library.history

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceProblem

/** Keeps the reader signed in to a service, whose keys last a few days. */
@SingleIn(AppScope::class)
@Inject
class AccountLogin(private val secrets: Secrets, private val clock: Clock) {
    /** A key can be changed for a new one only once, so no two may try. */
    private val one = Mutex()

    data class SignedIn(val toRate: Boolean)

    /** Null when the reader isn't signed in. */
    suspend fun of(account: Account): SignedIn? =
        secrets.of(account.secrets).takeIf { Token in it }?.let { SignedIn(it[Rates].toBoolean()) }

    suspend fun keep(account: Account, tokens: Tokens, toRate: Boolean) = secrets.keep(
        account.secrets,
        mapOf(
            Token to tokens.token,
            Renew to tokens.renew,
            Until to "${clock.millis() + tokens.seconds * SecondMillis}",
            At to "${clock.millis()}",
            Rates to "$toRate"
        )
    )

    /** The key to ask with, a new one each day. Throws a [SourceProblem]. */
    suspend fun token(account: Account): String = one.withLock {
        val kept = secrets.of(account.secrets)
        val token = kept[Token] ?: throw SourceProblem.WrongLogin()
        if (clock.millis() - kept.time(At) < Day) return token
        try {
            val new = account.signIn.renew(kept[Renew].orEmpty())
            keep(account, new, kept[Rates].toBoolean())
            new.token
        } catch (gone: SourceProblem.WrongLogin) {
            secrets.forget(account.secrets)
            throw gone
        } catch (away: SourceProblem) {
            if (clock.millis() < kept.time(Until)) token else throw away
        }
    }

    /** The phone forgets the key also when the service can't be told. */
    suspend fun leave(account: Account) {
        // One that is being changed for a new one is left once it is changed.
        val renew = one.withLock { secrets.of(account.secrets)[Renew].also { secrets.forget(account.secrets) } }
        try {
            if (renew != null) account.signIn.leave(renew)
        } catch (_: SourceProblem) {
            // It ends there by itself, or on the service's own page.
        }
    }

    private fun Map<String, String>.time(name: String) = this[name]?.toLongOrNull() ?: 0

    companion object {
        /** The name of the key in [Secrets]. */
        const val Token = "token"
        private const val Renew = "renew"
        private const val Until = "until"
        private const val At = "at"
        private const val Rates = "rates"
        private const val SecondMillis = 1_000L
        private val Day = Duration.ofDays(1).toMillis()
    }
}
