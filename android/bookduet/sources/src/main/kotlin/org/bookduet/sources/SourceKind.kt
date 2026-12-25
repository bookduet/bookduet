package org.bookduet.sources

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.store.Connected

/**
 * A kind of source: one in each folder of `source/`, added to the app's set by itself with `@ContributesIntoSet`.
 * Nothing outside its folder names it. How to write one: docs/bookduet/ADDING_A_SOURCE.md.
 */
interface SourceKind {
    /** Never changes: it is in the phone's database. */
    val id: String
    val shown: Shown

    /** What to ask before connecting. Null for one that needs nothing, such as a free library. */
    val signIn: SignIn?

    /** Whether it is there without the reader adding it, on or off by [onAtFirst]. */
    val builtIn: Boolean get() = false
    val onAtFirst: Boolean get() = false

    /** Tries the answers. Gives what to remember, or throws the [SourceProblem] to show above the form. */
    suspend fun connect(answers: Answers): Connection

    /** For [Way.Browser]: the page to sign in on. What it comes back with is in [Answers.back]. */
    suspend fun browse(answers: Answers): Browse = throw SourceProblem.NoPage()

    /** Its books may be anywhere on its server, not only under the address the reader typed. */
    val scattered: Boolean get() = false

    /**
     * Whether the server at this address is of this kind. Asked, without a login, when another kind found it isn't its
     * own, and before a login goes to an address at home that isn't encrypted.
     */
    suspend fun isAt(address: String): Boolean = false

    fun open(connected: Connected, secrets: Map<String, String>): Source

    data class Shown(
        @param:StringRes val name: Int,
        @param:StringRes val about: Int,
        @param:DrawableRes val icon: Int,
        val group: Group = Group.Server,
        /** Where it stands among the others of its group, the lowest first. */
        val place: Int = Last
    )

    enum class Group { Server, Free, Phone }

    private companion object {
        const val Last = 100
    }

    /** The form. A field that is null isn't asked for. */
    data class SignIn(
        val ways: List<Way> = listOf(Way.Password),
        @param:StringRes val address: Int,
        val example: String,
        val askName: Boolean = false,
        @param:StringRes val user: Int?,
        /** The login may be left out. */
        val optional: Boolean = false,
        @param:StringRes val action: Int,
        /** Kinds with the same word here are on one screen, one tab each. */
        val together: String? = null,
        /** Under the form, when there is something to know. */
        @param:StringRes val note: Int? = null,
        /** Under an address at home that isn't encrypted, when [isAt] can't always tell whether it is the server. */
        @param:StringRes val noteAtHome: Int? = null
    )

    enum class Way { Password, Browser, ApiKey }

    data class Answers(
        val way: Way,
        val address: String,
        val name: String? = null,
        val user: String? = null,
        val password: String? = null,
        val apiKey: String? = null,
        val back: Back? = null,
        val details: ConnectionDetails = ConnectionDetails()
    )

    /** [page] is to be opened in the browser. [kept] is secret, and needed again when the reader comes back. */
    data class Browse(val page: String, val kept: Map<String, String>)

    /** The reader is back from the browser, at [address], which has what the server said in its query. */
    data class Back(val address: String, val kept: Map<String, String>) {
        /** What it said of [name]. "bookduet://oauth?…" is no web address, but its query is read in the same way. */
        fun said(name: String): String? =
            "http://x/?${address.substringAfter('?', "")}".toHttpUrlOrNull()?.queryParameter(name)
    }

    /** For unusual servers. [certificate] and [clientCertificate] are as [Certificates] writes them. */
    data class ConnectionDetails(
        val certificate: String? = null,
        val clientCertificate: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val atHome: String? = null
    )

    /**
     * [secrets] are kept encrypted, apart from the rest. A key in the query of the address belongs there too. The
     * reader's backup has [address] and [options] as they are, also a key in the path, which looks like a folder.
     */
    data class Connection(
        val name: String,
        val address: String?,
        val user: String?,
        val options: String? = null,
        val secrets: Map<String, String> = emptyMap()
    )
}
