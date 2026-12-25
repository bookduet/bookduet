package org.bookduet.app

import org.bookduet.app.world.CopyInFile
import org.bookduet.app.world.DrawnLibrary
import org.bookduet.app.world.KnownShops
import org.bookduet.app.world.LastCopy
import org.bookduet.nav.To

object SettingsArea : Area('H') {

    override val notBuilt = "H3 H4 H9 H10 H11 H12 H13"

    init {
        arriving("H1", To.Settings, DrawnLibrary)
        from("H1", "H2", "Look")
        from("H1", "H5", "Notifications")
        from("H1", "H6", "Language and country", parts = listOf(KnownShops))
        from("H1", "H7", "Privacy")
        from("H1", "H8", "Back up and restore", parts = listOf(LastCopy, CopyInFile))
    }
}
