package org.bookduet.app

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import org.bookduet.app.world.DrawnSpeech
import org.bookduet.app.world.Phone
import org.bookduet.app.world.day
import org.bookduet.library.Settings
import org.bookduet.nav.To
import org.bookduet.screen.reader.look.PageChoices
import org.bookduet.store.Connected
import org.bookduet.store.FoundBook
import org.bookduet.store.FoundFile
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Opens real files in the real page: every format, and what must be so whatever the book is. */
class BooksOnPhoneTest {

    @get:Rule
    val app = createEmptyComposeRule()

    private lateinit var walker: Walker
    private var work = 0L

    /** How far the phone was folded before a test turned or folded it. */
    private var before: String? = null

    @Before
    fun start() {
        World.now = World()
        walker = Walker(app, World.now)
    }

    @After
    fun close() {
        World.now.close()
        before?.let {
            phone.setRotation(UiAutomation.ROTATION_UNFREEZE)
            // A phone in the hand goes by its hinge again. One that was told to be folded is told so once more.
            fold("reset")
            if (folded() != it) fold(it)
        }
    }

    private fun fold(closed: Boolean) {
        if (before == null) before = folded()
        fold(if (closed) Closed else Opened)
    }

    @Test fun epub() = opens("town.epub", "Фонарщик зажёг")

    @Test fun azw3() = opens("town.azw3", "Фонарщик зажёг")

    @Test fun mobi() = opens("town.mobi", "Фонарщик зажёг")

    @Test fun fb2InAnOldEncoding() = opens("town.fb2", "Фонарщик зажёг")

    @Test fun fb2InAZip() = opens("town.fb2.zip", "Фонарщик зажёг")

    /** As old programs for Windows and DOS made them, with names in the letters of that time. */
    @Test
    fun fb2InAnOldZip() {
        val zip = ApplicationProvider.getApplicationContext<Context>().cacheDir.resolve("old.fb2.zip")
        ZipOutputStream(zip.outputStream(), Charset.forName("IBM866")).use { to ->
            to.putNextEntry(ZipEntry("Город под снегом.fb2"))
            sample("town.fb2").inputStream().use { it.copyTo(to) }
            to.closeEntry()
        }
        read(zip) { assertThat(soon { "Фонарщик зажёг" in words() }).isTrue() }
    }

    /** From a note or a quote the reader comes to its place, and can still go back to where they were. */
    @Test
    fun aNoteLeadsThereAndBack() = read(sample("town.epub")) {
        repeat(4) { turn(work) }
        val before = visible()
        open(To.Read(work, at = "epubcfi(/6/2!/4/4/1:0)"))
        assertThat(soon { "Фонарщик" in visible() }).isTrue()
        app.waitForIdle()
        assertThat(soon { exists("Back to page") }).isTrue()
        shot("way-back")
        tap("E1", "Back to page")
        assertThat(soon { !exists("Back to page") }).isTrue()
        assertThat(soon { visible() == before }).isTrue()
    }

    @Test fun plainText() = opens("town.txt", "Глава 1")

    /** What a reader does in any book of words, in the page that shows it. */
    @Test fun marksAndSearchInEpub() = marksAndSearch("town.epub")

    @Test fun marksAndSearchInFb2() = marksAndSearch("town.fb2")

    @Test fun marksAndSearchInMobi() = marksAndSearch("town.mobi")

    @Test fun marksAndSearchInAzw3() = marksAndSearch("town.azw3")

    @Test
    fun pdf() = read(sample("town.pdf")) {
        assertThat(soon { "img" in ask(Frame) }).isTrue()
        shot("town.pdf")
        turn(work)
        shot("town.pdf-2")
    }

    @Test
    fun comic() = read(sample("town.cbz")) {
        assertThat(soon { "img" in ask(Frame) }).isTrue()
        shot("town.cbz")
        turn(work)
        shot("town.cbz-2")
    }

    @Test
    fun aNoteOpensInPlace() = read(sample("town.epub")) {
        tapText("1", within = "a")
        assertThat(soon { "Note 1" in ask("document.body.innerText") }).isTrue()
        shot("note")
    }

