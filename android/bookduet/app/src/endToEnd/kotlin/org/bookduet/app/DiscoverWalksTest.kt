@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions") // They are sentences.

package org.bookduet.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.bookduet.app.world.AnyNetwork
import org.bookduet.app.world.FreeFantasy
import org.bookduet.app.world.FreeLibrariesSilent
import org.bookduet.app.world.HomeServer
import org.bookduet.app.world.LongBestList
import org.bookduet.app.world.ManyFree
import org.bookduet.app.world.OtherReaders
import org.bookduet.app.world.Phone
import org.bookduet.app.world.TwoOfOneName
import org.bookduet.app.world.WantsCourts
import org.bookduet.app.world.type
import org.bookduet.nav.PickedFile
import org.bookduet.nav.To
import org.bookduet.testing.sample
import org.junit.Test
import org.junit.runner.RunWith

/** What the reader does with suggestions, free books and shops from one screen to the next. */
@RunWith(AndroidJUnit4::class)
class DiscoverWalksTest : Checks() {

    @Test
    fun `a book that is not for the reader leaves every row and list until it is brought back`() = walk("C2") {
        hold("C2", "The Courts of Chaos")
        tap("C6", "Not for me")
        expect("C2")
        gone("The Courts of Chaos")
        tap("C2", "Shops")
        see("C8", "A new novel")
        gone("The Courts of Chaos")
        tap("C8", "All")
        tap("C2", "Fantasy")
        see("C3", "The Guns of Avalon")
        gone("The Courts of Chaos")
        toNotMyTaste("Hidden from suggestions")
        see("G6", "The Courts of Chaos")
        tap("G6", "Bring back")
        tap("G6", "Back")
        tap("G1", "Back")
        tab("Discover")
        tap("C1", "All")
        see("C2", "The Courts of Chaos")
    }

    @Test
    fun `an own book that is not for the reader leaves its rows and undo brings it back`() = walk("C1") {
        hold("C1", "Ампир «В»")
        tap("C6", "Not for me")
        expect("C1")
        gone("Ампир «В»")
        tap("C12", "Undo")
        see("C1", "Ампир «В»")
    }

    @Test
    fun `a row that was hidden stays away until it is brought back`() = walk("C9") {
        tap("C9", "Hide this row")
        expect("C2")
        gone("Loved in your genres")
        tab("Home")
        tab("Discover")
        tap("C1", "All")
        see("C2", "Yours, now as audiobooks")
        gone("Loved in your genres")
        toNotMyTaste("Row hidden")
        see("G6", "Rows you hid in Discover", "1 row")
        tap("G6", "Bring back")
        tap("G6", "Back")
        tap("G1", "Back")
        tab("Discover")
        tap("C1", "All")
        see("C2", "Loved in your genres")
    }

    @Test
    fun `the best and the bestsellers can be seen from the part with the books of the reader`() = walk("C1") {
        tap("C1", "Fantasy")
        see("C3", "Only books you have.")
        gone("The Courts of Chaos")
        tap("C3", "Back")
        tap("C1", "Bestsellers")
        see("C10", "Nobody has rated these yet")
        tap("C10", "Most sold")
        see("C10", "Bestseller one")
        gone("Nobody has rated these yet")
    }

    @Test
    fun `a book read elsewhere can be rated and is suggested no more`() = walk("C2") {
        hold("C2", "The Courts of Chaos")
        tap("C6", "Already read")
        expect("D3")
        putAway("Marked as read")
        tap("D3", "4 stars")
        soon { said()?.stars == 4.0 }
        assertThat(said()!!.stars).isEqualTo(4.0)
        tap("D3", "Back")
        expect("C2")
        gone("The Courts of Chaos")
    }

    @Test
    fun `a bestseller that was read leaves Home and the list of bestsellers`() = walk("B1", OtherReaders) {
        see("B1", "Bestsellers", "Bestseller one")
        hold("B1", "Bestseller one")
        see("C6", "Bestseller one", "An author")
        gone("Why this?")
        tap("C6", "Already read")
        expect("D3")
        putAway("Marked as read")
        tap("D3", "Back")
        expect("B1")
        gone("Bestseller one")
        tap("B1", "See all, Bestsellers")
        see("C10", "Bestseller two")
        gone("Bestseller one")
        hold("C10", "Bestseller two")
        tap("C6", "Not for me")
        expect("C10")
        gone("Bestseller two")
        // One of the reader's own, which has no genre to look for more of.
        hold("C10", "The Guns of Avalon")
        see("C6", "The Guns of Avalon")
        gone("More like this")
        tap("C6", "Already read")
        expect("D5")
        tap("D5", "Back")
        expect("C10")
        gone("The Guns of Avalon")
    }

    @Test
    fun `without a server the phone suggests by itself and says what a server adds`() = walk("C1", noServer) {
        see("C1", "Because you are reading", "Pick one for me")
        tap("C1", "All")
        see("C14", "More with your own server", "Free books others love", "Alice in Wonderland")
        open(To.BestOf("Fantasy"))
        see("C3", "These are your own books.")
        open(To.Bestsellers)
        see("C10", "More with your own server")
        tap("C10", "What a server adds")
        expect("I19")
    }

