package org.bookduet.app

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.intercept.Interceptor
import coil3.network.CacheStrategy
import coil3.network.CacheStrategy.ReadResult
import coil3.network.NetworkHeaders
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.network.httpHeaders
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageResult
import coil3.request.Options
import coil3.request.crossfade
import okhttp3.Call
import okhttp3.Headers
import org.bookduet.sources.Opened
import org.bookduet.sources.SourceProblem
import org.bookduet.sources.Sources
import org.bookduet.sources.cover

/** Loads every cover: files of the phone, and pictures of servers, with the login of the source they belong to. */
internal fun coverLoader(context: PlatformContext, http: Call.Factory, sources: () -> Sources): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(WithLogin(sources))
            add(OkHttpNetworkFetcherFactory(callFactory = { http }, cacheStrategy = { NoFailures }))
        }
        .crossfade(true)
        .build()

/** Coil keeps every answer, also that of a server which wanted a login first: such a cover would never be seen. */
private object NoFailures : CacheStrategy by CacheStrategy.DEFAULT {
    private const val Failure = 400

    override suspend fun read(cacheResponse: NetworkResponse, networkRequest: NetworkRequest, options: Options) =
        if (cacheResponse.code >= Failure) ReadResult(networkRequest)
        else CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)
}

private class WithLogin(private val sources: () -> Sources) : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val address = (chain.request.data as? String)?.takeIf { it.startsWith("http") } ?: return chain.proceed()
        val opened = try {
            sources().cover(address)
        } catch (_: SourceProblem) {
            null
        }
        val request = chain.request.newBuilder()
        when (opened) {
            is Opened.There -> request.data(opened.address.toString()).httpHeaders(opened.headers.toNetworkHeaders())
            is Opened.Here -> request.data(opened.address)
            is Opened.Parts, null -> return chain.proceed()
        }
        return chain.withRequest(request.build()).proceed()
    }

    private fun Headers.toNetworkHeaders() =
        NetworkHeaders.Builder().apply { this@toNetworkHeaders.forEach { (name, value) -> add(name, value) } }.build()
}
