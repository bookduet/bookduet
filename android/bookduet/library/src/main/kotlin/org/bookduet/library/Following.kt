package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.bookduet.store.Taste
import org.bookduet.store.TasteKind
import org.bookduet.store.Tastes

/** The authors the reader follows: the ones they said they like. Suggestions and notifications both look here. */
@SingleIn(AppScope::class)
@Inject
class Following(private val tastes: Tastes) {
    val authors: Flow<List<String>> =
        tastes.all().map { all -> all.filter { it.kind == TasteKind.Author && it.liked }.map { it.name } }

    fun follows(author: String): Flow<Boolean> = authors.map { author in it }.distinctUntilChanged()

    suspend fun follow(author: String, follow: Boolean = true) {
        if (follow) {
            tastes.put(Taste(kind = TasteKind.Author, name = author, liked = true))
        } else {
            tastes.delete(TasteKind.Author, author)
        }
    }
}
