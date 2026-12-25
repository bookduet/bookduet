package org.bookduet.history.audible

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.junit.Test

/** The tables have the columns and the values of real ones; the listening in them is made up. */
class AudibleTest {

    private fun read(vararg files: Pair<String, String>) = ByteArrayOutputStream().let { bytes ->
        ZipOutputStream(bytes).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
            }
        }
        Audible().read(HistoryFile("Audible.zip") { bytes.toByteArray().inputStream() })
    }

    private val library = "ASIN,Title,Subtitle,Authors,Narrators,Is Finished,Product Name,Length in Minutes," +
        "Purchase Date,Language,Book Series Info\n" +
        "B00AAAAAA1,Жизнь Пи,,\"Янн Мартел, Someone Else\",Илья Прудовский,No,Жизнь Пи (Unabridged),600,2020-01-01," +
        "russian,\n" +
        "B00AAAAAA2,The Fellowship of the Ring,,J.R.R. Tolkien,Rob Inglis,Yes,The Fellowship (Unabridged),1140," +
        "2020-01-01,english,\"asin:B00X,title:The Lord of the Rings\"\n" +
        "B00AAAAAA3,Emma,,Jane Austen,Emma Thompson,No,Emma (Unabridged),900,2020-01-01,english,\n" +
        "B00AAAAAA4,A greeting,,Audible,,No,A greeting,1,2020-01-01,english,\n"

    private fun heard(asin: String, name: String, minutes: IntRange, day: String, type: String = "FullTitle") =
        "$asin,3.1,true,$type,36000000,,Streaming,$day,${minutes.last * 60_000}," +
            "${(minutes.last - minutes.first) * 60_000},Online,Europe/London,1.0,$name,$day," +
            "${minutes.first * 60_000},Audible\n"

    private val listening = "ASIN,App Version,Asin Owned,Audio Type,Book Length Milliseconds,Bookmark,Delivery Type," +
        "End Date,End Position Milliseconds,Event Duration Milliseconds,Listening Mode,Local Timezone," +
        "Narration Speed,Product Name,Start Date,Start Position Milliseconds,Store\n" +
        heard("B00AAAAAA1", "Жизнь Пи (Unabridged)", 0..300, "2025-04-21") +
        heard("B00AAAAAA1", "Жизнь Пи (Unabridged) Part 1", 0..300, "2025-04-21") +
        heard("B00AAAAAA1", "Жизнь Пи (Unabridged)", 300..590, "2025-05-03") +
        heard("B00AAAAAA5", "Dracula (Unabridged)", 0..20, "2025-05-03") +
        heard("B00AAAAAA6", "Only a sample", 0..4, "2025-05-03", "CatalogSample")

    @Test
    fun `puts the library and the listening together`() {
        assertThat(
            read("Audible.Library/Library.csv" to library, "Your Audible Listening/Listening History.csv" to listening)
        ).containsExactly(
            FoundPast(
                "Жизнь Пи",
                "Янн Мартел",
                startedOn = LocalDate.of(2025, 4, 21),
                finishedOn = LocalDate.of(2025, 5, 3),
                minutes = 590,
                kinds = listOf("")
            ),
            FoundPast(
                "The Fellowship of the Ring",
                "J.R.R. Tolkien",
                series = "The Lord of the Rings",
                finished = true,
                kinds = listOf("")
            ),
            FoundPast("Emma", "Jane Austen", kinds = listOf("")),
            FoundPast("Dracula", "", startedOn = LocalDate.of(2025, 5, 3), opened = true, minutes = 20)
        )
    }

    @Test
    fun `reads the older tables too`() {
        val old = "asin,title,authors,is_finished,purchase_date,length_in_minutes\n" +
            "B00AAAAAA2,The Fellowship of the Ring,J.R.R. Tolkien,true,2020-01-01,1140\n"
        assertThat(read("AudibleLibraryItemFactoryService/datasets/Library/Library.csv" to old)!!.single().finished)
            .isTrue()
    }

    @Test
    fun `leaves a Kindle file alone`() {
        assertThat(read("Kindle.csv" to "ASIN,Product Name,Genre\nB00AAAAAA4,The Gruffalo,Children\n")).isNull()
    }
}
