package org.bookduet.history.kindle

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import java.io.InputStream
import org.bookduet.library.history.FoundPast
import org.bookduet.library.history.HistoryFile
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.Row
import org.bookduet.library.history.Sheet
import org.bookduet.library.history.dayOf
import org.bookduet.library.history.eachFile
import org.bookduet.library.history.sheet
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** Amazon has begun to put thousands of them in one file. */
private const val LargestRight = 16 shl 20
private val NotBooks = Regex("Kindle.*(User.s Guide|Dictionary)|Oxford Dictionary", RegexOption.IGNORE_CASE)

/**
 * The Kindle part of the file Amazon sends, whole or one table of it, or "My Clippings.txt" from the device. A table is
 * known by its columns: the names of the files change every few years, and with the country.
 */
@ContributesIntoSet(AppScope::class)
@Inject
class Kindle : HistoryFormat {
    override val id = "kindle"
    override val name = R.string.kindle
    override val buys = true

    override fun read(file: HistoryFile): List<FoundPast>? {
        val books = KindleBooks()
        val clippings = Clippings()
        file.eachFile { path, content ->
            when (".${path.substringAfterLast('.').lowercase()}") {
                ".csv" -> content.sheet()?.let { read(it, books) }
                ".json" -> if (path.contains("ownership", ignoreCase = true)) readRights(content, books)
                ".txt" -> clippings.read(content)
            }
        }
        val found = books.toFound().filterNot { it.title.isEmpty() || NotBooks.containsMatchIn(it.title) }
        val clipped = clippings.toFound()
        return (found + clipped).takeIf { !books.isEmpty() || clipped.isNotEmpty() }
    }

    private fun read(sheet: Sheet, books: KindleBooks) {
        fun book(row: Row, column: String = "ASIN") = row[column].takeIf { it.isNotEmpty() }?.let(books::book)
        val take: (Row) -> Unit = when {
            sheet.has("asin_date_and_content_type") -> { row -> finished(row, books) }
            // Other tables with an active_ASIN say which book was on the screen when something was counted.
            sheet.has("file_auto_marked_as_read", "created_timestamp") -> { row ->
                book(row, "file_auto_marked_as_read")?.finished(dayOf(row["created_timestamp"]))
            }
            sheet.has("ASIN", "total_reading_millis") -> { row ->
                books.time.onDevice(
                    row["ASIN"],
                    row["start_timestamp"],
                    row["end_timestamp"],
                    row["total_reading_millis"],
                    row["number_of_page_flips"]
                )
            }
            sheet.has("total_reading_milliseconds") -> { row ->
                book(row)?.named(row["product_name"])
                books.time.inInsights(
                    row["ASIN"],
                    row["start_time"],
                    row["end_time"],
                    row["total_reading_milliseconds"]
                )
            }
            sheet.has("ASIN", "narration_duration_in_seconds") -> { row ->
                books.time.narrated(row["ASIN"], row["created_timestamp"], row["narration_duration_in_seconds"])
            }
            sheet.has("DocumentId", "Title") -> { row ->
                book(row, "DocumentId")?.named(row["Title"])?.by(row["DocumentProvider"], lastFirst = false)
            }
            // The library, its authors and genres, and the places kept between devices.
            sheet.has("ASIN", "Product Name") && !sheet.has("Order Place Date") && !sheet.has("Audio Type") -> { row ->
                book(row)?.named(row["Product Name"])?.about(row)
            }
            else -> return
        }
        sheet.rows.forEach(take)
    }

    /** "B00ABCDE12_2021-03-04_EBOK_MANUAL": the day the reader or the device said "finished". */
    private fun finished(row: Row, books: KindleBooks) {
        val parts = row["asin_date_and_content_type"].split('_')
        if (parts.size < 2) return
        books.book(parts[0]).named(row["product_name"]).finished(dayOf(parts[1]))
    }

    /** One small file for each thing the reader ever got from Amazon, books and others. */
    private fun readRights(content: InputStream, books: KindleBooks) = try {
        val text = String(content.readNBytes(LargestRight)).removePrefix("\uFEFF")
        when (val root = JSONTokener(text).nextValue()) {
            is JSONObject -> readRight(root, books)
            is JSONArray -> root.objects().forEach { readRight(it, books) }
            else -> Unit
        }
    } catch (_: JSONException) {
        // One of thousands is broken: the others are still good.
    } catch (_: StackOverflowError) {
        // One made to harm, with lists in lists without end: Android's reader goes into each.
    }

    private fun readRight(root: JSONObject, books: KindleBooks) {
        val what = root.optJSONObject("resource") ?: return
        val asin = what.optString("ASIN").ifEmpty { what.optString("asin") }
        if (asin.isEmpty() || what.optString("resourceType") != "KindleEBook") return
        val bought = root.optJSONArray("rights")?.objects().orEmpty().any {
            it.optString("rightStatus", "Active") == "Active" &&
                it.optJSONObject("origin")?.optString("originType").orEmpty() in Bought
        }
        val title = what.optString("Product Name").ifEmpty { what.optString("productName") }
        books.book(asin).named(title).owned(bought)
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

    private companion object {
        /** Not what was borrowed, and not the dictionaries that come with a device. */
        val Bought = setOf("", "Purchase", "Gift", "PreOrder")
    }
}
