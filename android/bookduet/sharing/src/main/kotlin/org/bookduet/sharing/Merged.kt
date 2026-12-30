package org.bookduet.sharing

import java.security.MessageDigest
import kotlinx.serialization.SerializationException
import org.bookduet.sources.Web
import org.bookduet.store.Shared
import org.bookduet.store.SharedRows

/**
 * What the phone and the server say of the same things, after they last agreed on [base]. What only one of them changed
 * goes to the other. Where both did, the phone's word counts, unless it has none any more.
 */
internal class Merged(mine: Map<String, String>, theirs: Map<String, String>, base: Map<String, String>) {
    private val said = (mine.keys + theirs.keys).associateWith { what ->
        val (here, there, before) = listOf(mine[what], theirs[what], base[what])
        if (there == before) here else if (here == before) there else here ?: there
    }

    /** What both have from now on. */
    val all: Map<String, String> = said.mapNotNull { (what, value) -> value?.let { what to it } }.toMap()

    /** What changes there. Null for what is gone. */
    val tell: Map<String, String?> = said.filter { (what, value) -> value != theirs[what] }

    /** What changes here. */
    val take: Map<String, String?> = said.filter { (what, value) -> value != mine[what] }
}

/** What the phone and one reader's account on our server last agreed on, each area by its name. */
internal class Ledger(private val server: String, private val rows: SharedRows) {

    /**
     * Null for nothing yet, and for what another version of the app wrote. A phone that was set up from a copy goes on
     * where that one was, once [adopt] has put right what has another number on this one. When this phone shares with
     * the server already, [adopt] is given what they agreed on here too.
     */
    suspend inline fun <reified T> of(
        what: String,
        adopt: (here: T?, copied: T) -> T = { here, copied -> here ?: copied }
    ): T? {
        val here = read<T>(what)
        val copied = read<T>(Shared.copied(what)) ?: return here
        return adopt(here, copied).also {
            note(what, it)
            rows.forget(server, Shared.copied(what))
        }
    }

    private suspend inline fun <reified T> read(what: String): T? = rows.of(server, what)?.let {
        try {
            Web.Json.decodeFromString<T>(it)
        } catch (_: SerializationException) {
            null
        }
    }

    suspend inline fun <reified T> note(what: String, value: T) =
        rows.put(Shared(server, what, Web.Json.encodeToString(value)))
}

/** The same text for the same things, and another one for any other. */
internal inline fun <reified T> digestOf(what: T): String =
    MessageDigest.getInstance("SHA-256").digest(Web.Json.encodeToString(what).toByteArray())
        .joinToString("") { "%02x".format(it) }
