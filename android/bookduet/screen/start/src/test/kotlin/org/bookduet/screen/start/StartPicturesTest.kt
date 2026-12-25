package org.bookduet.screen.start

import androidx.compose.runtime.Composable
import org.bookduet.sources.Folders.Folder
import org.bookduet.store.FormatCount
import org.bookduet.store.Refused
import org.bookduet.store.Refused.Why
import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StartPicturesTest {

    private val folders = listOf(Folder("1", "Books", there = true), Folder("2", "Audiobooks", there = true))
    private val formats = listOf(FormatCount("fb2", 1_203), FormatCount("epub", 71), FormatCount("m4b", 14))
    private val refused = listOf(
        refused("Dune.azw", Why.ProtectedByAmazon),
        refused("The Dispossessed.epub", Why.ProtectedByAdobe),
        refused("Letters.pdf", Why.Protected),
        refused("Воскресение.fb2", Why.Damaged)
    )

    @Test
    fun start() = checkPictures("start") { StartScreen(go = {}) }

    @Test
    fun folders() = checkPictures("folders") { Folders(FoundOnPhone(folders, formats, refused)) }

    @Test
    fun `the first folder is looked through and another is gone`() = checkPictures("folders_looking") {
        Folders(FoundOnPhone(folders.map { it.copy(there = it.name == "Books") }, looking = true))
    }

    @Test
    fun `no folder yet`() = checkPictures("folders_none") { Folders(FoundOnPhone()) }

    @Test
    fun unreadable() = checkPictures("unreadable") { UnreadableFilesScreen(refused, onOpen = {}, onBack = {}) }

    @Test
    fun amazon() = checkPictures("unreadable_amazon") { File(refused.first()) }

    @Test
    fun damaged() = checkPictures("unreadable_damaged") { File(refused.last()) }

    @Composable
    private fun Folders(found: FoundOnPhone) = PhoneFoldersScreen(found, FolderActions({}, {}, {}, {}, {}), onBack = {})

    @Composable
    private fun File(file: Refused) = ProtectedFileScreen(file, { true }, onFind = {}, onBack = {})

    private fun refused(name: String, why: Why) = Refused("phone", name, name, why)
}
