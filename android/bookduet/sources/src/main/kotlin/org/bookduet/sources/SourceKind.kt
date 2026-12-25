package org.bookduet.sources

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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

    /** Whether the server at this address is of this kind, asked when another kind found it isn't its own. */
    suspend fun isAt(address: String): Boolean = false

    fun open(connected: Connected, secrets: Map<String, String>): Source

    data class Shown(
        @param:StringRes val name: Int,
        @param:StringRes val about: Int,
        @param:DrawableRes val icon: Int,
        val group: Group = Group.Server
    )

    enum class Group { Server, Free, Phone }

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
        /** Shown together with another kind on one screen, one tab each. */
        val together: String? = null
    )

    enum class Way { Password, Browser, ApiKey }

    data class Answers(
        val way: Way,
        val address: String,
        val name: String? = null,
        val user: String? = null,
        val password: String? = null,
        val apiKey: String? = null,
        val details: ConnectionDetails = ConnectionDetails()
    )

    /** For unusual servers. */
    data class ConnectionDetails(
        val certificate: String? = null,
        val clientCertificate: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val atHome: String? = null
    )

    /** [secrets] are kept encrypted, apart from the rest. */
    data class Connection(
        val name: String,
        val address: String?,
        val user: String?,
        val options: String? = null,
        val secrets: Map<String, String> = emptyMap()
    )
}
