package org.bookduet.source.wikisource

import org.bookduet.sources.Genre

/** How to ask a site for the genres it has a category of, as they were in December 2026. */
internal val Site.categories: Map<Genre, String> get() = when (this) {
    Site.Russian -> InRussian
    Site.English -> InEnglish
}

private val InRussian = mapOf(
    Genre.ScienceFiction to "Фантастика",
    Genre.Children to "Сказки",
    Genre.Poetry to "Поэзия",
    Genre.Adventure to "Приключенческая литература",
    Genre.Biography to "Биографии",
    Genre.ShortStories to "Рассказы"
).mapValues { "incategory:\"${it.value}\"" }

/** Here a category has others in it, and most books are only in those. */
private val InEnglish = mapOf(
    Genre.Historical to "Historical fiction",
    Genre.ScienceFiction to "Science fiction",
    Genre.Fantasy to "Fantasy",
    Genre.Crime to "Detective fiction",
    Genre.Romance to "Romance novels",
    Genre.Children to "Children's literature",
    Genre.Poetry to "Poetry",
    Genre.Plays to "Plays",
    Genre.Adventure to "Adventure novels"
).mapValues { "deepcat:\"${it.value}\"" }
