package org.bookduet.screen.taste

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.paging.compose.collectAsLazyPagingItems
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import org.bookduet.library.ShopSite
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.ProfileSite
import org.bookduet.nav.Go
import org.bookduet.nav.LocalOutside
import org.bookduet.nav.PastPart
import org.bookduet.nav.Screens
import org.bookduet.nav.To
import org.bookduet.store.Match
import org.bookduet.store.Past
import org.bookduet.store.PastAuthorRow
import org.bookduet.store.PastGroup
import org.bookduet.ui.LocalMessages
import org.bookduet.ui.R as UiR

/** The way each model is made. */
@Inject
class BringModels(
    val bring: () -> BringModel,
    val amazon: () -> AmazonModel,
    val profile: () -> ProfileModel,
    val columns: ColumnsModel.Factory,
    val counts: CountsModel.Factory,
    val done: DoneModel.Factory,
    val unsure: UnsureModel.Factory
)

/** The way a history takes into the app, from where it is to what counts of it. */
@ContributesIntoSet(AppScope::class)
@Inject
class BringScreens(private val models: BringModels) : Screens {

    override fun EntryProviderScope<To>.screens(go: Go) {
        entry<To.BringHistory> { Bring(viewModel { models.bring() }, go) }
        entry<To.KindleHistory> { Amazon(viewModel { models.amazon() }, viewModel { models.bring() }, go) }
        entry<To.PublicProfile> { AProfile(viewModel { models.profile() }, viewModel { models.bring() }, go) }
        entry<To.Columns> { place -> WhichColumns(viewModel { models.columns.of(place.import) }, go) }
        entry<To.WhatCounts> { place ->
            val group = PastGroup.entries.find { it.name == place.group }
            Counts(viewModel { models.counts.of(place.import, group) }, place, group, go)
        }
        entry<To.ImportDone> { place -> Done(place.import, viewModel { models.done.of(place.import) }, go) }
        entry<To.UnsureMatches> { place -> Unsure(viewModel { models.unsure.of(place.import) }, go) }
    }
}

/** Lets the reader pick a file of any type: a table comes as any of ten, depending on the app that saved it. */
@Composable
private fun filePicker(model: BringModel, go: Go, onPicked: () -> Unit = {}): () -> Unit {
    val outside = LocalOutside.current
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            outside.file("*/*")?.let { file ->
                model.open(file) {
                    onPicked()
                    go.to(it)
                }
            }
        }
    }
}

@Composable
private fun Bring(model: BringModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    val work by model.work.collectAsStateWithLifecycle()
    val pick = filePicker(model, go)
    BringScreen(
        shown,
        work,
        object : BringActions {
            override fun to(place: To) = go.to(place)
            override fun pickFile() = pick()
            override fun fromSources() = model.fromSources(go::to)
            override fun back() = go.back()
        }
    )
}

@Composable
private fun Amazon(model: AmazonModel, bring: BringModel, go: Go) {
    val amazon by model.amazon.collectAsStateWithLifecycle()
    val remind by model.remind.collectAsStateWithLifecycle()
    val work by bring.work.collectAsStateWithLifecycle()
    val outside = LocalOutside.current
    val messages = LocalMessages.current
    val scope = rememberCoroutineScope()
    val noBrowser = stringResource(UiR.string.no_browser, amazon)
    val notAllowed = stringResource(R.string.amazon_no_notifications)
    val pick = filePicker(bring, go, model::came)
    fun setReminder(on: Boolean, thenOpen: Boolean = false) {
        scope.launch {
            val allowed = !on || outside.allow(Manifest.permission.POST_NOTIFICATIONS)
            model.remind(on, allowed)
            if (!allowed) messages.say(notAllowed)
            if (thenOpen && !outside.open(model.page)) messages.say(noBrowser)
        }
    }
    AmazonScreen(
        amazon,
        remind,
        work,
        object : AmazonActions {
            override fun chooseAmazon() = go.to(To.Shop(ShopSite.Amazon.shop))
            override fun remind(on: Boolean) = setReminder(on)
            override fun openPage() = setReminder(remind, thenOpen = true)
            override fun pickFile() = pick()
            override fun back() = go.back()
        }
    )
}

