package org.bookduet.sources

import android.annotation.SuppressLint
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.io.encoding.Base64

/** The server showed [certificate], which neither the phone nor the reader trusts. */
class UntrustedServer(val certificate: X509Certificate, cause: Throwable) : IOException("not trusted", cause)

/** What identifies a certificate, as every program that shows one writes it. */
val X509Certificate.fingerprint: String
    get() = MessageDigest.getInstance("SHA-256").digest(encoded).joinToString(":") { "%02X".format(it) }

/** Certificates as text, as they are kept with a source's secrets. */
object Certificates {
    /** From a file: PEM or DER. Null when it is neither. */
    fun read(bytes: ByteArray): X509Certificate? = try {
        CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as? X509Certificate
    } catch (_: CertificateException) {
        null
    }

    fun text(certificate: X509Certificate): String = Base64.encode(certificate.encoded)

    internal fun of(text: String): X509Certificate? = read(Base64.decode(text))

    /** The reader's own certificate, from a .p12 file with its [password], as text. Null when it doesn't open. */
    fun client(bytes: ByteArray, password: String): String? = try {
        val store = KeyStore.getInstance("PKCS12").apply { load(bytes.inputStream(), password.toCharArray()) }
        val name = store.aliases().asSequence().first(store::isKeyEntry)
        val kept = KeyStore.getInstance("PKCS12").apply { load(null, null) }
        kept.setKeyEntry(name, store.getKey(name, password.toCharArray()), Lock, store.getCertificateChain(name))
        Base64.encode(ByteArrayOutputStream().also { kept.store(it, Lock) }.toByteArray())
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: NoSuchElementException) {
        null
    }

    internal fun keysOf(client: String) = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
        init(KeyStore.getInstance("PKCS12").apply { load(Base64.decode(client).inputStream(), Lock) }, Lock)
    }.keyManagers

    /** Not a secret: the whole is encrypted with the source's other secrets. */
    private val Lock = "bookduet".toCharArray()
}

/**
 * Whom to trust: the phone's own list, and for a server of the reader's what they said of it. [detailsAt] knows them by
 * host and port.
 */
internal class Trust(
    private val byName: HostnameVerifier,
    private val detailsAt: (String, Int) -> SourceKind.ConnectionDetails?
) : SSLSocketFactory(),
    HostnameVerifier {
    val phone: X509TrustManager = trusting(null)
    private val usual = factory(phone, null)
    private val refused = ConcurrentHashMap<String, X509Certificate>()

    /** The certificate that the server showed when it was last refused. */
    fun refusedBy(host: String, port: Int): X509Certificate? = refused.remove("$host:$port")

    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        val details = detailsAt(host, port)
        val trust = ServerTrust(phone, details?.certificate?.let(Certificates::of)) { refused["$host:$port"] = it }
        return factory(trust, details?.clientCertificate).createSocket(socket, host, port, autoClose)
    }

    override fun verify(host: String, session: SSLSession): Boolean {
        val shown = session.peerCertificates.firstOrNull() as? X509Certificate
        val port = session.peerPort
        val right = byName.verify(host, session) ||
            shown != null && shown == detailsAt(host, port)?.certificate?.let(Certificates::of)
        if (!right && shown != null) refused["$host:$port"] = shown
        return right
    }

    override fun getDefaultCipherSuites(): Array<String> = usual.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = usual.supportedCipherSuites

    override fun createSocket(host: String, port: Int): Socket = usual.createSocket(host, port)

    override fun createSocket(host: String, port: Int, from: InetAddress, fromPort: Int): Socket =
        usual.createSocket(host, port, from, fromPort)

    override fun createSocket(host: InetAddress, port: Int): Socket = usual.createSocket(host, port)

    override fun createSocket(host: InetAddress, port: Int, from: InetAddress, fromPort: Int): Socket =
        usual.createSocket(host, port, from, fromPort)
}

/** Trusts what the phone trusts, [own] itself, and what [own] vouches for when the reader runs their own authority. */
@SuppressLint("CustomX509TrustManager") // Stricter than none: anything else is refused, and the reader sees it.
private class ServerTrust(
    private val phone: X509TrustManager,
    private val own: X509Certificate?,
    private val onRefused: (X509Certificate) -> Unit
) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        if (chain.first() == own) return
        try {
            phone.checkServerTrusted(chain, authType)
        } catch (problem: CertificateException) {
            val vouched = own != null && runCatching { trusting(own).checkServerTrusted(chain, authType) }.isSuccess
            if (vouched) return
            onRefused(chain.first())
            throw problem
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        phone.checkClientTrusted(chain, authType)

    override fun getAcceptedIssuers(): Array<X509Certificate> = phone.acceptedIssuers
}

/** Trusts what [own] vouches for, or without it what the phone does. */
private fun trusting(own: X509Certificate?): X509TrustManager {
    val store = own?.let {
        KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("own", it)
        }
    }
    return TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()
}

private fun factory(trust: X509TrustManager, client: String?): SSLSocketFactory =
    SSLContext.getInstance("TLS").apply { init(client?.let(Certificates::keysOf), arrayOf(trust), null) }.socketFactory
