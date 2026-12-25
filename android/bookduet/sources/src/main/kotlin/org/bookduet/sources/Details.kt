package org.bookduet.sources

import kotlinx.serialization.json.Json
import org.bookduet.sources.SourceKind.ConnectionDetails

/** The details of a connection among a source's secrets: a header may be a key, and an address at home is private. */
internal fun ConnectionDetails.asSecrets(): Map<String, String> = listOfNotNull(
    certificate?.let { Certificate to it },
    clientCertificate?.let { Client to it },
    headers.takeIf { it.isNotEmpty() }?.let { Headers to Json.encodeToString(it) },
    atHome?.let { AtHome to it }
).toMap()

fun detailsOf(secrets: Map<String, String>) = ConnectionDetails(
    secrets[Certificate],
    secrets[Client],
    secrets[Headers]?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty(),
    secrets[AtHome]
)

private const val Certificate = "details.certificate"
private const val Client = "details.client"
private const val Headers = "details.headers"
private const val AtHome = "details.home"
