@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import java.net.URLDecoder
import kotlinx.coroutines.flow.first
import mockwebserver3.MockResponse
import org.bookduet.app.World
import org.bookduet.ratings.RatingChoices
import org.bookduet.store.Setting

/** The two sites a phone may ask, with what their readers think of three of the books. */
val RatingSites = World.Part {
    network.add(0) { request ->
        val asked = URLDecoder.decode(request.target, "UTF-8")
        when {
            asked.startsWith("/search.json?q=Жизнь Пи") -> """{"docs":[{"key":"/works/OL1W","title":"Жизнь Пи",
                "author_name":["Янн Мартел"],"ratings_average":4.4,"ratings_count":240}]}"""
            asked.startsWith("/search.json?q=Alice in Wonderland") -> """{"docs":[{"key":"/works/OL2W",
                "title":"Alice in Wonderland","author_name":["Lewis Carroll"],"ratings_average":4.1,
                "ratings_count":2000}]}"""
            asked.startsWith("/search.json") -> """{"docs":[]}"""
            asked.startsWith("/search-works?q=Белая гвардия") -> """[{"work_id":2,"rusname":"Белая гвардия",
                "all_autor_rusname":"Михаил Булгаков","name_eng":"novel","midmark_by_weight":8.6,"markcount":4100}]"""
            asked.startsWith("/search-works") -> "[]"
            else -> null
        }?.also { asksForRatings += asked }?.let { MockResponse(body = it) }
    }
}

/** The server that has books is a Calibre one, which knows no ratings. */
val NoServerOfOurs = World.Part {
    val connections = database.connections()
    connections.all().first().filter { it.id == HomeServer.Id }.forEach { connections.put(it.copy(kind = "calibre")) }
}

/** The reader hasn't been asked yet, so that no book has a rating. */
val NotAskedYet = World.Part {
    database.settings().put(Setting(RatingChoices.Shown.name, RatingChoices.Show.Undecided.name))
    database.books().forgetScores()
}
