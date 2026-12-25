package org.bookduet.sources

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import org.bookduet.store.Connected

/**
 * Signing in on a page of the server's, in the browser. The app may be gone by the time the reader comes back, so what
 * it was doing is kept with the secrets.
 */
@SingleIn(AppScope::class)
@Inject
class ByBrowser(private val sources: Sources, private val secrets: Secrets, private val reach: Reach) {

    /** The address the browser came back to, until [finish] has used it. */
    val back = MutableStateFlow<String?>(null)

    /** The page to open. */
    suspend fun start(kind: String, answers: SourceKind.Answers, change: String?): String {
        val address = reach.find(answers.address, answers.details, sources.kind(kind))
        val asked = answers.copy(address = address.toString())
        val browse = reach.trying(address, answers.details, sources.kind(kind)) { sources.kind(kind).browse(asked) }
        val own = listOfNotNull(
            Kind to kind,
            Address to asked.address,
            asked.name?.let { Name to it },
            change?.let { Change to it }
        )
        secrets.keep(Waiting, browse.kept.mapKeys { Theirs + it.key } + asked.details.asSecrets() + own)
        return browse.page
    }

    suspend fun finish(address: String): Connected {
        back.value = null
        val kept = secrets.of(Waiting)
        secrets.forget(Waiting)
        val kind = kept[Kind] ?: throw SourceProblem.WrongLogin()
        val theirs = kept.filterKeys { it.startsWith(Theirs) }.mapKeys { it.key.removePrefix(Theirs) }
        val answers = SourceKind.Answers(
            SourceKind.Way.Browser,
            kept.getValue(Address),
            kept[Name],
            back = SourceKind.Back(address, theirs),
            details = detailsOf(kept)
        )
        return sources.connect(kind, answers, kept[Change])
    }

    private companion object {
        /** Among the secrets of the sources, as if it were one. */
        const val Waiting = "browser"
        const val Kind = "kind"
        const val Address = "address"
        const val Name = "name"
        const val Change = "change"
        const val Theirs = "their."
    }
}

/** What proves, to a server that sent the reader back with a code, that the same app asked for it (PKCE). */
class Proof(val verifier: String = random()) {
    val challenge: String =
        Url.encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))

    companion object {
        private val Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        private const val Bytes = 32

        fun random(): String = Url.encode(ByteArray(Bytes).also(SecureRandom()::nextBytes))
    }
}
