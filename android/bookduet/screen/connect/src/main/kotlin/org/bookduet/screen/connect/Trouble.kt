package org.bookduet.screen.connect

import androidx.annotation.StringRes

/** How the last check of a source went wrong, from what the database remembers of it. */
internal enum class Trouble(@param:StringRes val text: Int, private val said: String?) {
    NoAnswer(R.string.problem_no_answer, "no answer"),
    Login(R.string.problem_login, "wrong login"),
    Certificate(R.string.problem_certificate, "certificate not trusted"),
    Other(R.string.problem_other, null);

    companion object {
        fun of(problem: String?): Trouble? = problem?.let { said -> entries.find { it.said == said } ?: Other }
    }
}
