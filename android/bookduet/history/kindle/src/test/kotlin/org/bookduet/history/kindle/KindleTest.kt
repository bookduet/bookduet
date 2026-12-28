package org.bookduet.history.kindle

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.bookduet.library.history.FoundNote
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.FoundSitting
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
        minutes = 90,
        sittings = listOf(
            sat("2025-04-21T20:00:00Z", "2025-04-21T20:30:00Z", 30),
            sat("2025-05-03T20:00:00Z", "2025-05-03T21:00:00Z", 60)
        )
    )

    private fun sat(from: String, to: String, minutes: Long, heard: Boolean = false) =
        FoundSitting(Instant.parse(from).toEpochMilli(), Instant.parse(to).toEpochMilli(), minutes * 60_000, heard)

    /** Books of sessions: ASIN, title, and when they were read, all in January 2026. */
    private fun sat(asin: String, from: String, to: String, minutes: Int, pages: Int = 9) =
        "2026-01-$from:00Z,2026-01-$to:00Z,$asin,,,E-reader,X,5.16,EBOK,${minutes * 60_000},$pages\n"

    private val sessionColumns = sessions.lines().first() + "\n"
    private val authorColumns = authors.lines().first() + "\n"

    @Test
    fun `puts the library together from many tables`() {
        assertThat(read(whole)).containsExactly(
            guard,
            FoundPast("Emma", ""),
            FoundPast("The Left Hand of Darkness", "Ursula K. Le Guin", series = "Hainish Cycle"),
            FoundPast("The Gruffalo", "", genres = listOf("Children's eBooks"))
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
    fun `each stretch of reading counts once, and those with a short break between them are one`() {
        val book = read(
            mapOf(
                "a.csv" to insights.lines().first() + "\n" +
                    // The same evening as the device has it, and a morning on the phone that no device wrote down.
                    "B00AAAAAA1,2026-01-10T20:31:00Z,,Emma,UK,2026-01-10T20:01:00Z,1800000\n" +
                    "B00AAAAAA1,2026-01-11T08:20:00Z,,Emma,UK,2026-01-11T08:00:00Z,1200000\n",
                "b.csv" to sessionColumns + sat("B00AAAAAA1", "10T20:00", "10T20:30", 30) +
                    sat("B00AAAAAA1", "10T20:35", "10T20:45", 10) + sat("B00AAAAAA1", "10T22:00", "10T22:05", 5)
            )
        )!!.single()
        assertThat(book.minutes).isEqualTo(65)
        assertThat(book.sittings).containsExactly(
            sat("2026-01-10T20:00:00Z", "2026-01-10T20:45:00Z", 40),
            sat("2026-01-10T22:00:00Z", "2026-01-10T22:05:00Z", 5),
            sat("2026-01-11T08:00:00Z", "2026-01-11T08:20:00Z", 20)
        ).inOrder()
    }

    @Test
    fun `a book left open on a computer all day isn't read all day`() {
        val book = read(
            mapOf(
                "names.csv" to authorColumns + "Emma,B00AAAAAA1,Jane Austen\n",
                "a.csv" to sessionColumns + sat("B00AAAAAA1", "10T09:00", "10T19:00", 600, pages = 1) +
                    sat("B00AAAAAA1", "11T20:00", "11T22:00", 120, pages = 90),
                // Kindle's own statistics take it for ten hours.
                "b.csv" to insights.lines().first() +
                    "\nB00AAAAAA1,2026-01-10T19:00:00Z,,Emma,UK,2026-01-10T09:00:00Z,36000000\n"
            )
        )!!.single()
        assertThat(book.sittings).containsExactly(
            sat("2026-01-10T09:00:00Z", "2026-01-10T09:30:00Z", 30),
            sat("2026-01-11T20:00:00Z", "2026-01-11T22:00:00Z", 120)
        ).inOrder()
    }

    @Test
    fun `rows that are there twice, or can't be true, aren't counted`() {
        val good = sat("B00AAAAAA1", "10T20:00", "10T20:30", 30)
        fun row(from: String, to: String, millis: String) =
            "$from,$to,B00AAAAAA1,,,E-reader,X,5.16,EBOK,$millis,900\n"
        val book = read(
            mapOf(
                "names.csv" to authorColumns + "Emma,B00AAAAAA1,Jane Austen\n",
                "a.csv" to sessionColumns + good + good +
                    row("1970-01-01T00:00:00Z", "1970-01-01T01:00:00Z", "3600000") +
                    row("+999999999-01-01T00:00:00Z", "+999999999-01-01T01:00:00Z", "3600000") +
                    row("2026-01-12T20:00:00Z", "2026-01-12T20:10:00Z", "9000000000") +
                    row("2026-01-13T20:00:00Z", "2026-01-13T20:10:00Z", "-5") +
                    row("2026-01-14T20:00:00Z", "2026-01-14T19:00:00Z", "600000")
            )
        )!!.single()
        assertThat(book.sittings).containsExactly(
            sat("2026-01-10T20:00:00Z", "2026-01-10T20:30:00Z", 30),
            sat("2026-01-14T20:00:00Z", "2026-01-14T20:10:00Z", 10)
        )
    }

    @Test
    fun `what goes on for more than a day is more than one sitting`() {
        val book = read(
            mapOf(
                "names.csv" to authorColumns + "Emma,B00AAAAAA1,Jane Austen\n",
                "a.csv" to sessionColumns + sat("B00AAAAAA1", "10T21:00", "11T20:55", 40, pages = 90) +
                    sat("B00AAAAAA1", "11T21:00", "11T21:40", 40)
            )
        )!!.single()
        assertThat(book.sittings.map { it.millis }).containsExactly(2_400_000L, 2_400_000L)
    }

    @Test
    fun `what was heard counts where it wasn't read along`() {
        val narration = "created_timestamp,preferred_marketplace,country_of_residence,device_family,ASIN," +
            "audible_immersion_reading_context,audible_immersion_reading_action,book_reading_mode," +
            "narration_duration_in_seconds\n"
        fun row(at: String, asin: String, action: String, seconds: String) =
            "2026-01-$at:00Z,,GB,Phone,$asin,Reader,$action,Dark,$seconds\n"
        val book = read(
            mapOf(
                "names.csv" to authorColumns + "Emma,B00AAAAAA1,Jane Austen\n",
                "a.csv" to sessionColumns + sat("B00AAAAAA1", "10T20:00", "10T20:30", 30),
                // Only the start names the book.
                "b.csv" to narration + row("10T21:00", "Not Available", "narration", "3600") +
                    row("10T19:59", "B00AAAAAA1", "play", "Not Available") +
                    row("12T21:00", "Not Available", "narration", "3600")
            )
        )!!.single()
        assertThat(book.sittings).containsExactly(
            sat("2026-01-10T20:00:00Z", "2026-01-10T20:30:00Z", 30),
            sat("2026-01-10T20:00:00Z", "2026-01-10T21:00:00Z", 30, heard = true)
        )
        assertThat(book.minutes).isEqualTo(60)
    }

    @Test
    fun `a book was finished when it was marked, or when the reader went on to the next one`() {
        fun name(asin: String, title: String, author: String = "A Writer") = "$title,$asin,$author\n"
        val found = read(
            mapOf(
                "names.csv" to authorColumns + name("B1", "Ship One (Ships Book 1)") +
                    name("B2", "Ship Two (Ships Book 2)", "Not Available") +
                    name("B3", "Ship Three (Ships Book Three)") + name("B4", "Ship Four (Ships Book 4)") +
                    name("B5", "Other") + name("B6", "Looked at (Ships Book 9)") +
                    name("B7", "Ship Ten (Ships Book 10)"),
                "sessions.csv" to sessionColumns + sat("B1", "01T20:00", "01T21:00", 60) +
                    sat("B2", "03T20:00", "03T21:00", 60) + sat("B2", "20T20:00", "20T20:30", 30) +
                    sat("B3", "05T20:00", "05T21:00", 60) +
                    sat("B4", "06T20:00", "06T20:05", 5) + sat("B5", "07T20:00", "07T21:00", 60) +
                    sat("B6", "08T20:00", "08T20:05", 5) + sat("B7", "09T20:00", "09T21:00", 60),
                "completed.csv" to completed.lines().first() + "\nB1_2026-01-02_EBOK_MANUAL,,Ship One (Ships Book 1)\n",
                // A list of how the library was shown, with the days it was looked at.
                "shown.csv" to "created_timestamp,country,preferred_marketplace,device_family,active_ASIN," +
                    "books_series_count,max_books_series_size,books_series_grouping_setting\n" +
                    "2026-01-08T20:00:00Z,GB,UK,Phone,B5,3,4,On\n",
                "auto.csv" to "created_timestamp,country,preferred_marketplace,device_family,active_ASIN," +
                    "content_type,file_auto_marked_as_read\n2026-01-09T21:00:00Z,GB,UK,Phone,Not Available,EBOK,B7\n"
            )
        )!!
        assertThat(found.associate { it.title to it.finishedOn?.dayOfMonth }).containsExactly(
            "Ship One", 2, "Ship Two", 5, "Ship Three", null, "Ship Four", null, "Other", null, "Looked at", null,
            "Ship Ten", 9
        )
        assertThat(found.map { it.series }.distinct()).containsExactly("Ships", null)
        assertThat(found.map { it.author }.distinct()).containsExactly("A Writer")
    }

    @Test
    fun `names of books and series are whole and clean`() {
        val book = read(
            mapOf(
                "a.csv" to authorColumns + "The Fellowship of the Ring and of all the re,B00AAAAAA3,\n",
                "b.csv" to index.lines().first() + "\nB00AAAAAA3,The Fellowship of the Ring and of all the rest," +
                    "\"Tolkien, J. R. R.\",\"Lord of the Rings, The B0D6W6C3SM\",,Purchase,UK\n"
            )
        )!!.single()
        assertThat(listOf(book.title, book.author, book.series)).containsExactly(
            "The Fellowship of the Ring and of all the rest", "J. R. R. Tolkien", "The Lord of the Rings"
        ).inOrder()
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
