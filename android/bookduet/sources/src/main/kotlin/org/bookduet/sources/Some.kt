package org.bookduet.sources

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Some of what a server has, and how much there is [inAll]. */
class Some<T>(val items: List<T>, val inAll: Int)

/** Everything a server gives page by page. [ask] gets the number of the page, from 0. */
fun <T> pages(ask: suspend (Int) -> Some<T>): Flow<List<T>> = flow {
    var had = 0
    var page = 0
    do {
        val some = ask(page++)
        emit(some.items)
        had += some.items.size
    } while (some.items.isNotEmpty() && had < some.inAll)
}
