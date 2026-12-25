package org.bookduet.history.hardcover

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.bookduet.sources.FreeLibrary
import org.bookduet.sources.SourceProblem

private const val Address = "https://api.hardcover.app/v1/graphql"
private const val Unauthorized = 401
private const val Forbidden = 403
private const val TooMany = 429
private const val MostWaitSeconds = 60L
private const val SecondMillis = 1_000L

/** One question at a time to Hardcover, with the reader's key. */
internal class HardcoverApi(private val http: OkHttpClient) {
    val json = Json { ignoreUnknownKeys = true }

    suspend inline fun <reified T> ask(token: String, question: String, variables: JsonObject): T {
        val answer = patiently(token, question, variables)
        return try {
            json.decodeFromString<Answer<T>>(answer).data
        } catch (problem: SerializationException) {
            throw SourceProblem.Broken("Hardcover answered something else", problem)
        } ?: throw SourceProblem.Broken("Hardcover didn't understand the question")
    }

    /** Once more after a pause when the last minute had too many questions. */
    suspend fun patiently(token: String, question: String, variables: JsonObject): String = try {
        once(token, question, variables)
    } catch (busy: Busy) {
        delay(busy.seconds.coerceIn(1, MostWaitSeconds) * SecondMillis)
        try {
            once(token, question, variables)
        } catch (still: Busy) {
            throw SourceProblem.Broken("Hardcover is busy", still)
        }
    }

    @Serializable
    class Answer<T>(val data: T? = null)

    class Busy(val seconds: Long) : Exception()

    suspend fun once(token: String, question: String, variables: JsonObject): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(request(token, question, variables)).execute().use { answer ->
                when (answer.code) {
                    Unauthorized, Forbidden -> throw SourceProblem.WrongLogin()
                    TooMany -> throw Busy(answer.header("Retry-After")?.toLongOrNull() ?: MostWaitSeconds)
                    else -> answer.body.string()
                }
            }
        } catch (problem: IOException) {
            throw SourceProblem.Unreachable("hardcover.app", null, problem)
        }
    }

    private fun request(token: String, question: String, variables: JsonObject): Request {
        val body = buildJsonObject {
            put("query", question)
            put("variables", variables)
        }
        return Request.Builder().url(Address).header("Authorization", "Bearer $token")
            .header("User-Agent", FreeLibrary.AppName)
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }
}
