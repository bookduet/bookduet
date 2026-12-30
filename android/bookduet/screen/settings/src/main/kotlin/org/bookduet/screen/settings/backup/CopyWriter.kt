package org.bookduet.screen.settings.backup

import dev.zacsweers.metro.Inject
import java.io.OutputStream
import java.time.Clock
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.bookduet.library.Choices
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Work

/** Writes everything the reader made to one file, a piece at a time, however large the library. */
@Inject
class CopyWriter(database: DuetDatabase, private val clock: Clock) {
    private val rows = database.copying()
    private val histories = database.pastBooks()
    private val json = Json { encodeDefaults = false }

    suspend fun write(to: OutputStream): CopiedCounts {
        val zip = ZipOutputStream(to.buffered())
        zip.one("about", CopiedAbout(version = Format, madeAt = clock.millis()))
        var notes = 0
        // First: what the reader changes while the copy is made was then not agreed on yet, and isn't lost.
        val shared = zip.many("shared") { add -> rows.shared().forEach { add(it.copied()) } }
        val counts = CopiedCounts(
            shared = shared,
            books = zip.many("books") { add ->
                forEachBook {
                    notes += it.marks.count { mark -> !mark.deleted }
                    add(it)
                }
            },
            lists = zip.many("lists") { add -> rows.lists().forEach { add(it.copied(listed(it.id))) } },
            imports = zip.many("history") { add ->
                rows.imports().forEach { add(it.copied(past(it.id), histories.notes(it.id))) }
            },
            tastes = zip.many("taste") { add -> rows.tastes().forEach { add(it.copied()) } },
            hidden = zip.many("hidden") { add -> rows.hidden().forEach { add(it.copied()) } },
            sources = zip.many("sources") { add -> rows.connected().mapNotNull { it.copied() }.forEach { add(it) } },
            settings = zip.many("settings") { add ->
                rows.settings().filterNot { it.name.startsWith(Choices.OnThisPhone) }.forEach { add(it.copied()) }
            }
        ).copy(notes = notes)
        zip.one("end", counts)
        zip.finish()
        zip.flush()
        return counts
    }

    private suspend fun forEachBook(add: suspend (CopiedBook) -> Unit) {
        var last = 0L
        while (true) {
            val works = rows.touched(last, AtOnce).ifEmpty { return }
            last = works.last().id
            val ids = works.map { it.id }
            val readings = rows.readings(ids).associateBy { it.work }
            val places = rows.places(ids).groupBy { it.work }
            val marks = rows.marks(ids).groupBy { it.work }
            val sittings = rows.sittings(ids).groupBy { it.work }
            works.forEach { work ->
                add(
                    CopiedBook(
                        work.copied(),
                        readings[work.id]?.copied(),
                        places[work.id].orEmpty().map { it.copied() },
                        marks[work.id].orEmpty().map { it.copied() },
                        sittings[work.id].orEmpty().map { it.copied() }
                    )
                )
            }
        }
    }

    private suspend fun listed(list: Long): List<CopiedListed> = rows.listed(list).chunked(AtOnce).flatMap { books ->
        val works = works(books.mapNotNull { it.work })
        val others = rows.others(books.mapNotNull { it.other }).associateBy { it.id }
        books.mapNotNull { it.copied(works[it.work], others[it.other]) }
    }

    private suspend fun past(import: Long): List<CopiedPast> {
        val sittings = histories.sittings(import).groupBy { it.same }
        return rows.past(import).chunked(AtOnce).flatMap { books ->
            val works = works(books.flatMap { listOfNotNull(it.work, it.gaveTo) }.distinct())
            books.map { it.copied(works[it.work], works[it.gaveTo], sittings[it.same].orEmpty()) }
        }
    }

    private suspend fun works(ids: List<Long>): Map<Long, Work> = rows.works(ids).associateBy { it.id }

    private inline fun <reified T> ZipOutputStream.one(name: String, what: T) {
        putNextEntry(ZipEntry("$name.json"))
        write(json.encodeToString(what).toByteArray())
        closeEntry()
    }

    /** One array, a thing on each line. Says how many there were. */
    private suspend inline fun <reified T> ZipOutputStream.many(
        name: String,
        all: (add: suspend (T) -> Unit) -> Unit
    ): Int {
        var count = 0
        putNextEntry(ZipEntry("$name.json"))
        write('['.code)
        all {
            write((if (count++ == 0) "\n" else ",\n").toByteArray())
            write(json.encodeToString(serializer<T>(), it).toByteArray())
        }
        write("\n]\n".toByteArray())
        closeEntry()
        return count
    }

    private companion object {
        const val AtOnce = 200
    }
}

/** Null for a folder of this phone: another one doesn't have it, and couldn't open it if it had. */
private fun Connected.copied(): CopiedSource? {
    val web = address?.let { it.withoutKeys() ?: return null }
    return CopiedSource(id, kind, name, web, user, options, addedAt)
}

/** An address can carry a login: "https://me:secret@home.example/?apiKey=secret". Null when it isn't a web address. */
internal fun String.withoutKeys(): String? = toHttpUrlOrNull()?.newBuilder()
    ?.username("")?.password("")?.query(null)?.fragment(null)?.build()?.toString()
