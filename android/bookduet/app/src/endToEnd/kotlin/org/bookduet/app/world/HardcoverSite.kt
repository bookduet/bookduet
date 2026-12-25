package org.bookduet.app.world

import mockwebserver3.MockResponse
import org.bookduet.app.World

private const val Code = """{"device_code":"device","user_code":"KXPD-42",""" +
    """"verification_uri":"https://hardcover.app/link","verification_uri_complete":""" +
    """"https://hardcover.app/link?user_code=KXPD-42","expires_in":900,"interval":1}"""
private const val Tokens = """{"access_token":"hc_at_1","refresh_token":"hc_rt_1","expires_in":604800}"""
private const val Shelf =
    """{"data":{"me":[{"user_books":[{"status_id":3,"rating":4.5,"last_read_date":"2025-05-03",""" +
        """"book":{"title":"Жизнь Пи","cached_contributors":[{"author":{"name":"Янн Мартел"}}]}}]}]}}"""

/** Hardcover, where the reader lets the app in as soon as its page is open in the browser. */
val HardcoverSite = World.Part {
    var letIn = false
    phone.inBrowser = { page -> if (page.startsWith("https://hardcover.app/link")) letIn = true }
    answer("POST /oauth2/device", Code)
    network.add(0) { request ->
        if (request.target != "/oauth2/token") null
        else if (letIn) MockResponse(body = Tokens)
        else MockResponse(code = 400, body = """{"error":"authorization_pending"}""")
    }
    answer("POST /v1/graphql", Shelf)
}
