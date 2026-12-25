package org.bookduet.screen.connect

import org.bookduet.library.Choice
import org.bookduet.nav.To
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.sources.SourceProblem
import org.bookduet.store.CopyOfWork

// What each screen here can do. Pictures of them need none of it.

/** What the screen of a source can do. */
internal interface SourceActions {
    fun check()

    fun use(use: SourceView.Use, on: Boolean)

    fun remove()

    fun go(place: To)

    fun back()
}

/** What the form of a server can do. */
internal interface FormActions : ProblemActions {
    fun change(new: (Form) -> Form)

    fun choose(kind: SourceKind)

    fun signIn()

    fun browse()

    fun details()
}

/** What a reader can do at once about a problem. */
internal interface ProblemActions {
    fun addAs(kind: SourceKind)

    fun trust(problem: SourceProblem.Untrusted)

    fun withoutEncryption(problem: SourceProblem.NotEncrypted)
}

/** What the screen can do. */
internal interface DownloadsActions {
    fun stop(copy: CopyOfWork)

    fun again(copy: CopyOfWork)

    fun set(rule: Choice<Boolean>, on: Boolean)

    fun go(place: To)

    fun back()
}

/** What the screen can do. */
internal interface DetailsActions {
    fun change(details: ConnectionDetails)

    fun trust()

    fun chooseClient()

    fun done()
}
