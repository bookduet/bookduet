package org.bookduet.screen.taste

import java.lang.reflect.Proxy
import org.bookduet.server.Advice

/** For what a test never asks. */
internal val AsksNothing = Proxy.newProxyInstance(
    Advice::class.java.classLoader,
    arrayOf(Advice::class.java)
) { _, asked, _ ->
    error("${asked.name} isn't expected")
} as Advice
