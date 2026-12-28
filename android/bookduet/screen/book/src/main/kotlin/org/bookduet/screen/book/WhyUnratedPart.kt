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
    asked.forEach { site -> item(key = site.id) { PlainRow(site.name, text = site.said(taps.ways.today)) } }
    if (others.isNotEmpty() || why.byPhone) item { Heading(stringResource(R.string.may_know_it)) }
    others.forEach { site -> item(key = site.id) { MayKnow(site, why, taps.go) } }
    if (why.byPhone) item {
        GoRow(
            stringResource(R.string.only_server_sites),
            { taps.go(To.WhatServerAdds) },
            text = stringResource(R.string.only_server_can),
            icon = UiR.drawable.ic_lock
        )
    }
}

private val Site.day get() = at?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }

/** "Your server asked 2 sites today." Of those that answered before it says so itself. */
@Composable
private fun whenAsked(asked: List<Site>, why: WhyUnrated, today: LocalDate): String {
    val days = asked.mapNotNull { it.day }
    val last = days.maxOrNull()
    return when {
        !why.isFindable -> stringResource(R.string.no_author_to_ask)
        last == null -> stringResource(R.string.nobody_asked_yet)
        else -> {
            val on = if (last == today) stringResource(R.string.today)
            else stringResource(R.string.on_day, dayText(last, today))
            val count = days.count { it == last }
            val who = if (why.byPhone) R.plurals.phone_asked else R.plurals.server_asked
            pluralStringResource(who, count, numberText(count), on)
        }
    }
}

@Composable
private fun Site.said(today: LocalDate): String {
    val said = stringResource(reply.text)
    return day?.takeIf { it != today }?.let { stringResource(R.string.said_on, said, dayText(it, today)) } ?: said
}

private val Reply.text
    get() = when (this) {
        Reply.Rated -> R.string.site_rated
        Reply.Unrated -> R.string.site_unrated
        Reply.Missing -> R.string.site_missing
        Reply.Silent -> R.string.site_silent
        Reply.NotYet, Reply.Off, Reply.SignIn -> R.string.site_not_asked
    }

@Composable
private fun MayKnow(site: Site, why: WhyUnrated, go: (To) -> Unit) {
    // Null for a site without a page of its own to sign in on.
    val canSignIn = why.accounts[site.id]
    // Those that a phone may ask are on until the reader turns them off.
    val off = if (why.byPhone) R.string.site_turned_off else R.string.off_until_chosen
    when {
        site.reply == Reply.Off -> Ask(site.name, off, R.string.turn_on) { go(To.RatingSources) }
        canSignIn == null -> Ask(site.name, R.string.needs_key, R.string.turn_on) { go(To.RatingSources) }
        canSignIn -> Ask(site.name, R.string.free_account, R.string.sign_in) { go(To.Hardcover) }
        else -> PlainRow(site.name, text = stringResource(R.string.cant_sign_in_yet), enabled = false)
    }
}

@Composable
private fun Ask(name: String, why: Int, answer: Int, onClick: () -> Unit) =
    // The row is what is tapped, so that a screen reader says once what it does.
    ActionRow(name, onClick, text = stringResource(why)) {
        Text(
            stringResource(answer),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
    }

@Composable
internal fun AskAgain(isAsking: Boolean, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
    if (isAsking) Note(stringResource(R.string.asking_again), Modifier.align(Alignment.CenterHorizontally))
    else LinkText(stringResource(R.string.ask_again), onClick, Modifier.align(Alignment.CenterHorizontally))
}