    @Test
    fun `without a network there is what was there before and how old it is`() = walk("C2") {
        see("C2", "The Courts of Chaos")
        tap("C2", "Free")
        see("C7", "Alice in Wonderland")
        see("C7", "420K")
        world.offline = true
        world.clock.at = world.clock.at.plus(Duration.ofDays(2))
        tab("Home")
        // Long enough for what was asked to be asked again.
        Thread.sleep(6_000)
        tab("Discover")
        tap("C1", "All")
        see("C2", "The Courts of Chaos", "Your server doesn't answer now. This is from 24 December.")
        tap("C2", "Free")
        see("C7", "Alice in Wonderland", "This is from 24 December.", "Some free libraries don't answer now.")
    }

    @Test
    fun `free libraries that stay silent say so`() = walk("C7", FreeLibrariesSilent) {
        see("C7", "Some free libraries don't answer now.", "From 4 free libraries")
        write("C7", "alice")
        see("C7", "Some free libraries don't answer now.")
    }

    @Test
    fun `a free book is searched and fetched and opened and is in the library from then on`() = walk("C7", AnyNetwork) {
        write("C7", "alice")
        tap("C7", "Alice in Wonderland")
        expect("D9")
        tap("D9", "Project Gutenberg")
        tap("D9", "Get and read")
        expect("E1")
        val copy = runBlocking { world.database.books().copiesNamed("gutenberg", "Alice in Wonderland null") }
        assertThat(copy.single().saved).isNotNull()
        assertThat(File(copy.single().saved!!).readBytes()).isEqualTo(sample("alice.epub"))
        open(To.Library())
        see("B2", "Alice in Wonderland")
    }

    @Test
    fun `readings that were only looked at leave the library again`() = walk("D9") {
        tap("D9", "LibriVox audiobook")
        see("D4", "Reader 1", "Reader 6")
        tap("D4", "Back")
        expect("D9")
        assertThat(soon { runBlocking { world.database.books().search("Alice").isEmpty() } }).isTrue()
    }

    @Test
    fun `the best list goes on as far as the reader scrolls`() = walk("C3", LongBestList) {
        see("C3", "Long list 1", "Long list 100", "Long list 214")
    }

    @Test
    fun `a book rated from the best list leaves it`() = walk("C3") {
        tap("C3", "The Courts of Chaos")
        tap("D2", "49K")
        tap("D3", "4 stars")
        tap("D3", "Back")
        tap("D2", "Back")
        expect("C3")
        gone("The Courts of Chaos")
        see("C3", "The Guns of Avalon")
    }

    @Test
    fun `the best list is where it was when one comes back from a book`() = walk("C3", LongBestList) {
        see("C3", "Long list 100")
        tap("C3", "Long list 101")
        tap("D2", "Back")
        expect("C3")
        assertThat(exists("Long list 101")).isTrue()
    }

    @Test
    fun `books that go by one name are all there`() = walk("C1", TwoOfOneName, noServer) {
        see("C1", "Short, for one evening", "Poems")
        tap("C1", "Free")
        write("C7", "poems")
        see("C7", "Poems")
    }

    @Test
    fun `an own book that was read leaves the rows at once`() = walk("C1") {
        hold("C1", "Ампир «В»")
        tap("C6", "Already read")
        expect("D5")
        putAway("Marked as read")
        tap("D5", "Back")
        expect("C1")
        gone("Ампир «В»")
    }

    @Test
    fun `free books go on from where the reader is`() = walk("C7", ManyFree) {
        write("C7", "long")
        see("C7", "Long story 30")
        assertThat(soon { !exists("Long story 1.") && exists("Long story 31.") }).isTrue()
        see("C7", "Long story 70")
    }

    @Test
    fun `free books of a genre are in the order that is chosen`() = walk("C3", FreeFantasy) {
        tap("C3", "[sort icon]")
        tap("C4", "Free")
        tap("C4", "Show the books")
        see("C3", "Best fantasy")
        inOrder("Loved by all", "Loved by a few", "Known to nobody")
        assertThat(sees("C3", "Fantasy of another kind")).isFalse()
        tap("C3", "Highest rated")
        gone("Loved by a few")
        gone("Known to nobody")
        see("C3", "Loved by all")
        tap("C3", "Hidden gems")
        gone("Loved by all")
        see("C3", "Loved by a few")
    }

    @Test
    fun `without scores free books have no order to choose and no numbers`() = walk("C3", FreeFantasy) {
        runBlocking { world.database.connections().delete(HomeServer.Id) }
        tap("C3", "[sort icon]")
        tap("C4", "Free")
        tap("C4", "Show the books")
        see("C3", "Loved by all", "Known to nobody")
        listOf("Best fantasy", "Highest rated").forEach { gone(it) }
    }

