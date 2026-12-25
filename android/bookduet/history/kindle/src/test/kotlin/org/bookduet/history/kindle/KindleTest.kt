package org.bookduet.history.kindle

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.bookduet.library.history.FoundNote
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The tables have the columns and the values of real ones; the reading in them is made up. */
@RunWith(RobolectricTestRunner::class)
class KindleTest {

    private fun zip(files: Map<String, ByteArray>) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
            }
        }
    }.toByteArray()

    private fun read(files: Map<String, String>) = read(zip(files.mapValues { it.value.toByteArray() }), "Kindle.zip")

    private fun read(bytes: ByteArray, name: String) = Kindle().read(HistoryFile(name) { bytes.inputStream() })

    private val sessions = "\uFEFFstart_timestamp,end_timestamp,ASIN,purchased_marketplace,preferred_marketplace," +
        "device_family,device_serial_number,device_software_version,content_type,total_reading_millis," +
        "number_of_page_flips\n" +
        "2025-04-21T20:00:00Z,2025-04-21T20:30:00Z,B00AAAAAA1,A1F83G8C2ARO7P,A1F83G8C2ARO7P,E-reader,X,5.16,EBOK," +
        "1800000,40\n" +
        "2025-05-03T20:00:00Z,2025-05-03T21:00:00Z,B00AAAAAA1,A1F83G8C2ARO7P,A1F83G8C2ARO7P,E-reader,X,5.16,EBOK," +
        "3600000,90\n" +
        "Not Available,2025-05-03T21:00:00Z,B00AAAAAA2,,,E-reader,X,5.16,EBOK,20000,1\n"

    private val insights = "ASIN,end_time,personal_document_id,product_name,reading_marketplace,start_time," +
        "total_reading_milliseconds\n" +
        "B00AAAAAA1,2025-05-03T21:00:00Z,,Белая гвардия (Russian Edition),UK,2025-05-03T20:00:00Z,3600000\n"

    private val completed = "asin_date_and_content_type,personal_document_id,product_name\n" +
        "B00AAAAAA1_2025-05-03_EBOK_MANUAL,,Белая гвардия (Russian Edition)\n"

    private val authors = "\"Product Name\",\"ASIN\",\"Author Name\"\n" +
        "\"Белая гвардия (Russian Edition)\",\"B00AAAAAA1\",\"Михаил Булгаков\"\n"

    private val index =
        "ASIN,Product Name,Sortable Author Name,Series Title,Series Author,Ownership Type,Marketplace\n" +
            "B00AAAAAA3,\"The Left Hand of Darkness (Hainish Cycle Book 4)\",\"Le Guin, Ursula K.\"," +
            "Hainish Cycle,,Purchase,UK\n"

    private val genres = "ASIN,Product Name,Genre\nB00AAAAAA4,The Gruffalo,Children's eBooks\n"

    private fun right(asin: String, name: String, origin: String, type: String = "KindleEBook") =
        """{"rights":[{"rightType":"Download","rightStatus":"Active","acquiredDate":"2020-01-01T10:00:00Z",""" +
            """"origin":{"originType":"$origin"}}],"lastUpdatedDate":"2020-01-01T10:00:00Z",""" +
            """"resource":{"ASIN":"$asin","Product Name":"$name","resourceType":"$type"}}"""

    private val whole = mapOf(
        "Kindle.Devices.ReadingSession/Kindle.Devices.ReadingSession.csv" to sessions,
        "Kindle.reading-insights/Kindle.reading-insights-sessions_with_adjustments.csv" to insights,
        "Kindle.UserUniqueTitlesCompleted.csv" to completed,
        "Kindle.UnifiedLibraryIndex/datasets/x.CustomerAuthorNameRelationship/x.1.csv" to authors,
        "Kindle.UnifiedLibraryIndex/datasets/x.CustomerRelationshipIndex/x_v1.csv" to index,
        "Kindle.UnifiedLibraryIndex/datasets/x.CustomerGenres/x.csv" to genres,
        "Digital.Content.Ownership/Digital.Content.Ownership.1.json" to right("B00AAAAAA2", "Emma", "Purchase"),
        "Digital.Content.Ownership/2.json" to right("B00AAAAAA4", "The Gruffalo", "Purchase"),
        "Digital.Content.Ownership/3.json" to right("B00AAAAAA5", "Oxford Dictionary of English", "KindleDictionary"),
        "Digital.Content.Ownership/4.json" to right("B00AAAAAA6", "Borrowed, never opened", "KindleUnlimited"),
        "Digital.Content.Ownership/5.json" to right("B00AAAAAA7", "A song", "Purchase", "DigitalMusic"),
        "Digital.Content.Ownership/6.json" to "{\"rights\":[{",
        "readme.pdf" to "%PDF"
    )

    private val guard = FoundPast(
        "Белая гвардия",
        "Михаил Булгаков",
        startedOn = LocalDate.of(2025, 4, 21),
        finishedOn = LocalDate.of(2025, 5, 3),
        minutes = 90
    )

    @Test
    fun `puts the library together from many tables`() {
        assertThat(read(whole)).containsExactly(
            guard,
            FoundPast("Emma", ""),
            FoundPast("The Left Hand of Darkness", "Ursula K. Le Guin", series = "Hainish Cycle"),
            FoundPast("The Gruffalo", "", kinds = listOf("Children's eBooks"))
        )
    }

    @Test
    fun `reads it also when the parts are zips of their own`() {
        val parts = whole.entries.groupBy { it.key.substringBefore('/') }.map { (name, files) ->
            "$name.zip" to zip(files.associate { it.key to it.value.toByteArray() })
        }.toMap()
        assertThat(read(zip(parts), "All.zip")).contains(guard)
    }

    @Test
    fun `reads one table alone`() {
        val book = read(insights.toByteArray(), "sessions.csv")!!.single()
        assertThat(book.title to book.minutes).isEqualTo("Белая гвардия" to 60)
    }

    @Test
    fun `leaves the files of others alone`() {
        assertThat(read("Title,Author\nEmma,Austen".toByteArray(), "a.csv")).isNull()
        assertThat(read("Once upon a time".toByteArray(), "a.txt")).isNull()
        assertThat(
            read(
                mapOf(
                    "Audible.PurchaseHistory/Purchase History.csv" to
                        "Product Name,ASIN,Order Place Date\nEmma,B00AAAAAA9,2020-01-01\n"
                )
            )
        ).isNull()
    }

    @Test
    fun `reads the clippings of a device in Russian, German and English`() {
        val text = "\uFEFFБелая гвардия (Russian Edition) (Булгаков, Михаил Афанасьевич)\r\n" +
            "– Ваш выделенный отрывок в месте 1122–1126 | Добавлено: суббота, 3 мая 2025 г. в 15:54:52\r\n\r\n" +
            "Велик был год и страшен год.\r\n==========\r\n" +
            "\uFEFFБелая гвардия (Russian Edition) (Булгаков, Михаил Афанасьевич)\r\n" +
            "– Ваша заметка в месте 1126 | Добавлено: суббота, 3 мая 2025 г. в 15:55:52\r\n\r\n" +
            "Начало\r\n==========\r\n" +
            "Emma (Jane Austen)\r\n" +
            "- Ihr Lesezeichen auf Seite 3 | Hinzugefügt am Samstag, 3. Mai 2025 um 21:14:05\r\n\r\n\r\n" +
            "==========\r\n" +
            "Dune (Dune Chronicles Book 1) (Herbert, Frank)\r\n" +
            "- Your Highlight on page 1 | Added on Saturday, May 3, 2025 9:14:05 PM\r\n\r\n" +
            "A beginning.\r\n==========\r\n"
        val day = LocalDate.of(2025, 5, 3)
        assertThat(read(text.toByteArray(), "My Clippings.txt")).containsExactly(
            FoundPast(
                "Белая гвардия",
                "Михаил Афанасьевич Булгаков",
                startedOn = day,
                opened = true,
                notes = listOf(
                    FoundNote("Велик был год и страшен год.", null, day),
                    FoundNote(null, "Начало", day)
                )
            ),
            FoundPast("Emma", "Jane Austen", startedOn = day, opened = true),
            FoundPast(
                "Dune",
                "Frank Herbert",
                series = "Dune Chronicles",
                startedOn = day,
                opened = true,
                notes = listOf(FoundNote("A beginning.", null, day))
            )
        ).inOrder()
    }

    @Test
    fun `a file made to harm doesn't spoil the others, or is refused`() {
        val deep = "Digital.Content.Ownership/0.json" to "[".repeat(1_000_000)
        assertThat(read(mapOf(deep) + whole)).contains(guard)
        val line = "Emma (Jane Austen)" + "a".repeat(LongLine)
        assertThat(read(line.toByteArray(), "a.txt")).isNull()
        val clips = "Emma (Jane Austen)\n- Your Highlight | Added on 3 May 2025\n\n${"a".repeat(
            LongLine
        )}\n==========\n"
        assertThat(read(clips.toByteArray(), "a.txt")!!.single().notes.single().text).hasLength(20_000)
    }

    private companion object {
        const val LongLine = 5_000_000
    }
}
