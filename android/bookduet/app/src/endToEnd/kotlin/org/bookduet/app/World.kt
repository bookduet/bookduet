package org.bookduet.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import dev.zacsweers.metro.createGraphFactory
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.bookduet.nav.Outside
import org.bookduet.nav.PickedFile
import org.bookduet.sources.Secrets
import org.bookduet.sources.Source
import org.bookduet.store.DuetDatabase

/**
 * Everything outside the app, as one test wants it: what is in the phone's database, what servers answer, what time it
 * is and what the reader picks in Android's own screens. The app itself is the real one, whole.
 */
class World {
    val database: DuetDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    val clock = TestClock()
    val phone = TestPhone()
    val secrets = TestSecrets()

    /** Sources that answer in place of what their kind would open, by the number of the connection. */
    val sources = ConcurrentHashMap<String, Source>()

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

    /** Adds to the world, in order. Each area of the app has its own parts: see the `world` folder. */
    fun with(parts: List<Part>) = apply { runBlocking { parts.forEach { with(it) { add() } } } }

    fun close() {
        ApplicationProvider.getApplicationContext<TestDuet>().leave(this)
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
    private var built: TestGraph? = null

    /** A new world gets a new app. */
    override val graph: DuetGraph
        get() = built?.takeIf { world === World.now } ?: World.now.let {
            world = it
            createGraphFactory<TestGraph.Factory>()
                .with(
                    it.database,
                    OkHttpClient(),
                    it.clock,
                    it.secrets,
                    version = "1.0"
                ).also { graph -> built = graph }
        }

    override fun outside(activity: ComponentActivity): Outside = World.now.phone

    /** Lets the app of [world] end what it still does, before its database is closed. */
    fun leave(world: World) {
        val graph = built?.takeIf { this.world === world } ?: return
        InstrumentationRegistry.getInstrumentation().runOnMainSync { graph.listening.stop() }
        runBlocking { graph.scope.coroutineContext.job.cancelAndJoin() }
        built = null
    }
}