    @Test
    fun aChapterFromRightToLeft() = read(sample("town.epub")) {
        open(To.Contents(work))
        tap("E5", "פרק 3")
        expect("E1")
        assertThat(soon { "העיר" in visible() }).isTrue()
        shot("right-to-left")
        val before = checkNotNull(now { placeOf(work) })
        assertThat(turn(work).fraction).isGreaterThan(before.fraction)
    }

    /** What the reader model tells it for [org.bookduet.library.Playing.sentence]. */
    @Test
    fun thePageFollowsAVoice() = read(sample("town.epub")) {
        fun say(cfi: String, follow: Boolean = true) = ask(
            "window.duet.receive(JSON.stringify({type: 'voice', cfi: '$cfi', color: '#2fa598', follow: $follow}))"
        )
        val first = visible()
        say("epubcfi(/6/2!/4/8,/1:0,/1:40)")
        SystemClock.sleep(Settle)
        assertThat(visible()).isEqualTo(first)
        assertThat(ask("$Overlay.innerHTML")).contains(Accent)
        shot("voice")
        say("epubcfi(/6/4!/4/20,/1:0,/1:40)", follow = false)
        SystemClock.sleep(Settle)
        assertThat(visible()).isEqualTo(first)
        say("epubcfi(/6/4!/4/20,/1:0,/1:40)")
        assertThat(soon { "town" in visible() }).isTrue()
        shot("voice-2")
        expect("E1")
    }

    @Test fun epubReadAloud() = readAloud("town.epub", "город затих")

    @Test fun fb2ReadAloud() = readAloud("town.fb2", "далеко ли до")

    @Test fun azw3ReadAloud() = readAloud("town.azw3", "город затих")

    @Test fun mobiReadAloud() = readAloud("town.mobi", "город затих")

    @Test fun plainTextReadAloud() = readAloud("town.txt", "Старая собака")

    /** The page is a picture: nothing is marked in it, but it turns with the voice. */
    @Test
    fun pdfReadAloud() = read(printed(Lamplighter)) {
        fun page() = ask("document.getElementById('view').renderer.index")
        assertThat(soon { page() == "0" }).isTrue()
        open(To.Read(work, listen = true))
        expect("E3")
        assertThat(soon { page() == "1" }).isTrue()
        shot("pdf-aloud")
        // The one who turns the page leaves the voice behind, and can go back to it.
        tapPage(0.9f, 0.5f)
        assertThat(soon { exists("Back to the voice") }).isTrue()
        tap("E3", "Back to the voice")
        assertThat(soon { page() == "1" && !exists("Back to the voice") }).isTrue()
        // It is said as it is printed, without the hyphens at the ends of lines.
        assertThat(DrawnSpeech.said).containsAtLeast(
            "Chapter 1",
            "The lamplighter came down the long street with a ladder on his shoulder."
        ).inOrder()
    }

    @Test
    fun aComicCantBeHeard() =
        cantBeHeard(sample("town.cbz"), "It's made of pictures, with no text to read aloud.")

    @Test
    fun aScanCantBeHeard() =
        cantBeHeard(printed(List(3) { "" }), "Its pages are photographs, with no text to read aloud.")

    /** The button is there, but grey, and says why. */
    private fun cantBeHeard(book: File, why: String) = read(book) {
        assertThat(soon { "img" in ask(Frame) }).isTrue()
        tapPage(0.5f, 0.5f)
        expect("E2")
        assertThat(soon { exists(why) }).isTrue()
        app.onNode(hasText("Listen") and hasText(why)).assertIsNotEnabled()
        shot("${book.name}-controls")
    }