@Composable
private fun AProfile(model: ProfileModel, bring: BringModel, go: Go) {
    val site by model.site.collectAsStateWithLifecycle()
    val name by model.name.collectAsStateWithLifecycle()
    val looked by model.looked.collectAsStateWithLifecycle()
    val reading by model.work.collectAsStateWithLifecycle()
    val opening by bring.work.collectAsStateWithLifecycle()
    val pick = filePicker(bring, go)
    val shown = ProfileShown(model.sites, site ?: return, name, looked)
    ProfileScreen(
        shown,
        if (site?.site?.open == true) reading else opening,
        object : ProfileActions {
            override fun choose(site: HistoryFormat) {
                model.site.value = site
            }
            override fun name(text: String) {
                model.name.value = text
            }
            override fun bring(profile: ProfileSite.Profile) = model.bring(profile, go::to)
            override fun pickFile() = pick()
            override fun back() = go.back()
        }
    )
}

@Composable
private fun WhichColumns(model: ColumnsModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    val work by model.work.collectAsStateWithLifecycle()
    shown?.let { ColumnsScreen(it, work, model::use, { model.bring(go::instead) }, go::back) }
}

@Composable
private fun Counts(model: CountsModel, place: To.WhatCounts, group: PastGroup?, go: Go) {
    val known by model.shown.collectAsStateWithLifecycle()
    val work by model.work.collectAsStateWithLifecycle()
    val gone by model.gone.collectAsStateWithLifecycle()
    LaunchedEffect(gone) { if (gone) go.back() }
    val shown = known ?: return
    fun use() = model.use { go.instead(To.ImportDone(model.import)) }
    if (place.part == PastPart.Groups) {
        val does = object : GroupsActions {
            override fun count(part: PastGroup, counts: Boolean) = model.count(part, counts)
            override fun open(part: PastPart, group: PastGroup?) = go.to(To.WhatCounts(model.import, part, group?.name))
            override fun use() = use()
            override fun back() = go.back()
        }
        return GroupsScreen(shown, work, does)
    }
    val text by model.text.collectAsStateWithLifecycle()
    val does = object : CountsActions {
        override fun find(text: String) {
            model.text.value = text
        }
        override fun open(author: PastAuthorRow) {
            model.openAuthor.value = author.author.takeIf { it != model.openAuthor.value }
        }
        override fun count(author: PastAuthorRow) = model.count(author)
        override fun count(book: Past) = model.count(book)
        override fun use() = use()
        override fun back() = go.back()
    }
    val under = ListShown(text, shown.counting, work)
    if (place.part == PastPart.Authors) {
        val author by model.openAuthor.collectAsStateWithLifecycle()
        val opened by model.opened.collectAsStateWithLifecycle()
        AuthorsScreen(model.authors.collectAsLazyPagingItems(), author to opened, under, does)
    } else {
        val title = group?.let { groupName(it, shown.bought) } ?: partName(PastPart.Books)
        BooksScreen(title, model.list.collectAsLazyPagingItems(), under, does)
    }
}

@Composable
private fun Done(import: Long, model: DoneModel, go: Go) {
    val shown by model.shown.collectAsStateWithLifecycle()
    DoneScreen(
        shown ?: return,
        remember(model) { model.matched(Match.Found) }.collectAsLazyPagingItems(),
        remember(model) { model.matched(Match.None, Match.Refused) }.collectAsLazyPagingItems(),
        object : DoneActions {
            override fun check() = go.to(To.UnsureMatches(import))
            override fun lookAgain() = model.lookAgain()
            override fun open(place: To) = go.to(place)
            override fun change() = go.to(To.WhatCounts(import))
            override fun undo() = model.undo { go.instead(To.BringHistory) }
            override fun back() = go.back()
        }
    )
}

@Composable
private fun Unsure(model: UnsureModel, go: Go) {
    val next by model.shown.collectAsStateWithLifecycle()
    val shown = next?.shown
    // The last one is answered.
    LaunchedEffect(next) { if (next != null && shown == null) go.back() }
    if (shown != null) UnsureScreen(shown, model::find, { model.answer(shown.book, it) }, go::back)
}