    @Test
    fun `a filter counts for the list and is there the next time`() = walk("C4") {
        val asked = asked()
        tap("C4", "Русский")
        tap("C4", "10K")
        tap("C4", "Show")
        expect("C3")
        assertThat(soon { asked.any { "/best?genre=Fantasy&order=loved&languages=en&atLeast=10000" in it } }).isTrue()
        tap("C3", "[sort icon]")
        expect("C4")
        assertThat(isOn("C4", "Русский")).isFalse()
        assertThat(isOn("C4", "10K")).isTrue()
    }

    @Test
    fun `what is remembered is looked for again and said when it is there`() = walk("C13") {
        tap("C13", "Remember it for later")
        expect("C12")
        type("C13", "пилевен", "")
        see("C5", "Remembered for later", "пилевен")
    }

    @Test
    fun `a file from a shop takes the place of the book that was wanted`() = walk("D10", WantsCourts, phoneIsSetUp) {
        world.phone.file = picked("courts.fb2", fictionBook("The Courts of Chaos", "Roger", "Zelazny"))
        tap("D10", "Choose the file")
        expect("D1")
        val (works, others) = runBlocking {
            val lists = world.database.lists()
            lists.on(lists.wanted()!!).first().partition { it.work != null }
        }
        assertThat(works).hasSize(1)
        assertThat(others).isEmpty()
        tap("D1", "Back")
        see("D2", "In your library")
    }

    @Test
    fun `a book another app shares opens and is in the library`() = walk("B1", phoneIsSetUp) {
        val file = picked("courts.fb2", fictionBook("The Courts of Chaos", "Roger", "Zelazny"))
        val share = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Uri.parse(file.address))
        app.runOnIdle {
            val shown = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single()
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(shown, share)
        }
        see("D1", "The Courts of Chaos")
    }

    @Test
    fun `a file without a book says so`() = walk("D10") {
        world.phone.file = picked("receipt.txt", "Thank you".toByteArray())
        tap("D10", "Choose the file")
        assertThat(soon { exists("There is no book in this file.") }).isTrue()
        expect("D10")
    }

    @Test
    fun `prices are asked for the own country and without prices the shops are still there`() = walk("D2") {
        val asked = asked()
        tap("D2", "United Kingdom")
        tap("H6", "Change")
        tap("H13", "France")
        tap("H6", "Back")
        see("D2", "France")
        assertThat(soon { asked.any { "/offers" in it && """"country":"FR"""" in it } }).isTrue()
        runBlocking { world.database.connections().delete(HomeServer.Id) }
        see(
            "D2",
            "Prices and more shops need your own BookDuet server.",
            "Amazon",
            "Kindle app only",
            "Audible"
        )
        tap("D2", "Amazon")
        assertThat(world.phone.opened.last()).startsWith("https://www.amazon.fr/s?")
    }

    /** What our server is asked from now on: the address, and what is sent with it. */
    private fun Walker.asked() = CopyOnWriteArrayList<String>().also { all ->
        world.network.add(0) { request ->
            all += request.target + request.body?.utf8().orEmpty()
            null
        }
    }

    private val noServer = World.Part { database.connections().delete(HomeServer.Id) }

    /** The reader picked no folder yet; the drawings' phone isn't set up at all. */
    private val phoneIsSetUp = World.Part { database.connections().setOptions(Phone.Id, "{}") }

    private fun picked(name: String, bytes: ByteArray): PickedFile {
        val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, name).apply { writeBytes(bytes) }
        return PickedFile(Uri.fromFile(file).toString(), name)
    }

    private fun fictionBook(title: String, first: String, last: String) =
        """
        <?xml version="1.0" encoding="utf-8"?>
        <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
        <author><first-name>$first</first-name><last-name>$last</last-name></author>
        <book-title>$title</book-title><lang>en</lang></title-info></description>
        <body><section><p>A text.</p></section></body></FictionBook>
        """.trimIndent().toByteArray()

    private fun Walker.said() = runBlocking {
        world.database.pastBooks().pastSignals().find { it.title == "The Courts of Chaos" }
    }

    /** The message that says [said] is over the bottom of the screen for a while. */
    private fun Walker.putAway(said: String) {
        if (exists(said)) tap("C12", said)
    }

    private fun Walker.toNotMyTaste(said: String) {
        tab("More")
        tap("F1", "Your taste")
        expect("G1")
        putAway(said)
        tap("G1", "Not my taste")
        expect("G6")
    }

    private fun Walker.gone(label: String) = assertWithMessage("$label is gone").that(soon { !exists(label) }).isTrue()

    /** On a screen that shows all of [labels] at once: from its top to its end. */
    private fun Walker.inOrder(vararg labels: String) {
        val isThere = soon {
            val tops = labels.mapNotNull { label ->
                app.onAllNodes(hasText(label)).fetchSemanticsNodes(false).firstOrNull()?.positionInRoot?.y
            }
            tops.size == labels.size && tops == tops.sorted()
        }
        assertWithMessage(labels.joinToString()).that(isThere).isTrue()
    }
}
