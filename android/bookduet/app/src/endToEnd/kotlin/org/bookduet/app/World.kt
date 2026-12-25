package org.bookduet.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.navigation3.runtime.EntryProviderScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.bookduet.app.world.Paper
import org.bookduet.app.world.PaperPage
import org.bookduet.nav.Go
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.screen.reader.page.Pages
import org.bookduet.screen.reader.page.WebPages
import org.bookduet.sources.Secrets
import org.bookduet.store.DuetDatabase

/**
 * Everything outside the app, as one test wants it: what is in the phone's database, what servers answer, what time it
 * is and what the reader picks in Android's own screens. The app itself is the real one, whole.
 */
class World(
    val database: DuetDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
) {
    val clock = TestClock()
    val phone = TestPhone()
    val secrets = TestSecrets()

    /** What the network answers, by the start of the path; the first that knows an answer gives it. */
    val network = CopyOnWriteArrayList<(RecordedRequest) -> MockResponse?>()
    var offline = false

    val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                network.takeUnless { offline }?.firstNotNullOfOrNull { it(request) } ?: MockResponse(code = NotFound)
        }
        start()
    }

    /** Every address is this world's [server]. The path says what is asked. */
    fun http(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val asked = chain.request()
        val here = asked.url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        if (offline) throw IOException("offline")
        chain.proceed(asked.newBuilder().url(here).build()).newBuilder().request(asked).build()
    }.build()

    /** What draws a book: the real page on a phone, and [PaperPage] where there is none. */
    var pages: Pages = if (Checks.OnPhone) WebPages else Pages { context, _ -> PaperPage(context, paper) }

    /** What the book says that [PaperPage] shows. */
    var paper = Paper()

    /** Leads anywhere, for a way that starts in another area. */
    var go: Go? = null

    /** Adds to the world, in order. Each area of the app has its own parts: see the `world` folder. */
    fun with(parts: List<Part>) = apply { runBlocking { parts.forEach { with(it) { add() } } } }

    fun close() {
        database.close()
        server.close()
    }

    fun interface Part {
        suspend fun World.add()
    }

    companion object {
        private const val NotFound = 404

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
class TestPhone : Outside {
    val opened = CopyOnWriteArrayList<String>()
    val asked = CopyOnWriteArrayList<String>()
    val saved = CopyOnWriteArrayList<Pair<String, ByteArray>>()
    var folder: String? = null
    var file: PickedFile? = null

    override fun open(address: String) = opened.add(address)

    override suspend fun folder(): String? = folder.also { asked += "folder" }

    override suspend fun file(vararg types: String): PickedFile? = file.also { asked += "file" }

    override suspend fun save(name: String, type: String, bytes: ByteArray): Boolean {
        asked += "save"
        return saved.add(name to bytes)
    }

    override fun share(text: String) {
        asked += "share $text"
    }

    override fun translate(text: String) = asked.add("translate $text")

    override fun phoneSettings(action: String) = asked.add(action)

    override suspend fun allow(permission: String) = true
}

/** Robolectric has no key store. */
class TestSecrets : Secrets {
    val kept = ConcurrentHashMap<String, Map<String, String>>()

    override suspend fun of(source: String) = kept[source].orEmpty()

    override suspend fun keep(source: String, secrets: Map<String, String>) = kept.set(source, secrets)

    override suspend fun forget(source: String) {
        kept -= source
    }
}

/** BookDuet in a [World]. */
class TestDuet : DuetApplication() {
    private var world: World? = null
    private var built: DuetGraph? = null

    /** A new world gets a new app. */
    override val graph: DuetGraph
        get() = built?.takeIf { world === World.now } ?: World.now.let {
            world = it
            val graph = graphWith(it.database, it.http(), it.clock, it.secrets, version = "1.0", pages = it.pages)
            Opened(graph, it).also { opened -> built = opened }
        }

    /** The real app, that also lets [World.go] in. */
    private class Opened(graph: DuetGraph, world: World) : DuetGraph by graph {
        override val screens: Set<Screens> = graph.screens + object : Screens {
            override fun EntryProviderScope<To>.screens(go: Go) {
                world.go = go
            }
        }
    }

    override fun outside(activity: ComponentActivity): Outside = World.now.phone
}
