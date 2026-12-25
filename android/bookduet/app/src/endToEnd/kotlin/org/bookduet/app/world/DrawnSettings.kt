@file:Suppress("MagicNumber") // The numbers of the drawings.

package org.bookduet.app.world

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.bookduet.app.Drawing
import org.bookduet.app.World
import org.bookduet.nav.PickedFile
import org.bookduet.store.Answer
import org.bookduet.store.Setting

/** The shops as our server last named them. */
val KnownShops = World.Part {
    val sample = checkNotNull(Drawing::class.java.getResource("/sources.json")).readText()
    database.answers().put(Answer("sources?", sample, day(24)))
}

/** A copy was made in the night. */
val LastCopy = World.Part { database.settings().put(Setting("phone.copy.at", "${day(24, 3, 10)}")) }

/** The reader picks a copy that another phone made, as version 1 of the file has it. */
val CopyInFile = World.Part {
    val name = """{"title":"Белая гвардия","author":"Михаил Булгаков"}"""
    val book = """{"book":$name,"reading":{"fraction":0.5,"openedAt":${day(20)}}}"""
    val file = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "copy.zip")
    ZipOutputStream(file.outputStream()).use { zip ->
        mapOf(
            "about.json" to """{"version":1,"madeAt":${day(20)}}""",
            "books.json" to "[$book]",
            "end.json" to """{"books":1}"""
        ).forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray())
        }
    }
    phone.file = PickedFile(Uri.fromFile(file).toString(), "copy.zip")
}
