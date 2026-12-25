package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceProblem

/** Brings the shelves of a service the reader signed in to. Its screen keeps the key; this only uses it. */
@Inject
class AccountHistory(private val histories: Histories, private val secrets: Secrets) {

    /** The import to look through. Throws a [SourceProblem] or a [HistoryProblem]. */
    suspend fun bring(format: HistoryFormat): Long {
        val account = checkNotNull(format.account)
        val token = secrets.of(account.secrets)[Token] ?: throw SourceProblem.WrongLogin()
        return histories.bring(format, account.read(token))
    }

    companion object {
        /** The name of the key in [Secrets]. */
        const val Token = "token"
    }
}
