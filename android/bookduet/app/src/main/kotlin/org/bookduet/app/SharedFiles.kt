package org.bookduet.app

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import org.bookduet.library.Brought
import org.bookduet.library.BroughtFiles
import org.bookduet.nav.BookRef
import org.bookduet.nav.PickedFile
import org.bookduet.nav.To

/** The file at [address], with the name its app shows. */
internal fun ContentResolver.picked(address: Uri): PickedFile {
    val name = try {
        query(address, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { rows ->
            if (rows.moveToFirst()) rows.getString(0) else null
        }
    } catch (_: SecurityException) {
        // The other app forgot to let us read it: opening it fails too, and that is said.
        null
    }
    return PickedFile(address.toString(), name ?: address.lastPathSegment.orEmpty())
}

/** The file that another app shared with this one. */
internal fun Intent.sharedFile(): Uri? = if (action ==
    Intent.ACTION_SEND
) IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java) else null

/** Puts a file in the library, and says where to look at it. Null when there is no book in it. */
internal suspend fun BroughtFiles.placeOf(file: PickedFile): To? = when (val brought = bring(file.address, file.name)) {
    is Brought.Book -> To.Book(BookRef.Yours(brought.work))
    is Brought.Refused -> To.ProtectedFile(brought.source, brought.key)
    Brought.NoBook -> null
}
