package org.bookduet.library.history

import dev.zacsweers.metro.Inject
import org.bookduet.sources.SourceProblem

/** Brings the shelves of a service the reader signed in to. */
@Inject
class AccountHistory(private val histories: Histories, private val login: AccountLogin) {

    /** The import to look through. Throws a [SourceProblem] or a [HistoryProblem]. */
    suspend fun bring(format: HistoryFormat): Long {
        val account = checkNotNull(format.account)
        return histories.bring(format, account.read(login.token(account)))
    }
}
