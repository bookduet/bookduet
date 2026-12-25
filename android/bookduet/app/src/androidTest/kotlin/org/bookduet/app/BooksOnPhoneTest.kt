package org.bookduet.app

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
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

    /** Whether the phone itself was turned or folded, and must be put back. */
    private var moved = false

    @Before
    fun start() {
        World.now = World()
        walker = Walker(app, World.now)
    }

    @After
    fun close() {
        World.now.close()
        if (!moved) return
        phone.setRotation(UiAutomation.ROTATION_UNFREEZE)
        fold(closed = false)
    }

    @Test fun epub() = opens("town.epub", "Фонарщик зажёг")

    @Test fun azw3() = opens("town.azw3", "Фонарщик зажёг")

    @Test fun mobi() = opens("town.mobi", "Фонарщик зажёг")

    @Test fun fb2InAnOldEncoding() = opens("town.fb2", "Фонарщик зажёг")

    @Test fun fb2InAZip() = opens("town.fb2.zip", "Фонарщик зажёг")

    @Test fun plainText() = opens("town.txt", "Глава 1")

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
        fun say(cfi: String) =
            ask("window.duet.receive(JSON.stringify({type: 'voice', cfi: '$cfi', color: '#2fa598'}))")
        val first = visible()
        say("epubcfi(/6/2!/4/8,/1:0,/1:40)")
        SystemClock.sleep(Settle)
        assertThat(visible()).isEqualTo(first)
        shot("voice")
        say("epubcfi(/6/4!/4/20,/1:0,/1:40)")
        assertThat(soon { "town" in visible() }).isTrue()
        shot("voice-2")
        expect("E1")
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
        moved = true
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
        stays("unfolding it")
    }

    @Test
    fun thePlaceIsThereWhenTheAppStartsAnew() {
        var there = ""
        read(sample("town.epub")) {
            repeat(3) { turn(work) }
            there = visible()
        }
        // As after Android has ended it: nothing is left but the database.
        val database = World.now.database
        World.now = World(database)
        walker = Walker(app, World.now)
        ActivityScenario.launch(MainActivity::class.java).use {
            walker.open(To.Read(work))
            assertThat(walker.soon { walker.visible() == there }).isTrue()
        }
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
private const val Frame = "document.getElementById('view').renderer.localName + " +
    "[...document.getElementById('view').renderer.getContents()]" +
    ".map(it => it.doc?.querySelector('img, image')?.localName)"

/** What can be read on the page now. */
private fun Walker.visible() = ask("document.getElementById('view').lastLocation?.range?.toString() ?? ''")

private val phone get() = InstrumentationRegistry.getInstrumentation().uiAutomation

private fun ask(phone: UiAutomation, command: String) = ParcelFileDescriptor.AutoCloseInputStream(
    phone.executeShellCommand(command)
).use { it.readBytes().decodeToString() }

/** Closes a phone that folds, and goes on outside, or opens it. */
private fun fold(closed: Boolean) = listOf(
    "cmd device_state state ${if (closed) 0 else "reset"}",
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