    /**
     * With the voice of the phone, which says each sentence as two seconds of silence. [another] sentence comes a
     * good deal later, in the middle of the screen, where a tap brings up the controls at other times.
     */
    private fun readAloud(name: String, another: String) = read(sample(name)) {
        assertThat(soon { another in words() }).isTrue()
        open(To.Read(work, listen = true))
        expect("E3")
        assertThat(soon { linesDrawn() > 0 }).isTrue()
        SystemClock.sleep(Settle)
        assertThat(hasPhoneBars()).isFalse()
        shot("$name-aloud")
        tapText(another)
        expect("E3")
        assertThat(soon { another in spoken() }).isTrue()
        shot("$name-aloud-tapped")

        val page = visible()
        // The voice would soon come to the next page itself.
        repeat(2) { tapPage(0.9f, 0.5f) }
        assertThat(soon { exists("Back to the voice") }).isTrue()
        shot("$name-aloud-away")
        val elsewhere = visible()
        assertThat(elsewhere).isNotEqualTo(page)
        SystemClock.sleep(2 * Settle)
        assertThat(visible()).isEqualTo(elsewhere)
        tap("E3", "Back to the voice")
        assertThat(soon { spoken().isNotEmpty() && spoken() in visible() }).isTrue()
        assertThat(soon { !exists("Back to the voice") }).isTrue()

        tap("E3", "[pause]")
        tapPage(0.5f, 0.5f)
        expect("E2")
        shot("$name-aloud-controls")
    }

    @Test
    fun twoPagesWhenUnfolded() = read(sample("town.epub")) {
        fold(closed = false)
        fun pages(number: Int) = assertThat(soon { ask(Columns) == "$number" }).isTrue()
        pages(2)
        open(To.TwoPages(work))
        tap("E16", "One wide page")
        pages(1)
        shot("one-page")
        tap("E16", "Two pages")
        pages(2)
        fold(closed = true)
        pages(1)
        fold(closed = false)
        pages(2)
    }

    /** Each tap is a page, also when the one before is still turning. */
    @Test
    fun quickTapsTurnAsManyPages() = read(sample("town.epub")) {
        val pages = ask(PageNumber).toInt()
        repeat(4) { tapPage(0.9f, 0.5f) }
        assertThat(soon { ask(PageNumber).toInt() == pages + 4 }).isTrue()
    }

    @Test
    fun theEndLeadsOn() = read(sample("town.epub")) {
        open(To.Contents(work))
        tap("E5", "פרק 3")
        expect("E1")
        repeat(30) { if ("E1" in shown()) tapPage(0.9f, 0.5f) }
        assertThat(soon { "E1" !in shown() }).isTrue()
        assertThat(now { database.readings().of(work).first() }?.finishedAt).isNotNull()
    }

    /** The place is a word of the book, not a number of a page: it stays on the page however that is laid out. */
    @Test
    fun thePlaceStaysWhateverChanges() = read(sample("town.epub")) {
        repeat(3) { turn(work) }
        val word = visible().trim('"').take(QuoteLength)
        fun stays(after: String) = assertWithMessage(after).that(soon { word in visible() }).isTrue()
        now { Settings(database.settings()).set(PageChoices.Size, 28) }
        app.waitForIdle()
        SystemClock.sleep(Settle)
        stays("a larger text")
        fold(closed = false)
        stays("unfolding the phone")
        phone.setRotation(UiAutomation.ROTATION_FREEZE_90)
        SystemClock.sleep(Settle)
        stays("turning the phone")
        phone.setRotation(UiAutomation.ROTATION_FREEZE_0)
        fold(closed = true)
        app.waitForIdle()
        stays("folding the phone")
        shot("folded")
        fold(closed = false)
        app.waitForIdle()
        stays("unfolding it again")
    }

    @Test
    fun thePlaceIsThereWhenTheAppStartsAnew() {
        var there = ""
        read(sample("town.epub")) {
            repeat(3) { turn(work) }
            there = visible()
        }
        again { assertThat(soon { visible() == there }).isTrue() }
    }

    @Test
    fun aBadBookCanDoNothing() {
        val asked = CopyOnWriteArrayList<String>()
        World.now.network += { request -> null.also { asked += request.target } }
        read(sample("hostile.epub")) {
            assertThat(soon { "больше, чем ей можно" in words() }).isTrue()
            tapText("Нажми")
            SystemClock.sleep(Settle)
            assertThat(
                ask(
                    "[...document.getElementById('view').renderer.getContents()]" +
                        ".map(it => " +
                        "it.doc.documentElement.dataset.ran ?? 'nothing').join()"
                )
            ).isEqualTo("\"nothing\"")
            assertThat(ask("document.title")).doesNotContain("ran")
            assertThat(
                ask(
                    "performance.getEntriesByType('resource').map(it => it.name).filter(it => " +
                        "!it.startsWith('https://appassets.androidplatform.net/') && !it.startsWith('blob:')).length"
                )
            )
                .isEqualTo("0")
            expect("E1")
        }
        assertThat(asked).isEmpty()
        assertThat(World.now.phone.opened).isEmpty()
    }

