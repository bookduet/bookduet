package org.bookduet.screen.settings.privacy

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalResources
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bookduet.library.AtStart
import org.bookduet.library.Choices
import org.bookduet.library.Settings
import org.bookduet.library.choice
import org.bookduet.nav.LocalOutside
import org.bookduet.screen.settings.AboutApp
import org.bookduet.screen.settings.OurSource
import org.bookduet.screen.settings.R
import org.bookduet.ui.LocalMessages

/**
 * Reports of crashes, for a reader who turned them on. One is written on the phone when the app falls over. The next
 * start offers to show it on GitHub, where the reader reads it before sending anything. Nothing goes by itself.
 */
@ContributesIntoSet(AppScope::class, binding = binding<AtStart>())
@SingleIn(AppScope::class)
@Inject
class Crashes(
    private val context: Context,
    private val settings: Settings,
    private val about: AboutApp,
    private val scope: CoroutineScope
) : AtStart {
    private val file get() = File(context.noBackupFilesDir, "crash.txt")

    override fun start() {
        scope.launch { keep() }
    }

    /** Writes down what stops the app, then lets Android go on with it. */
    internal suspend fun keep() {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        var on = settings.of(Wanted).first()
        Thread.setDefaultUncaughtExceptionHandler { thread, problem ->
            if (on) {
                try {
                    file.writeText(reportOf(problem))
                } catch (_: IOException) {
                    Log.w("BookDuet", "The crash couldn't be written down")
                }
            }
            next?.uncaughtException(thread, problem)
        }
        try {
            settings.of(Wanted).collect {
                on = it
                if (!it) withContext(Dispatchers.IO) { file.delete() }
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(next)
        }
    }

    /** The address of a new report of the last crash, once. Null when there was none. */
    suspend fun take(): String? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        val report = file.readText().also { file.delete() }
        if (!settings.of(Wanted).first()) return@withContext null
        "$OurSource/issues/new?title=Crash&body=" + URLEncoder.encode(
            "BookDuet ${about.version}, Android ${Build.VERSION.RELEASE}\n\n```\n$report\n```\n",
            "UTF-8"
        )
    }

    companion object {
        val Wanted = choice("${Choices.OnThisPhone}crash.reports", false)

        /** GitHub refuses a longer address. */
        private const val MostLines = 40

        /** What went wrong and where in the code. The messages stay out: they can hold a title or an address. */
        internal fun reportOf(problem: Throwable): String = generateSequence(problem) { it.cause }.take(MostLines)
            .flatMap { listOf(it.javaClass.name) + it.stackTrace.map { line -> "  $line" } }
            .take(MostLines).joinToString("\n")
    }
}

/** Offers to report the last crash, when there was one. */
@Composable
fun LastCrash(crashes: Crashes) {
    val messages = LocalMessages.current
    val outside = LocalOutside.current
    val resources = LocalResources.current
    LaunchedEffect(crashes) {
        val report = crashes.take() ?: return@LaunchedEffect
        messages.offer(
            resources.getString(R.string.crash),
            resources.getString(R.string.crash_see)
        ) { outside.open(report) }
    }
}
