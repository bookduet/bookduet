package org.bookduet.server

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import org.junit.Test

/** The server's tests read the same samples: see `samples.test.ts` there. */
class SamplesTest {

    private val strict = Json { ignoreUnknownKeys = false }
    private val messages: Map<String, KSerializer<*>> = mapOf(
        "about" to serializer<About>(),
        "about.request" to serializer<BookName>(),
        "author" to serializer<AuthorBooks>(),
        "authors" to serializer<Authors>(),
        "backup" to serializer<Backup>(),
        "backup.request" to serializer<BackupSent>(),
        "best" to serializer<BookList>(),
        "bestsellers" to serializer<BookLists>(),
        "correction.request" to serializer<Correction>(),
        "history" to serializer<SharedHistory>(),
        "history.kept" to serializer<SharedAs>(),
        "history.request" to serializer<SharedHistory>(),
        "home.request" to serializer<SharedHome>(),
        "library" to serializer<Library>(),
        "library.request" to serializer<LibraryChange>(),
        "match" to serializer<Matches>(),
        "match.request" to serializer<MatchAsked>(),
        "offers" to serializer<Offers>(),
        "offers.request" to serializer<OffersAsked>(),
        "opinions" to serializer<Opinions>(),
        "opinions.kept.request" to serializer<OpinionsKept>(),
        "opinions.request" to serializer<OpinionsAsked>(),
        "places" to serializer<DevicePlaces>(),
        "places.request" to serializer<PlacesAsked>(),
        "made.request" to serializer<Make>(),
        "readings" to serializer<Readings>(),
        "readings.request" to serializer<ReadingsRequest>(),
        "say.request" to serializer<Say>(),
        "score" to serializer<ScoreDetails>(),
        "score.request" to serializer<BookName>(),
        "scores" to serializer<Scores>(),
        "scores.request" to serializer<ScoresAsked>(),
        "search" to serializer<Found>(),
        "search.nothing" to serializer<Found>(),
        "series" to serializer<SeriesBooks>(),
        "shared" to serializer<SharedNow>(),
        "sites" to serializer<Sites>(),
        "sites.request" to serializer<SitesAsked>(),
        "source.request" to serializer<SourceChange>(),
        "sources" to serializer<InfoSources>(),
        "suggestions" to serializer<Suggestions>(),
        "suggestions.request" to serializer<SuggestionsAsked>(),
        "taste.request" to serializer<SharedTaste>(),
        "made" to serializer<Made>(),
        "voices" to serializer<Voices>()
    )

    /** What programs without the text of a book read. The app never asks for it. */
    private val forOthers = setOf("made.index", "made.times")

    @Test
    fun `every sample is a message the app knows, to the last field`() {
        val samples = File(checkNotNull(javaClass.getResource("/scores.json")).toURI()).parentFile!!
            .listFiles { file -> file.extension == "json" && file.nameWithoutExtension !in forOthers }!!
        assertThat(samples.map { it.nameWithoutExtension }).containsExactlyElementsIn(messages.keys)
        samples.forEach { sample ->
            val read = strict.decodeFromString(messages.getValue(sample.nameWithoutExtension), sample.readText())
            assertWithMessage(sample.name).that(read).isNotNull()
        }
    }
}
