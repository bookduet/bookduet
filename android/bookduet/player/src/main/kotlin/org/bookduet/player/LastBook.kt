package org.bookduet.player

import android.content.Context
import dev.zacsweers.metro.Inject

/**
 * What was listened to last, for the play button of a headset or of the phone itself while the app isn't running. In a
 * file, not in the database: Android wants the answer at once.
 */
@Inject
internal class LastBook(context: Context) {
    private val file = context.filesDir.resolve("last-listened")

    var work: Long?
        get() = if (file.exists()) file.readText().toLongOrNull() else null
        set(work) {
            if (work == null) file.delete() else file.writeText("$work")
        }
}
