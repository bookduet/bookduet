package org.bookduet.screen.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Clock
import java.time.ZonedDateTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.bookduet.library.Shelf
import org.bookduet.library.sync.Checked
import org.bookduet.library.sync.Syncing
import org.bookduet.screen.reader.book.BookNow
import org.bookduet.screen.reader.book.Desk
import org.bookduet.screen.reader.book.OpenBook
import org.bookduet.screen.reader.book.find
import org.bookduet.store.Place
import org.bookduet.store.PlaceKind
import org.bookduet.store.Places
import org.bookduet.store.isAudio

/** Where all the reader's devices are in one book, the last one first. */
internal data class DevicesNow(
    val book: BookNow,
    /** Where this phone is, by eye or by ear. Null when the book was never opened here. */
    val mine: Place?,
    /** The same, by ear alone. */
    val heard: Place?,
    val others: List<Place>,
    /** In milliseconds since 1970. */
    val checkedAt: Long?,
    val today: ZonedDateTime,
    /** Whether the page is open, so that this phone is there now. */
    val reading: Boolean = false
) {
    /** This phone's place in the recording, in milliseconds. */
    val heardAt: Long? get() = heard?.at?.toLongOrNull()
    val isHeard: Boolean get() = mine?.kind == PlaceKind.Audio || !hasText

    /** The recording to hear [place] in, and when in it. */
    fun timeOf(place: Place): Pair<Long, Long?>? {
        val copies = book.book?.copies.orEmpty().filter { it.isAudio }
        val same = copies.find { it.id == place.copy && place.kind == PlaceKind.Audio }
        val copy = same ?: copies.firstOrNull() ?: return null
        val at = place.at.takeIf { same != null }?.toLongOrNull()
        return copy.id to (at ?: copy.minutes?.let { (place.fraction * it * Minute).toLong() })
    }

    val hasText: Boolean get() = book.book?.copies.orEmpty().any { !it.isAudio }
    val hasAudio: Boolean get() = book.book?.copies.orEmpty().any { it.isAudio }

    private companion object {
        const val Minute = 60_000
    }
}

/** What the reader can do on [DevicesScreen]. */
internal class DevicesDo(
    val check: () -> Unit,
    /** Null for this phone's own place: there is nowhere to go to. */
    val go: (Place?) -> Unit,
    val back: () -> Unit
)

internal class DevicesModel(
    private val work: Long,
    private val desk: Desk,
    private val syncing: Syncing,
    shelf: Shelf,
    places: Places,
    clock: Clock
) : ViewModel() {
    /** Only when it is open anyway: to open a large book takes a while, and here it only tells the pages better. */
    private var held: OpenBook? = desk.takeOpen(work)

    private val book: Flow<BookNow> = held?.state ?: shelf.book(work).map { BookNow(it) }

    val now: StateFlow<DevicesNow?> = combine(
        book,
        places.of(work),
        syncing.checkedAt(work)
    ) { book, places, checkedAt ->
        val (mine, others) = places.partition { it.device == Place.ThisDevice }
        DevicesNow(
            book,
            mine.maxWithOrNull(compareBy({ it.seenAt }, { it.kind == PlaceKind.Text })),
            mine.find { it.kind == PlaceKind.Audio },
            others,
            checkedAt,
            ZonedDateTime.now(clock),
            held?.isBeingRead == true
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What came of the last check. Null while it runs. */
    var checked by mutableStateOf<Checked?>(null)
        private set
    private var checking: Job? = null

    init {
        check()
    }

    fun check() {
        if (checking?.isActive == true) return
        checked = null
        checking = viewModelScope.launch { checked = syncing.check(work) }
    }

    /** Goes to [place] in the text. When that is done, the page can be shown. */
    fun goTo(place: Place, then: (OpenBook) -> Unit) {
        val mine = now.value?.mine?.takeIf { it.kind == PlaceKind.Text }
        viewModelScope.launch {
            val open = held
            val book = open ?: desk.take(work).also { held = it }
            book.places.choseAmong(now.value?.others.orEmpty())
            val to = book.find(place)
            if (open != null) book.leap(to)
            // The page isn't there yet to say where the reader was.
            else book.leap(to, mine?.takeIf { it.at.isNotEmpty() }?.let { BookNow.WayBack(it.at, it.page) })
            then(book)
        }
    }

    /** Stays where this phone is. */
    fun stay() = held?.places?.choseAmong(now.value?.others.orEmpty())

    override fun onCleared() {
        if (held != null) desk.putBack(work)
    }
}
