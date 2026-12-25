package org.bookduet.sources

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.security.KeyStore
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReachTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        DuetDatabase::class.java
    ).build()
    private val reach = Reach(OkHttpClient(), database.connections(), NoSecrets, lazy { error("Nothing to sign") })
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
        reach.changed()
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

    @Test
    fun `at home the other address is used while it answers`() {
        server.start()
        val away = MockWebServer().apply { start() }
        val address = away.url("/books")
        val details = ConnectionDetails(atHome = server.url("/").toString())
        assertThat(ask(address, details)).isEqualTo("there")
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/")
        server.close()
        away.enqueue(MockResponse(body = "away"))
        assertThat(ask(address, details)).isEqualTo("away")
        away.close()
    }

    @Test
    fun `without a scheme it finds a server that isn't encrypted at home`() = runBlocking<Unit> {
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        repeat(2) { server.enqueue(MockResponse()) }
        assertThat(reach.find("127.0.0.1:${server.port}/x/", ConnectionDetails()).toString())
            .isEqualTo("http://127.0.0.1:${server.port}/x")
    }

    private object NoSecrets : Secrets {
        override suspend fun of(source: String) = emptyMap<String, String>()
        override suspend fun keep(source: String, secrets: Map<String, String>) = Unit
        override suspend fun forget(source: String) = Unit
    }
}