    @Test
    fun aLargeBookOpensFast() {
        val file = largeBook()
        read(file) { shot("large") }
        repeat(2) { time ->
            val started = SystemClock.uptimeMillis()
            ActivityScenario.launch(MainActivity::class.java).use {
                walker.open(To.Read(work))
                walker.expect("E1")
                val asked = SystemClock.uptimeMillis()
                assertThat(walker.soon { walker.visible().length > QuoteLength }).isTrue()
                val shown = SystemClock.uptimeMillis()
                assertThat(walker.soon { walker.exists("left in chapter") }).isTrue()
                val measured = SystemClock.uptimeMillis()
                Log.i(
                    "BookDuet",
                    "large $time: start ${asked - started}, page ${shown - asked}, measured ${measured - shown}"
                )
            }
        }
    }

    private fun opens(name: String, text: String) = read(sample(name)) {
        assertThat(soon { text in words() }).isTrue()
        shot(name)
        val before = checkNotNull(now { placeOf(work) })
        val after = turn(work)
        assertThat(after.fraction).isGreaterThan(before.fraction)
        shot("$name-2")
    }

    private fun marksAndSearch(name: String) {
        var there = ""
        read(sample(name)) {
            holdWord("почтальон")
            expect("E6")
            tap("E6", "Highlight")
            expect("E1")
            assertThat(soon { now { database.marks().of(work).first() }.singleOrNull()?.text == "почтальон" }).isTrue()
            assertThat(soon { linesDrawn() > 0 }).isTrue()
            shot("$name-highlight")
            repeat(3) { turn(work) }
            there = visible()
        }
        again {
            assertThat(soon { visible() == there }).isTrue()
            open(To.SearchInBook(work))
            type("зажёг первый")
            tap("E11", "фонарь")
            expect("E1")
            assertThat(soon { "зажёг первый" in visible() }).isTrue()
            assertThat(soon { linesDrawn() > 1 }).isTrue()
            shot("$name-found")
            assertThat(now { placeOf(work) }?.copy).isNotNull()
        }
    }

    /** As after Android has ended the app: nothing is left but the database. */
    private fun again(then: Walker.() -> Unit) {
        World.now = World(World.now)
        walker = Walker(app, World.now)
        ActivityScenario.launch(MainActivity::class.java).use {
            walker.open(To.Read(work))
            walker.expect("E1")
            walker.then()
        }
    }

    private fun read(file: File, then: Walker.() -> Unit) {
        work = walker.now { add(file) }
        ActivityScenario.launch(MainActivity::class.java).use {
            walker.open(To.Read(work))
            walker.expect("E1")
            walker.soon { walker.now { placeOf(work) } != null }
            walker.then()
        }
    }

    private suspend fun World.add(file: File): Long {
        database.connections().put(Connected(Phone.Id, "phone", "This phone", addedAt = day(1), checkedAt = day(24)))
        val format = file.name.substringAfter('.')
        val files = listOf(FoundFile(format, file.length(), saved = file.path))
        database.books().add(Phone.Id, listOf(FoundBook(file.name, "Город под снегом", "BookDuet", files)), day(1))
        return database.books().search("Город").first().id
    }
}

private const val QuoteLength = 30
private const val Settle = 1_500L
private const val PageNumber = "document.getElementById('view').renderer.page"
private const val Columns = "(it => Math.round(it.size / parseFloat(" +
    "it.getContents()[0].doc.documentElement.style.columnWidth)))(document.getElementById('view').renderer)"
private const val Frame = "document.getElementById('view').renderer.localName + " +
    "[...document.getElementById('view').renderer.getContents()]" +
    ".map(it => it.doc?.querySelector('img, image')?.localName)"

private const val Accent = "47, 165, 152"

/** What is drawn over the text. */
private const val Overlay = "document.getElementById('view').renderer.getContents()[0].overlayer.element"

