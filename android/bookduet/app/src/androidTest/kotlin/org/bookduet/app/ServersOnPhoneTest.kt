package org.bookduet.app

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.bookduet.sources.Certificates
import org.bookduet.sources.Reach
import org.bookduet.sources.Secrets
import org.bookduet.sources.SourceKind.ConnectionDetails
import org.bookduet.sources.Web
import org.bookduet.store.DuetDatabase
import org.junit.After
import org.junit.Test

/** Asks a server with encryption, as the screens do. Only a real Android ends an app for how it does that. */
class ServersOnPhoneTest {
    private val database =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DuetDatabase::class.java).build()
    private val server = MockWebServer()

    @After
    fun close() {
        server.close()
        database.close()
    }

    @Test
    fun `a screen signs in to a server with encryption`() {
        val own = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(own).build().sslSocketFactory())
        server.start(InetAddress.getByName("localhost"), 0)
        server.enqueue(MockResponse(body = "there"))
        val reach = Reach(OkHttpClient(), database.connections(), NoSecrets, lazy { error("Nothing to sign") })
        val address = server.url("/").newBuilder().host("localhost").build()
        val details = ConnectionDetails(certificate = Certificates.text(own.certificate))
        val said = runBlocking {
            withContext(Dispatchers.Main) {
                reach.trying(address, details) { Web(reach.http, address).ask(address).text }.also { reach.changed() }
            }
        }
        assertThat(said).isEqualTo("there")
    }

    private object NoSecrets : Secrets {
        override suspend fun of(source: String) = emptyMap<String, String>()
        override suspend fun keep(source: String, secrets: Map<String, String>) = Unit
        override suspend fun forget(source: String) = Unit
    }
}
