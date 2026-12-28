package org.bookduet.server

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.IOException
import java.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.bookduet.sources.Sources
import org.bookduet.sources.answer
import org.bookduet.store.Answer
import org.bookduet.store.Answers
import org.bookduet.store.Connected

/** A source that is also our server says where its other half is. Every source without one leaves it null. */
interface HasAdvice {
    /** The address of our part of the server, and what lets us in. */
    suspend fun advice(): Pair<HttpUrl, Headers>
}

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
@Inject
@Suppress("TooManyFunctions") // One for each question.
class HttpAdvice(
    private val sources: Sources,
    private val answers: Answers,
    http: OkHttpClient,
    private val clock: Clock
) : Advice {
    private val http = http.newBuilder().readTimeout(SitesTake).build()
    private val json = Json { ignoreUnknownKeys = true }

    override val there: Flow<Boolean> =
        sources.connected.map { all -> all.any { sources.source(it.id) is HasAdvice } }.distinctUntilChanged()

    private val shutOut = MutableStateFlow<Connected?>(null)
    override val shut: Flow<Connected?> = shutOut

    override fun scores(books: List<BookName>): Flow<Told<Scores>> =
        combine(books.chunked(MostBooks).map { post<_, Scores>("scores", ScoresAsked(it.short())) }) { told ->
            Told(told.map { it.what }.together(), told.minOf { it.at }, told.any { it.old })
        }

    override suspend fun scoresNow(books: List<BookName>, look: Boolean): Scores? = books.chunked(MostBooks)
        .map { fetched<_, Scores>("scores", ScoresAsked(it.short(), look)) ?: return null }.together()

    private fun List<Scores>.together() = Scores(
        flatMap { it.scores },
        flatMapIndexed { part, scores -> scores.looking.map { part * MostBooks + it } },
        flatMapIndexed { part, scores -> scores.settled.map { part * MostBooks + it } }
    )

    override fun score(book: BookName): Flow<Told<ScoreDetails>> = post("score", book.short())

    override suspend fun sites(book: BookName, again: Boolean): Sites? =
        fetched<_, Sites>("sites", SitesAsked(book.short(), again))

    override fun about(book: BookName): Flow<Told<About>> = post("about", book.short())

    override fun search(text: String, country: String, languages: List<String>): Flow<Told<Found>> = get(
        "search",
        "text" to text.take(LongestText),
        "country" to country,
        "languages" to languages.joinToString(",")
    )

    override fun best(ask: BestAsked): Flow<Told<BookList>> = get(
        "best",
        "genre" to ask.genre?.take(LongestGenre),
        "order" to ask.order.name.lowercase(),
        "from" to ask.from,
        "languages" to ask.languages.joinToString(","),
        "atLeast" to ask.atLeast.takeIf { it > 0 }?.toString(),
        "audio" to ask.audio.takeIf { it }?.toString(),
        "skip" to ask.skip.takeIf { it > 0 }?.toString()
    )

    override fun authors(genre: String?): Flow<Told<Authors>> = get("authors", "genre" to genre?.take(LongestGenre))

    override fun author(name: String): Flow<Told<AuthorBooks>> = get("author", "name" to name.take(LongestTaste))

    override fun series(name: String, author: String): Flow<Told<SeriesBooks>> =
        get("series", "name" to name.take(LongestTaste), "author" to author.take(LongestTaste))

    override fun bestsellers(country: String): Flow<Told<BookLists>> = get("bestsellers", "country" to country)

    override fun offers(ask: OffersAsked): Flow<Told<Offers>> = post("offers", ask.copy(book = ask.book.short()))

    override fun suggestions(ask: SuggestionsAsked): Flow<Told<Suggestions>> = post("suggestions", ask)

    override suspend fun match(books: List<BookName>): Matches? = Matches(
        books.chunked(MostBooks).flatMap {
            fetched<_, Matches>("match", MatchAsked(it.short()))?.matches ?: return null
        }
    )

    private suspend inline fun <reified A, reified T> fetched(path: String, asked: A): T? =
        fetch("POST", path, emptyList(), json.encodeToString(asked))?.let { read(serializer(), it) }

    override fun sources(): Flow<Told<InfoSources>> = get("sources")

    override suspend fun change(source: String, change: SourceChange): Boolean =
        (fetch("PUT", "sources/$source", emptyList(), json.encodeToString(change)) != null)
            .also { isTaken -> if (isTaken && change.asksOthers) taken.tryEmit(Unit) }

    /** A key alone, which is also sent at every start, or another country finds no other sites. */
    private val SourceChange.asksOthers get() = on != null || lists != null

    private val taken = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val changed: Flow<Unit> = taken

    override suspend fun library(): Library? =
        fetch("GET", "library", emptyList(), null)?.let { read(serializer(), it) }

    override suspend fun rateLibrary(on: Boolean): Boolean =
        fetch("PUT", "library", emptyList(), json.encodeToString(LibraryChange(on))) != null

    private fun List<BookName>.short() = map { it.short() }

    private inline fun <reified T> get(path: String, vararg asked: Pair<String, String?>): Flow<Told<T>> =
        ask(serializer(), "GET", path, asked.filter { it.second != null }, null)

    private inline fun <reified A, reified T> post(path: String, asked: A): Flow<Told<T>> =
        ask(serializer(), "POST", path, emptyList(), json.encodeToString(asked))

    private fun <T> ask(
        type: KSerializer<T>,
        method: String,
        path: String,
        asked: List<Pair<String, String?>>,
        body: String?
    ): Flow<Told<T>> = flow {
        val question = listOfNotNull(
            path,
            asked.joinToString("&") { "${it.first}=${it.second}" },
            body
        ).joinToString("?")
        val last = answers.to(question).first()
        val old = last?.let { read(type, it.body) }
        if (last != null && old != null) emit(Told(old, last.at, old = true))
        val text = fetch(method, path, asked, body) ?: return@flow
        val new = read(type, text) ?: return@flow
        answers.put(Answer(question, text, clock.millis()))
        answers.forget("$path?", clock.millis() - KeptFor)
        emit(Told(new, clock.millis()))
    }

    /** Null when there is no server, or it doesn't answer: the caller goes on with what it has. */
    private suspend fun fetch(
        method: String,
        path: String,
        asked: List<Pair<String, String?>>,
        body: String?
    ): String? {
        val (connection, ours) = sources.connected.first()
            .firstNotNullOfOrNull { one -> (sources.source(one.id) as? HasAdvice)?.let { one to it } } ?: return null
        val (base, headers) = ours.advice()
        val address = base.newBuilder().addPathSegments(path)
            .apply { asked.forEach { (name, value) -> addQueryParameter(name, value) } }.build()
        val request = Request.Builder().url(address).headers(headers)
            .method(method, body?.toRequestBody("application/json".toMediaType())).build()
        return try {
            http.newCall(request).answer {
                shutOut.value = connection.takeIf { _ -> it.code == Unauthorized }
                if (it.isSuccessful) it.body.string() else null
            }
        } catch (_: IOException) {
            null
        }
    }

    /** Null for an answer of an older or a newer server that can't be read. */
    private fun <T> read(type: KSerializer<T>, text: String): T? = try {
        json.decodeFromString(type, text)
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        /** Our server takes no more in one question. */
        const val MostBooks = 2_000
        const val Unauthorized = 401
        const val LongestText = 200
        const val LongestGenre = 100

        /** Our server waits for the sites it asks, for some answers twice. */
        val SitesTake = 30.seconds

        /** Three months: what isn't asked for any more would only fill the phone. */
        const val KeptFor = 90 * 86_400_000L
    }
}
