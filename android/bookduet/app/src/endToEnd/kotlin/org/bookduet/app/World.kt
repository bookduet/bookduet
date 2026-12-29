package org.bookduet.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.core.graphics.createBitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import dev.zacsweers.metro.createGraphFactory
import java.io.IOException
import java.nio.ByteBuffer
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.bookduet.app.world.DrawnSpeech
import org.bookduet.app.world.Paper
import org.bookduet.app.world.PaperPage
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.player.Speech
import org.bookduet.ratings.RatingChoices
import org.bookduet.screen.reader.page.Pages
import org.bookduet.screen.reader.page.WebPages
import org.bookduet.screen.start.Started
import org.bookduet.sources.Secrets
import org.bookduet.sources.Source
import org.bookduet.store.DuetDatabase
import org.bookduet.store.Setting

/**
 * Everything outside the app, as one test wants it: what is in the phone's database, what servers answer, what time it
 * is and what the reader picks in Android's own screens. The app itself is the real one, whole.
 */
class World private constructor(private val queries: ThreadPoolExecutor, val database: DuetDatabase) {
    /** [queries] are of this world's database alone, so that they can be waited for. */
    private constructor(queries: ThreadPoolExecutor) : this(
        queries,
        Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            DuetDatabase::class.java
        ).setQueryExecutor(queries).build()
    )

    constructor() : this(Executors.newFixedThreadPool(QueriesAtOnce) as ThreadPoolExecutor)

    /** Another world with the database of [before], as after a restart of the app. */
    constructor(before: World) : this(before.queries, before.database)

    val clock = TestClock()
    val phone = TestPhone()
    val secrets = TestSecrets()

    /** What the reader's other devices know this phone by. */
    var me = "Phone"

    /** Sources that answer in place of what their kind would open, by the number of the connection. */
    val sources = ConcurrentHashMap<String, Source>()

    /** What the network answers, by the start of the path; the first that knows an answer gives it. */
    val network = CopyOnWriteArrayList<(RecordedRequest) -> MockResponse?>()
    var offline = false

    /** What the phone itself asked sites with ratings. */
    val asksForRatings = CopyOnWriteArrayList<String>()

    /** What the reader changed about a source on our server: which, and how. */
    val serverTold = CopyOnWriteArrayList<Pair<String, String>>()

    val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                network.takeUnless { offline }?.firstNotNullOfOrNull { it(request) } ?: MockResponse(code = NotFound)
        }
        start()
    }

    /** Every address is this world's [server]. The path says what is asked, and the header "Site" of whom. */
    fun http(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val asked = chain.request()
        val here = asked.url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        if (offline) throw IOException("offline")
        chain.proceed(
            asked.newBuilder().url(here).header("Site", asked.url.host).build()
        ).newBuilder().request(asked).build()
    }.build()

    /** What draws a book: the real page on a phone, and [PaperPage] where there is none. */
    var pages: Pages =
        if (Checks.OnPhone) WebPages else Pages { context, _ -> PaperPage(context, paper).also { paperPage = it } }
    @Volatile var paperPage: PaperPage? = null

    /** What the phone can say by itself. */
    var speech: Speech = DrawnSpeech

    /** What the book says that [PaperPage] shows. */
    var paper = Paper()

    /** Adds to the world, in order. Each area of the app has its own parts: see the `world` folder. */
    fun with(parts: List<Part>) = apply {
        runBlocking {
            // Someone who used the app before. The very first start is a part of its own.
            database.settings().put(Setting(Started.name, "true"))
            database.settings().put(Setting(RatingChoices.Shown.name, RatingChoices.Show.Yes.name))
            parts.forEach { with(it) { add() } }
        }
    }

    /** What the app does on its own time ends with this world. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun close() {
        ApplicationProvider.getApplicationContext<TestDuet>().leave(this)
        // What was stopped may still ask the database something. Closed under it, that would fail a later test.
        val until = System.nanoTime() + LongestQuery.inWholeNanoseconds
        do {
            check(System.nanoTime() < until) { "The database is still asked something" }
            Thread.sleep(1)
            val before = queries.completedTaskCount
            // An answer comes to the main thread, which may ask the next thing.
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        } while (isAsked() || queries.completedTaskCount != before)
        database.close()
        queries.shutdown()
        server.close()
    }

    private fun isAsked() = queries.activeCount > 0 || queries.queue.isNotEmpty()

    fun interface Part {
        suspend fun World.add()
    }

    companion object {
        private const val NotFound = 404
        private const val QueriesAtOnce = 4
        private val LongestQuery = 10.seconds

        /** The world of the test that runs now. */
        lateinit var now: World
    }
}

