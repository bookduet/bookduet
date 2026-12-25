package org.bookduet.screen.taste

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import org.bookduet.library.history.Histories
import org.bookduet.library.history.HistoryFormat
import org.bookduet.library.history.ProfileSite.Profile
import org.bookduet.nav.To
import org.bookduet.sources.SourceProblem
import org.bookduet.ui.MainButton
import org.bookduet.ui.Note
import org.bookduet.ui.Page
import org.bookduet.ui.PlainRow
import org.bookduet.ui.Segments
import org.bookduet.ui.Side
import org.bookduet.ui.SoftText

/** What is known of the name the reader typed. */
sealed interface Looked {
    data object NotYet : Looked
    data object Busy : Looked
    data object Nobody : Looked
    data class Found(val profile: Profile) : Looked
    data class Failed(val problem: SourceProblem) : Looked
}

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class ProfileModel(private val histories: Histories, app: CoroutineScope) : Working(app) {
    /** Those that let apps read profiles first. */
    val sites: List<HistoryFormat> = histories.formats.filter { it.site != null }.sortedByDescending { it.site?.open }
    val site = MutableStateFlow(sites.firstOrNull())
    val name = MutableStateFlow("")

    val looked: StateFlow<Looked> = combine(site, name, ::Pair)
        .transformLatest { (site, name) ->
            emit(Looked.NotYet)
            if (site?.site?.open != true || name.isBlank()) return@transformLatest
            delay(NameTypedMillis)
            look(site, name).collect(::emit)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(StaysMillis), Looked.NotYet)

    private fun look(format: HistoryFormat, name: String): Flow<Looked> = flow {
        emit(Looked.Busy)
        val found = try {
            format.site?.find(name)?.let(Looked::Found) ?: Looked.Nobody
        } catch (problem: SourceProblem) {
            Looked.Failed(problem)
        }
        emit(found)
    }

    fun bring(profile: Profile, go: (To) -> Unit) {
        val format = site.value ?: return
        start({ histories.bring(format, format.site?.read(profile, ::soFar).orEmpty()) }) { go(To.WhatCounts(it)) }
    }

    private companion object {
        /** A name is looked up on the site, so not after every letter. */
        const val NameTypedMillis = 700L
    }
}

data class ProfileShown(
    val sites: List<HistoryFormat>,
    val site: HistoryFormat,
    val name: String,
    val looked: Looked
)

/** What one can do on G8. */
interface ProfileActions {
    fun choose(site: HistoryFormat)
    fun name(text: String)
    fun bring(profile: Profile)
    fun pickFile()
    fun back()
}

@Composable
fun ProfileScreen(shown: ProfileShown, work: Work, does: ProfileActions) {
    val open = shown.site.site?.open == true
    val profile = (shown.looked as? Looked.Found)?.profile
    Page(
        "G8",
        stringResource(R.string.profile_title),
        does::back,
        bottom = {
            WorkNote(work)
            if (!open) {
                MainButton(stringResource(R.string.profile_file), does::pickFile, enabled = !work.busy)
            } else if (profile != null) {
                MainButton(
                    pluralStringResource(R.plurals.profile_bring, profile.rated, profile.rated),
                    { does.bring(profile) },
                    enabled = !work.busy && profile.rated > 0
                )
            }
        }
    ) {
        item { Segments(shown.sites, shown.site, { stringResource(it.name) }, does::choose) }
        if (open) {
            item {
                OutlinedTextField(
                    shown.name,
                    does::name,
                    Modifier.fillMaxWidth().padding(horizontal = Side),
                    label = { Text(stringResource(R.string.profile_name)) },
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false),
                    singleLine = true
                )
                Note(stringResource(R.string.profile_public))
                Result(shown.looked)
            }
        }
        item { shown.site.site?.let { Note(stringResource(it.about)) } }
    }
}

@Composable
private fun Result(looked: Looked) = when (looked) {
    is Looked.NotYet -> Unit
    is Looked.Busy -> WorkInList(Work(busy = true))
    is Looked.Nobody -> SoftText(stringResource(R.string.profile_nobody), Modifier.padding(horizontal = Side))
    is Looked.Failed -> WorkInList(Work(problem = looked.problem))
    is Looked.Found -> PlainRow(
        stringResource(R.string.profile_found, looked.profile.name),
        text = pluralStringResource(R.plurals.profile_rated, looked.profile.rated, looked.profile.rated)
    )
}
