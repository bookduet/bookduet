package org.bookduet.library

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.bookduet.store.Setting
import org.bookduet.store.SettingRows

/** One setting: its name in the database, its value at first, and how it is written. */
class Choice<T>(val name: String, val atFirst: T, val write: (T) -> String, val read: (String) -> T?)

fun choice(name: String, atFirst: Boolean) = Choice(name, atFirst, Boolean::toString, String::toBooleanStrictOrNull)

/** A number that isn't [among] those that mean something can't be read: settings also come from files. */
fun choice(name: String, atFirst: Int, among: IntRange = Int.MIN_VALUE..Int.MAX_VALUE) =
    Choice(name, atFirst, Int::toString) { text -> text.toIntOrNull()?.takeIf { it in among } }

fun choice(name: String, atFirst: Double) = Choice(name, atFirst, Double::toString, String::toDoubleOrNull)

fun choice(name: String, atFirst: String) = Choice(name, atFirst, { it }, { it })

inline fun <reified T : Enum<T>> choice(name: String, atFirst: T) =
    Choice(name, atFirst, { it.name }, { text -> enumValues<T>().find { it.name == text } })

/** Everything the reader has chosen in the app. Each area keeps its own [Choice]s next to what they change. */
@SingleIn(AppScope::class)
@Inject
class Settings(private val rows: SettingRows) {
    private val all = rows.all().map { rows -> rows.associate { it.name to it.value } }

    /** A value that can't be read, as after an update that dropped it, counts as never chosen. */
    fun <T> of(choice: Choice<T>): Flow<T> =
        all.map { it[choice.name]?.let(choice.read) ?: choice.atFirst }.distinctUntilChanged()

    /** The screen may be left right after a tap, which counts all the same. */
    suspend fun <T> set(choice: Choice<T>, value: T) =
        withContext(NonCancellable) { rows.put(Setting(choice.name, choice.write(value))) }
}
