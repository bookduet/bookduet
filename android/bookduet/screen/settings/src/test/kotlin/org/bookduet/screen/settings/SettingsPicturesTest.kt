package org.bookduet.screen.settings

import org.bookduet.testing.checkPictures
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsPicturesTest {

    private val lirelle = Component(
        id = "bundled:lirelle",
        name = "Lirelle",
        author = "François-Xavier Payet and contributors",
        licences = listOf(Licence("GNU General Public License, version 3 or later", "The text of the licence."))
    )

    @Test
    fun more() = checkPictures("more") {
        MoreScreen(MoreNow(340 * 60_000, 12, 38, 17, 2, 2_100_000_000), go = {})
    }

    @Test
    fun listening() = checkPictures("listening") { ListeningScreen(15, 30, {}, {}, {}) }

    @Test
    fun about() = checkPictures("about") { AboutScreen("1.0", open = {}, go = {}, onBack = {}) }

    @Test
    fun licences() = checkPictures("licences") { LicencesScreen(listOf(lirelle), onOpen = {}, onBack = {}) }

    @Test
    fun licence() = checkPictures("licence") { LicenceScreen(lirelle, onBack = {}) }
}
