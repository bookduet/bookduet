package org.bookduet.screen.book

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.bookduet.nav.To
import org.bookduet.server.Sites.Reply
import org.bookduet.server.Sites.Site
import org.bookduet.ui.ActionRow
import org.bookduet.ui.GoRow
import org.bookduet.ui.Heading
import org.bookduet.ui.LinkText
import org.bookduet.ui.Note
import org.bookduet.ui.PlainRow
import org.bookduet.ui.R as UiR
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText
import org.bookduet.ui.dayText
import org.bookduet.ui.numberText

/** What each site said, and who else may know the book. */
internal fun LazyListScope.whyUnrated(why: WhyUnrated, taps: ScoresTaps) {
    val sites = why.sites ?: return item { ServerSilent(taps.onAgain) }
    val (asked, others) = sites.partition { it.reply != Reply.Off && it.reply != Reply.SignIn }
    item {
        Column(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
            Text(
                stringResource(R.string.no_ratings_yet),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall
            )
            SoftText(whenAsked(asked, why, taps.ways.today))
        }
    }
    if (!why.isFindable) return
    if (asked.isNotEmpty()) item { Heading(stringResource(R.string.what_they_said)) }
    asked.forEach { site -> item(key = site.id) { PlainRow(site.name, text = stringResource(site.reply.text)) } }
    if (others.isNotEmpty() || why.byPhone) item { Heading(stringResource(R.string.may_know_it)) }
    others.forEach { site -> item(key = site.id) { MayKnow(site, why.accounts[site.id], taps.go) } }
    if (why.byPhone) item {
        GoRow(
            stringResource(R.string.only_server_sites),
            { taps.go(To.WhatServerAdds) },
            text = stringResource(R.string.only_server_can),
            icon = UiR.drawable.ic_lock
        )
    }
}

/** "Your server asked 2 sites today." */
@Composable
private fun whenAsked(asked: List<Site>, why: WhyUnrated, today: LocalDate): String {
    val answered = asked.filter { it.at != null }
    val last = answered.maxOfOrNull { it.at ?: 0 }?.let { Instant.ofEpochMilli(it) }
    return when {
        !why.isFindable -> stringResource(R.string.no_author_to_ask)
        last == null -> stringResource(R.string.nobody_asked_yet)
        else -> {
            val day = last.atZone(ZoneId.systemDefault()).toLocalDate()
            val isToday = day == today
            val on = stringResource(if (isToday) R.string.today else R.string.on_day, dayText(day, today))
            val who = if (why.byPhone) R.plurals.phone_asked else R.plurals.server_asked
            pluralStringResource(who, answered.size, numberText(answered.size), on)
        }
    }
}

private val Reply.text
    get() = when (this) {
        Reply.Rated -> R.string.site_rated
        Reply.Unrated -> R.string.site_unrated
        Reply.Missing -> R.string.site_missing
        Reply.Silent -> R.string.site_silent
        Reply.NotYet, Reply.Off, Reply.SignIn -> R.string.site_not_asked
    }

/** [canSignIn] is null for a site without a page of its own to sign in on. */
@Composable
private fun MayKnow(site: Site, canSignIn: Boolean?, go: (To) -> Unit) = when {
    site.reply == Reply.Off -> Ask(site.name, R.string.off_until_chosen, R.string.turn_on) { go(To.RatingSources) }
    canSignIn == null -> Ask(site.name, R.string.needs_key, R.string.turn_on) { go(To.RatingSources) }
    canSignIn -> Ask(site.name, R.string.free_account, R.string.sign_in) { go(To.Hardcover) }
    else -> PlainRow(site.name, text = stringResource(R.string.cant_sign_in_yet), enabled = false)
}

@Composable
private fun Ask(name: String, why: Int, answer: Int, onClick: () -> Unit) =
    ActionRow(name, onClick, text = stringResource(why)) { LinkText(stringResource(answer), onClick) }

@Composable
internal fun AskAgain(isAsking: Boolean, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    if (isAsking) Note(stringResource(R.string.asking_again), Modifier.align(Alignment.CenterHorizontally))
    else LinkText(stringResource(R.string.ask_again), onClick, Modifier.align(Alignment.CenterHorizontally))
}
