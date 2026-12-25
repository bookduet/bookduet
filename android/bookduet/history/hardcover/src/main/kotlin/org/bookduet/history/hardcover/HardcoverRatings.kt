package org.bookduet.history.hardcover

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.bookduet.library.history.RatedBook
import org.bookduet.sources.SourceProblem
import org.bookduet.store.differInNumber
import org.bookduet.store.samenessOf

/** Writes the reader's stars on their shelves there. */
internal class HardcoverRatings(private val api: HardcoverApi) {

    /** False when no book there is surely the same. */
    suspend fun rate(token: String, book: RatedBook): Boolean {
        val there = numbered(token, book) ?: named(token, book) ?: return false
        val me = api.ask<Mine>(token, OnShelf, buildJsonObject { put("book", there) }).me.firstOrNull()
            ?: throw SourceProblem.WrongLogin()
        val stars = buildJsonObject { put("rating", book.stars) }
        // Stars taken back from a book that isn't on the shelves are no reason to put it there.
        val row = me.shelved.firstOrNull()?.id ?: if (book.stars == null) return true else {
            val new = buildJsonObject {
                put("book_id", there)
                put("status_id", if (book.finished) Read else Reading)
                put("privacy_setting_id", me.privacy)
            }
            api.ask<Added>(token, Add, buildJsonObject { put("book", new) }).change.row()
        }
        api.ask<Changed>(token, Change, stars.of(row)).change.row()
        return true
    }

    /** Volumes of a set may share its ISBN, so the numbers in the titles have to be the same too. */
    private suspend fun numbered(token: String, book: RatedBook): Int? {
        val isbn = book.isbn.orEmpty().uppercase().filter { it.isDigit() || it == 'X' }.ifEmpty { return null }
        val question = if (isbn.length == LongIsbn) ByNumber else ByNumber.replace("isbn_13", "isbn_10")
        return api.ask<Known>(token, question, buildJsonObject { put("isbn", isbn) }).books
            .firstOrNull { !differInNumber(it.title, book.title) }?.id
    }

    private suspend fun named(token: String, book: RatedBook): Int? {
        val words = buildJsonObject { put("words", "${book.title} ${book.author}") }
        val same = samenessOf(book.title, book.author) ?: return null
        return api.ask<Found>(token, ByName, words).search?.results?.hits.orEmpty().map { it.document }
            .find { found -> found.authors.any { samenessOf(found.title, it) == same } }?.id?.toIntOrNull()
    }

    private fun JsonObject.of(row: Int) = buildJsonObject {
        put("id", row)
        put("book", this@of)
    }

    private fun Done?.row(): Int = this?.row?.id ?: throw SourceProblem.Broken("Hardcover didn't take the rating")

    @Serializable
    private class Known(val books: List<Titled> = emptyList())

    @Serializable
    private class Titled(val id: Int, val title: String = "")

    @Serializable
    private class Id(val id: Int)

    @Serializable
    private class Found(val search: Results? = null)

    @Serializable
    private class Results(val results: Hits? = null)

    @Serializable
    private class Hits(val hits: List<Hit> = emptyList())

    @Serializable
    private class Hit(val document: Book)

    @Serializable
    private class Book(
        val id: String = "",
        val title: String = "",
        @SerialName("author_names") val authors: List<String> = emptyList()
    )

    @Serializable
    private class Mine(val me: List<Me> = emptyList())

    @Serializable
    private class Me(
        @SerialName("account_privacy_setting_id") val privacy: Int,
        @SerialName("user_books") val shelved: List<Id> = emptyList()
    )

    @Serializable
    private class Added(@SerialName("insert_user_book") val change: Done? = null)

    @Serializable
    private class Changed(@SerialName("update_user_book") val change: Done? = null)

    @Serializable
    private class Done(@SerialName("user_book") val row: Id? = null)

    private companion object {
        const val Reading = 2
        const val Read = 3
        const val LongIsbn = 13
        const val ByNumber = "query ByNumber(\$isbn: String!) " +
            "{ books(where: { editions: { isbn_13: { _eq: \$isbn } } }, limit: 1) { id title } }"
        const val ByName = "query ByName(\$words: String!) " +
            "{ search(query: \$words, query_type: \"Book\", per_page: 10, page: 1) { results } }"
        const val OnShelf = "query OnShelf(\$book: Int!) { me { account_privacy_setting_id " +
            "user_books(where: { book_id: { _eq: \$book } }, limit: 1) { id } } }"
        const val Add = "mutation Add(\$book: UserBookCreateInput!) " +
            "{ insert_user_book(object: \$book) { user_book { id } error } }"
        const val Change = "mutation Change(\$id: Int!, \$book: UserBookUpdateInput!) " +
            "{ update_user_book(id: \$id, object: \$book) { user_book { id } error } }"
    }
}
