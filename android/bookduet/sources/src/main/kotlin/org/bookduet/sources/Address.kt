package org.bookduet.sources

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What [typed] may mean, the best guess first: without a scheme an encrypted address, then the same without. */
fun addressesOf(typed: String): List<HttpUrl> {
    val text = typed.trim()
    if (text.isEmpty() || text.any(Char::isWhitespace)) return emptyList()
    val whole = if ("://" in text) listOf(text) else listOf("https://$text", "http://$text")
    return whole.mapNotNull { it.toHttpUrlOrNull() }.filter { it.username.isEmpty() && it.password.isEmpty() }
        .map { it.newBuilder().fragment(null).build().withoutLastSlash() }
}

/** Whether [host] is on the reader's own network, where a server without encryption is no danger. */
fun isHome(host: String): Boolean {
    val numbers = host.split('.').map { it.toIntOrNull() }
    return when {
        host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") -> true
        ':' in host -> host == "::1" || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80")
        numbers.size == Ipv4Numbers && null !in numbers -> isHome(numbers[0], numbers[1])
        else -> '.' !in host
    }
}

@Suppress("MagicNumber") // The ranges that are nobody's on the internet; the third one is Tailscale's.
private fun isHome(first: Int?, second: Int?) = when (first) {
    10, 127 -> true
    192 -> second == 168
    172 -> second in 16..31
    100 -> second in 64..127
    169 -> second == 254
    else -> false
}

/** Its last segment, if empty, is left out: "/books/" and "/books" are one address. */
private fun HttpUrl.withoutLastSlash() =
    if (pathSize > 1 && pathSegments.last().isEmpty()) newBuilder().removePathSegment(pathSize - 1).build() else this

/** The server itself, whatever is asked of it. */
fun HttpUrl.root(): HttpUrl = newBuilder().encodedPath("/").query(null).build()

private fun HttpUrl.names() = encodedPathSegments.dropLastWhile { it.isEmpty() }

/** Whether both are at one server, reached in the same way: what is meant for one may be shown to the other. */
internal fun HttpUrl.isWith(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port

fun HttpUrl.isUnder(base: HttpUrl): Boolean = isWith(base) && names().take(base.names().size) == base.names()

/** The same thing on the same server, reached by another address. */
internal fun HttpUrl.moved(from: HttpUrl, to: HttpUrl): HttpUrl =
    newBuilder().scheme(to.scheme).host(to.host).port(to.port)
        .encodedPath((to.names() + encodedPathSegments.drop(from.names().size)).joinToString("/", "/")).build()

/** [path] under this address. A path starting with a slash is still under it. */
fun HttpUrl.at(path: String): HttpUrl {
    val base = newBuilder().query(null)
    if (pathSegments.last().isNotEmpty()) base.addPathSegment("")
    return base.build().resolve(path.trimStart('/')) ?: throw SourceProblem.Broken("Not an address")
}

private const val Ipv4Numbers = 4
