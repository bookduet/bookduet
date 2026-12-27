package org.bookduet.sources

import android.content.Context
import android.net.ConnectivityManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.store.Connected
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
class ReachTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, DuetDatabase::class.java).build()
    // Every name is this machine, so that a server can be anywhere.
    private val bare = OkHttpClient.Builder().dns { listOf(InetAddress.getByName("127.0.0.1")) }.build()
    private val reach = Reach(bare, database.connections(), NoSecrets, lazy { error("Nothing to sign") })
    private val server = MockWebServer()
    private val own = HeldCertificate.Builder().commonName("nas").addSubjectAlternativeName("nas").build()

    @After
    fun close() {
        server.close()
        database.close()
    }

    private fun secure(held: HeldCertificate = own, clients: HeldCertificate? = null) {
        val certificates = HandshakeCertificates.Builder().heldCertificate(held)
            .apply { clients?.let { addTrustedCertificate(it.certificate) } }.build()
        server.useHttps(certificates.sslSocketFactory())
        if (clients != null) server.requireClientAuth()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    private fun ask(address: HttpUrl, details: ConnectionDetails = ConnectionDetails()) = runBlocking {
        server.enqueue(MockResponse(body = "there"))
        reach.trying(address, details) { Web(reach.http, address).ask(address).text }
    }

    @Test
    fun `a certificate of one's own is refused, shown, and then trusted`() {
        secure()
        val address = server.url("/")
        val problem = assertThrows(SourceProblem.Untrusted::class.java) { ask(address) }
        assertThat(problem.certificate).isEqualTo(own.certificate)
        assertThat(problem.certificate.fingerprint).matches("([0-9A-F]{2}:){31}[0-9A-F]{2}")
        val trusted = ConnectionDetails(certificate = Certificates.text(problem.certificate))
        assertThat(ask(address, trusted)).isEqualTo("there")
        assertThrows(SourceProblem.Untrusted::class.java) { ask(address) }
        val other = Certificates.text(HeldCertificate.Builder().build().certificate)
        assertThrows(SourceProblem.Untrusted::class.java) { ask(address, ConnectionDetails(certificate = other)) }
    }

    @Test
    fun `an authority of one's own vouches for the server, but only under its name`() {
        val authority = HeldCertificate.Builder().certificateAuthority(0).build()
        secure(HeldCertificate.Builder().addSubjectAlternativeName("localhost").signedBy(authority).build())
        val trusted = ConnectionDetails(certificate = Certificates.text(authority.certificate))
        assertThat(ask(server.url("/").newBuilder().host("localhost").build(), trusted)).isEqualTo("there")
        assertThrows(SourceProblem.Untrusted::class.java) {
            ask(server.url("/").newBuilder().host("127.0.0.1").build(), trusted)
        }
    }

    @Test
    fun `a client certificate from a file is shown to the server`() {
        val reader = HeldCertificate.Builder().commonName("reader").build()
        secure(clients = reader)
        val file = ByteArrayOutputStream().also { out ->
            KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry("me", reader.keyPair.private, "word".toCharArray(), arrayOf(reader.certificate))
            }.store(out, "word".toCharArray())
        }.toByteArray()
        assertThat(Certificates.client(file, "other")).isNull()
        assertThat(Certificates.client("no file".toByteArray(), "word")).isNull()
        val details = ConnectionDetails(Certificates.text(own.certificate), Certificates.client(file, "word"))
        assertThat(ask(server.url("/"), details)).isEqualTo("there")
        assertThrows(
            SourceProblem.Unreachable::class.java
        ) { ask(server.url("/"), details.copy(clientCertificate = null)) }
    }

    /** Of a thread that Android doesn't let near the network, as that of the screens is. */
    private fun touchedBy(what: suspend (Reach) -> Unit): Set<String> {
        val threads = ConcurrentHashMap.newKeySet<String>()
        val watched = bare.newBuilder().socketFactory(Watched { threads += Thread.currentThread().name }).build()
        val reach = Reach(watched, database.connections(), NoSecrets, lazy { error("Nothing to sign") })
        val screens = Executors.newSingleThreadExecutor { Thread(it, "screens") }.asCoroutineDispatcher()
        screens.use { runBlocking(it) { what(reach) } }
        assertThat(threads).isNotEmpty()
        return threads.filter { it.startsWith("screens") }.toSet()
    }

    private fun touchedBy(answer: MockResponse, ask: suspend Web.() -> Unit): Set<String> {
        secure()
        server.enqueue(answer)
        val details = ConnectionDetails(certificate = Certificates.text(own.certificate))
        return touchedBy { reach ->
            reach.trying(server.url("/"), details) { Web(reach.http, server.url("/")).ask() }
            reach.changed()
        }
    }

    @Test
    fun `the thread of the screens never touches a connection`() =
        assertThat(touchedBy(MockResponse(body = "there")) { ask("GET", "a") }).isEmpty()

    @Test
    fun `nor when the server refuses with more to say than anybody reads`() {
        val refused = MockResponse(500, body = "much".repeat(100_000))
        assertThat(touchedBy(refused) { runCatching { bytes("a", "{}") } }).isEmpty()
    }

    @Test
    fun `what comes after a change is done, though the screen was left meanwhile`() = runBlocking {
        val left = Job()
        var goesOn = false
        withContext(Dispatchers.Default) {
            launch(left, CoroutineStart.UNDISPATCHED) {
                left.cancel()
                reach.changed()
                goesOn = true
            }.join()
        }
        assertThat(goesOn).isTrue()
    }

    /** Says when anything is read from its sockets or written to them, and when they are closed. */
    private class Watched(private val touched: () -> Unit) : SocketFactory() {
        private inner class Seen : Socket() {
            override fun close() {
                if (!isClosed) touched()
                super.close()
            }

            override fun getOutputStream(): OutputStream = object : FilterOutputStream(super.getOutputStream()) {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    touched()
                    out.write(b, off, len)
                }
            }
        }

        override fun createSocket(): Socket = Seen()
        override fun createSocket(host: String?, port: Int) = error("Not asked for")
        override fun createSocket(host: String?, port: Int, from: InetAddress?, its: Int) = error("Not asked for")
        override fun createSocket(host: InetAddress?, port: Int) = error("Not asked for")
        override fun createSocket(host: InetAddress?, port: Int, from: InetAddress?, its: Int) = error("Not asked for")
    }

    /** Says what it is at "/who", and [name] everywhere else. */
    private fun MockWebServer.says(name: String, who: String = "shelf") = apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse(body = if (request.url.encodedPath.endsWith("/who")) who else name)
        }
        start(InetAddress.getByName("127.0.0.1"), 0)
    }

    private fun MockWebServer.seen() = List(requestCount) { takeRequest() }

    /** A server at home, reached from anywhere at another address. */
    private inner class AtHome(who: String = "shelf", typed: (MockWebServer) -> String = { "${it.url("/")}" }) {
        private val shelf = Shelf(reach.http)
        val home = server.says("home", who)
        val away = MockWebServer().says("away")
        val address = away.url("/books").newBuilder().host("books.example").build()
        val details = ConnectionDetails(headers = mapOf("X-Access" to "secret"), atHome = typed(home))

        fun ask(path: String = "a") = runBlocking {
            reach.trying(address, details, shelf) {
                Web(reach.http, address, KeyLogin.bearer("secret")).ask("GET", path).text
            }
        }
    }

    @Test
    fun `at home the other address is used while it answers`() = with(AtHome()) {
        assertThat(ask()).isEqualTo("home")
        assertThat(home.seen().last().url.encodedPath).isEqualTo("/a")
        home.close()
        assertThat(ask()).isEqualTo("away")
        away.close()
    }

    @Test
    fun `whoever else has the address at home sees no login`() = with(AtHome(who = "a printer")) {
        assertThat(ask()).isEqualTo("away")
        home.seen().forEach { assertThat(it.headers.names()).containsNoneOf("Authorization", "X-Access") }
        assertThat(away.seen().last().headers["Authorization"]).isEqualTo("Bearer secret")
    }

    @Test
    fun `on another network, or after a minute, the server at home has to show itself again`() = with(AtHome()) {
        val networks = context.getSystemService(ConnectivityManager::class.java)
        reach.follow(networks)
        assertThat(ask()).isEqualTo("home")
        val answers = home.dispatcher
        home.dispatcher = NotThere
        shadowOf(networks).networkCallbacks.forEach { it.onAvailable(networks.activeNetwork!!) }
        assertThat(ask()).isEqualTo("away")
        home.dispatcher = answers
        assertThat(ask()).isEqualTo("away")
        ShadowSystemClock.advanceBy(Duration.ofMinutes(2))
        assertThat(ask()).isEqualTo("home")
    }

    @Test
    fun `an address at home may be typed without a scheme`() = with(AtHome { "127.0.0.1:${it.port}" }) {
        assertThat(ask()).isEqualTo("home")
    }

    @Test
    fun `a screen that is left while it loads doesn't turn the home address off`() = with(AtHome()) {
        assertThat(ask()).isEqualTo("home")
        val answers = home.dispatcher
        val asked = CountDownLatch(1)
        home.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked.countDown()
                return MockResponse.Builder().headersDelay(1, TimeUnit.SECONDS).build()
            }
        }
        runBlocking {
            val screen = async(Dispatchers.IO) { runCatching { ask("slow") } }
            withContext(Dispatchers.IO) { asked.await() }
            reach.http.dispatcher.cancelAll()
            assertThat(screen.await().isFailure).isTrue()
        }
        home.dispatcher = answers
        assertThat(ask()).isEqualTo("home")
    }

    @Test
    fun `without encryption nothing secret is sent before the reader agrees`() {
        server.says("x")
        val details = ConnectionDetails(headers = mapOf("X-Access" to "secret"))
        assertThrows(SourceProblem.NotEncrypted::class.java) {
            runBlocking { reach.find("books.example:${server.port}", details) }
        }
        assertThat(server.seen().mapNotNull { it.headers["X-Access"] }).isEmpty()
    }

    @Test
    fun `without a scheme it finds a server that isn't encrypted at home`() = runBlocking<Unit> {
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        repeat(2) { server.enqueue(MockResponse()) }
        assertThat(reach.find("127.0.0.1:${server.port}/x/", ConnectionDetails()).toString())
            .isEqualTo("http://127.0.0.1:${server.port}/x")
    }

    private object NotThere : Dispatcher() {
        override fun dispatch(request: RecordedRequest) = MockResponse(404)
    }

    /** A kind of server that says what it is. */
    private class Shelf(private val http: OkHttpClient) : SourceKind {
        override val id = "shelf"
        override val shown = SourceKind.Shown(0, 0, 0)
        override val signIn = null
        override suspend fun connect(answers: SourceKind.Answers) = error("Never")
        override fun open(connected: Connected, secrets: Map<String, String>) = error("Never")
        override suspend fun isAt(address: String) = Web(http, address.toHttpUrl()).ask("GET", "who").text == "shelf"
    }

    private object NoSecrets : Secrets {
        override suspend fun of(source: String) = emptyMap<String, String>()
        override suspend fun keep(source: String, secrets: Map<String, String>) = Unit
        override suspend fun forget(source: String) = Unit
    }
}
