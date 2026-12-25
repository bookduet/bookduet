package org.bookduet.screen.connect

import org.bookduet.sources.Source
import org.bookduet.sources.SourceKind
import org.bookduet.sources.SourceKind.Way
import org.bookduet.store.Connected
import org.bookduet.ui.R as UiR

/** A kind of server that is only a form. */
internal class FormKind(
    override val id: String,
    name: Int,
    place: Int = 0,
    group: SourceKind.Group = SourceKind.Group.Server,
    ways: List<Way> = listOf(Way.Password),
    together: String? = null,
    example: String = "books.home:8080",
    askName: Boolean = false
) : SourceKind {
    override val shown = SourceKind.Shown(name, R.string.shops_and_free_text, UiR.drawable.ic_library, group, place)
    override val signIn = SourceKind.SignIn(
        ways,
        R.string.at_home_address,
        example,
        askName,
        user = R.string.name,
        optional = false,
        action = R.string.save,
        together = together
    )

    override suspend fun connect(answers: SourceKind.Answers) = error("Only a form")

    override fun open(connected: Connected, secrets: Map<String, String>): Source = error("Only a form")
}
