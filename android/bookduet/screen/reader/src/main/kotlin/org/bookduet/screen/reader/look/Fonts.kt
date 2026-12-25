package org.bookduet.screen.reader.look

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.bookduet.library.Choices
import org.bookduet.library.FontNames
import org.bookduet.nav.PickedFile
import org.bookduet.screen.reader.R
import org.bookduet.screen.reader.page.OwnFonts
import org.bookduet.screen.reader.page.PageOrigin

/** A font for the text of books. [name] is null for the phone's own. */
data class PageFont(val id: String, val name: String?, val kind: Kind) {
    sealed interface Kind {
        /** Three files of the app: regular, italic and bold. */
        data class Ours(val file: String, val ending: String = "ttf") : Kind

        /** The phone's sans-serif. */
        data object Phone : Kind

        /** One file the reader added. The page makes its slanted and bold letters from it. */
        data class Own(val file: String) : Kind
    }

    /** What one without a name of its own is called; "Sans" is whatever the phone writes with. */
    @get:StringRes
    internal val title: Int get() = if (kind == Kind.Phone) R.string.font_sans else R.string.font_georgia

    companion object {
        val Literata = Choices.PageFont.atFirst

        val Shipped = listOf(
            PageFont(Literata, "Literata", Kind.Ours("Literata")),
            PageFont("ptserif", "PT Serif", Kind.Ours("PTSerif")),
            PageFont("georgia", null, Kind.Ours("Merriweather")),
            PageFont("sans", null, Kind.Phone),
            PageFont("dyslexic", "OpenDyslexic", Kind.Ours("OpenDyslexic", "otf"))
        )
    }
}

/** The fonts the reader can choose from: ours, the phone's, and those added from files. */
@ContributesBinding(AppScope::class, binding = binding<FontNames>())
@SingleIn(AppScope::class)
@Inject
class Fonts(private val context: Context) :
    OwnFonts,
    FontNames {
    private val folder = File(context.filesDir, "fonts")
    private val own = MutableStateFlow(added())
    private val families = mutableMapOf<PageFont, FontFamily>()

    val added: StateFlow<List<PageFont>> = own

    fun find(id: String): PageFont = (PageFont.Shipped + own.value).find { it.id == id } ?: PageFont.Shipped.first()

    override fun nameOf(font: String): String = find(font).let { it.name ?: context.getString(it.title) }

    /** The new font, or null when [picked] isn't one Android can draw with. */
    suspend fun add(picked: PickedFile): PageFont? = withContext(Dispatchers.IO) {
        val name = picked.name.substringBeforeLast('.').ifBlank { return@withContext null }
        val file = folder.apply { mkdirs() }.resolve("${UUID.randomUUID()}$Between${name.replace('/', ' ')}")
        try {
            context.contentResolver.openInputStream(picked.address.toUri())
                ?.use { from -> file.outputStream().use(from::copyTo) }
        } catch (_: IOException) {
            file.delete()
        }
        if (file.exists() && !isFont(file)) file.delete()
        own.value = added()
        own.value.find { (it.kind as PageFont.Kind.Own).file == file.name }
    }

    suspend fun remove(font: PageFont) = withContext(Dispatchers.IO) {
        (font.kind as? PageFont.Kind.Own)?.let { folder.resolve(it.file).delete() }
        own.value = added()
    }

    override fun open(file: String): InputStream? =
        folder.resolve(file).takeIf { it.parentFile == folder && it.isFile }?.inputStream()

    /** For the samples on the app's own screens. */
    fun family(font: PageFont): FontFamily = families.getOrPut(font) {
        when (val kind = font.kind) {
            is PageFont.Kind.Ours -> FontFamily(Font("fonts/${kind.file}-Regular.${kind.ending}", context.assets))
            is PageFont.Kind.Own -> FontFamily(Font(folder.resolve(kind.file)))
            PageFont.Kind.Phone -> FontFamily.SansSerif
        }
    }

    private fun added(): List<PageFont> = folder.listFiles().orEmpty()
        .map { PageFont(it.name, it.name.substringAfter(Between), PageFont.Kind.Own(it.name)) }
        .sortedBy { it.name }

    private fun isFont(file: File): Boolean {
        val start = file.inputStream().use { it.readNBytes(TypeLength) }.toString(Charsets.ISO_8859_1)
        return start in Types && Typeface.Builder(file).build() != null
    }

    private companion object {
        /** Keeps two files of one name apart. */
        const val Between = "_"
        const val TypeLength = 4
        val Types = setOf("\u0000\u0001\u0000\u0000", "OTTO", "true", "ttcf")
    }
}

private val Faces = listOf(
    Triple("Regular", "normal", "normal"),
    Triple("Italic", "normal", "italic"),
    Triple("Bold", "bold", "normal")
)

/** What makes the page write in [font]: everything but what a book sets in letters of one width. */
internal fun cssOf(font: PageFont): String {
    val (faces, family) = when (val kind = font.kind) {
        PageFont.Kind.Phone -> "" to "sans-serif"
        is PageFont.Kind.Own -> face("own/${kind.file}") to "\"Duet\", serif"
        is PageFont.Kind.Ours -> Faces.joinToString("") { (name, weight, style) ->
            face("${kind.file}-$name.${kind.ending}", "font-weight:$weight;font-style:$style;")
        } to "\"Duet\", serif"
    }
    return "${faces}body, body *:not(pre, pre *, code, kbd, samp, tt) { font-family: $family !important; }"
}

private fun face(file: String, more: String = "") =
    "@font-face { font-family: \"Duet\"; src: url(\"$PageOrigin/fonts/${android.net.Uri.encode(file, "/")}\"); $more" +
        "font-display: swap; }"