/** Thursday 24 December 2026, five past nine in the evening, as in the drawings. It moves only when told to. */
class TestClock(private val zone: ZoneId = ZoneId.of("Europe/London")) : Clock() {
    var at: Instant = LocalDateTime.of(2026, 12, 24, 21, 5).atZone(zone).toInstant()

    override fun instant(): Instant = at

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = TestClock(zone).also { it.at = at }
}

/** The rest of the phone. It writes down what it was asked, and answers what the test said it would. */
@Suppress("TooManyFunctions") // One for each question of [Outside].
class TestPhone : Outside {
    val opened = CopyOnWriteArrayList<String>()
    val asked = CopyOnWriteArrayList<String>()

    /** Of Android's, that were asked for. */
    val permissions = CopyOnWriteArrayList<String>()
    var refused = false
    val saved = CopyOnWriteArrayList<Pair<String, ByteArray>>()
    val shared = CopyOnWriteArrayList<Pair<String, ByteArray>>()
    var folder: String? = null
    var file: PickedFile? = null

    override val online = MutableStateFlow(true)

    /** What happens in the browser once a page is open, such as signing in and coming back. */
    var inBrowser: (String) -> Unit = {}

    override fun open(address: String): Boolean {
        opened.add(address)
        inBrowser(address)
        return true
    }

    override fun free() = 48_000_000_000

    override suspend fun folder(): String? = folder.also { asked += "folder" }

    override suspend fun file(vararg types: String): PickedFile? = file.also { asked += "file" }

    override suspend fun save(name: String, type: String, bytes: ByteArray): Boolean {
        asked += "save"
        return saved.add(name to bytes)
    }

    override suspend fun share(name: String, type: String, bytes: ByteArray): Boolean {
        asked += "share"
        return shared.add(name to bytes)
    }

    override fun share(text: String) {
        asked += "share $text"
    }

    override fun translate(text: String) = asked.add("translate $text")

    override fun phoneSettings(action: String) = asked.add(action)

    override fun refused(permission: String) = refused

    override suspend fun allow(permission: String) = permissions.add(permission)
}

/** Robolectric has no key store. */
class TestSecrets : Secrets {
    val kept = ConcurrentHashMap<String, Map<String, String>>()

    /** On a phone they are in a file, so whoever needs them has them later than what the database knows. */
    override suspend fun of(source: String): Map<String, String> {
        delay(50.milliseconds)
        return kept[source].orEmpty()
    }

    override suspend fun keep(source: String, secrets: Map<String, String>) = kept.set(source, secrets)

    override suspend fun forget(source: String) {
        kept -= source
    }
}

/** BookDuet in a [World]. */
class TestDuet : DuetApplication(), Configuration.Provider {
    /** Robolectric doesn't start what a library adds to the manifest. */
    override val workManagerConfiguration = Configuration.Builder().build()

    private var world: World? = null
    private var built: TestGraph? = null

    /** A new world gets a new app. */
    override val graph: DuetGraph
        get() = built?.takeIf { world === World.now } ?: World.now.let {
            world = it
            createGraphFactory<TestGraph.Factory>()
                .with(it.database, it.http(), it.clock, it.secrets, version = "1.0", it.scope, it.pages)
                .also { graph -> built = graph }
        }

    override val holdsFirstFrame get() = false

    override val online get() = World.now.phone.online

    /**
     * Robolectric makes a mistake when two threads are the first to give its native code a buffer at the same time, and
     * the whole run ends. Here nobody else does yet.
     */
    override fun begin() = createBitmap(1, 1).copyPixelsToBuffer(ByteBuffer.allocate(Int.SIZE_BYTES))

    override fun outside(activity: ComponentActivity): Outside = World.now.phone

    /**
     * Lets the app of [world] end what it still does, before its database is closed. The app itself stays until the
     * next world: Android ends the player's service only a little later, and that must not make another one.
     */
    fun leave(world: World) {
        built?.takeIf { this.world === world }?.let { graph ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync { graph.listening.stop() }
        }
        runBlocking { world.scope.coroutineContext.job.cancelAndJoin() }
    }
}