private fun Walker.linesDrawn() = ask("[...$Overlay.querySelectorAll('rect')].length").toIntOrNull() ?: 0

/** What can be read on the page now. */
private fun Walker.visible() = ask("document.getElementById('view').lastLocation?.range?.toString() ?? ''")

/** The sentence that the player says, as the page finds it. */
private fun Walker.spoken(): String {
    val listening = ApplicationProvider.getApplicationContext<TestDuet>().graph.listening
    val sentence = listening.now.value?.sentence ?: return ""
    return ask(
        "(() => { const view = document.getElementById('view'); const it = view.resolveNavigation('$sentence');" +
            "const doc = view.renderer.getContents().find(one => one.index === it.index)?.doc;" +
            "return doc ? it.anchor(doc).toString() : '' })()"
    ).trim('"')
}

private val phone get() = InstrumentationRegistry.getInstrumentation().uiAutomation

private fun ask(phone: UiAutomation, command: String) = ParcelFileDescriptor.AutoCloseInputStream(
    phone.executeShellCommand(command)
).use { it.readBytes().decodeToString() }

private const val Closed = "0"
private const val Opened = "2"

private fun folded() = ask(phone, "cmd device_state print-state").trim()

/** Brings a phone that folds into [state], and goes on there. */
private fun fold(state: String) = listOf(
    "cmd device_state state $state",
    "input keyevent WAKEUP",
    "wm dismiss-keyguard"
).forEach {
    ask(phone, it)
    SystemClock.sleep(Settle)
}

/** All the words of the section on the page. */
private fun Walker.words() = ask("document.getElementById('view').renderer.getContents()[0].doc.body.textContent")

/** One of the small books of `screen/reader`, as a file on the phone. */
internal fun sample(name: String): File {
    val phone = ApplicationProvider.getApplicationContext<Context>()
    val file = phone.cacheDir.resolve(name)
    checkNotNull(Checks::class.java.getResourceAsStream("/samples/$name")).use { from ->
        file.outputStream().use(from::copyTo)
    }
    return file
}

private val Lamplighter = listOf(
    "Chapter 1\nThe lamplighter came down the long street with a lad-\nder on his shoulder.",
    "He was late, and it was snowing already.\n" + "Nobody was there.\n".repeat(10),
    "The old dog knew the way better than anybody did."
)

/** A PDF with a page for each of [pages]. */
private fun printed(pages: List<String>): File {
    val document = PdfDocument()
    pages.forEachIndexed { index, words ->
        val page = document.startPage(PdfDocument.PageInfo.Builder(400, 600, index + 1).create())
        page.canvas.drawRect(20f, 300f, 380f, 580f, Paint().apply { color = Color.LTGRAY })
        words.lines().forEachIndexed { line, text ->
            page.canvas.drawText(text, 20f, 40f + line * 24, Paint().apply { textSize = 14f })
        }
        document.finishPage(page)
    }
    val file = ApplicationProvider.getApplicationContext<Context>().cacheDir.resolve("printed.pdf")
    file.outputStream().use(document::writeTo)
    document.close()
    return file
}

/** Keeps a picture of the screen for who wants to look. */
fun Walker.shot(name: String) {
    app.waitForIdle()
    SystemClock.sleep(300)
    val folder = ApplicationProvider.getApplicationContext<Context>().filesDir.resolve("shots").apply { mkdirs() }
    val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
    folder.resolve("$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/** Five megabytes of text in forty chapters. */
private fun largeBook(): File {
    val file = ApplicationProvider.getApplicationContext<Context>().cacheDir.resolve("large.fb2")
    val line = "<p>Вечером город затих, и только фонарщик шёл по длинной улице. " +
        "Снег ложился на крыши и на старые часы.</p>"
    file.bufferedWriter().use { to ->
        to.write(
            """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">"""
        )
        to.write(
            "<description><title-info><book-title>Город</book-title><lang>ru</lang></title-info></description><body>"
        )
        repeat(40) { chapter ->
            to.write("<section><title><p>Глава ${chapter + 1}</p></title>")
            repeat(5_000_000 / 40 / line.toByteArray().size) { to.write(line) }
            to.write("</section>")
        }
        to.write("</body></FictionBook>")
    }
    return file
}
