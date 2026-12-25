package org.bookduet.app.world

import okhttp3.OkHttpClient
import org.bookduet.app.World

/** Sends what the app asks of any real site to the test's own server, with the site's name in the header "Site". */
fun World.internet(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
    val asked = chain.request()
    val here = server.url("/")
    if (asked.url.host == here.host) {
        chain.proceed(asked)
    } else {
        val address = asked.url.newBuilder().scheme(here.scheme).host(here.host).port(here.port).build()
        chain.proceed(asked.newBuilder().url(address).header("Site", asked.url.host).build())
    }
}.build()
