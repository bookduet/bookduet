package org.bookduet.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.bookduet.nav.To
import org.bookduet.nav.place
import org.bookduet.player.PlayerService
import org.bookduet.screen.settings.look.Appearance
import org.bookduet.screen.settings.privacy.LastCrash
import org.bookduet.screen.start.Started
import org.bookduet.ui.DuetTheme
import org.bookduet.ui.Look
import org.bookduet.ui.isDark
import org.bookduet.ui.pageOf

class MainActivity : ComponentActivity() {
    private val app get() = application as DuetApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val outside = app.outside(this)
        // After a turn or a restart by Android the reader is where they were, not where the intent once led.
        if (savedInstanceState == null) follow(intent)
        var known = false
        setContent {
            // Null for the moment the database takes to say it.
            val started by produceState<Boolean?>(null) { value = app.graph.settings.of(Started).first() }
            val shown by app.graph.appearance.now.collectAsStateWithLifecycle(null)
            shown?.let {
                Follow(it)
                DuetTheme(it.look, it.accent, it.trueBlack) {
                    started?.let { started ->
                        known = true
                        DuetApp(app.graph, outside, app.asked, isFirstStart = !started) { LastCrash(app.graph.crashes) }
                    }
                }
            }
        }
        if (app.holdsFirstFrame) holdUntil { known }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    override fun onStart() {
        super.onStart()
        app.chores.opened()
        app.graph.syncing.opened()
    }

    private fun follow(intent: Intent) {
        // From the browser, where the reader signed in to a server.
        intent.dataString?.let { app.graph.byBrowser.back.value = it }
        intent.sharedFile()?.let(::bring)
        val player = app.graph.listening.now.value.takeIf { intent.action == PlayerService.Show }
        (intent.place() ?: player?.let { To.Player(it.work) })?.let(app.asked::trySend)
    }

    /** A book from another app, such as one the browser fetched from a shop. */
    private fun bring(file: Uri) {
        lifecycleScope.launch {
            val place = app.graph.brought.placeOf(contentResolver.picked(file))
            if (place != null) app.asked.send(place) else Toast.makeText(
                this@MainActivity,
                R.string.no_book_in_file,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /** The bars, what is behind the page, and what Android shows while the app starts the next time. */
    @Composable
    private fun Follow(shown: Appearance.Shown) {
        val dark = shown.look.isDark()
        LaunchedEffect(shown, dark) {
            val bars = if (dark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
            enableEdgeToEdge(bars, bars)
            window.setBackgroundDrawable(ColorDrawable(pageOf(dark, shown.trueBlack).toArgb()))
            splashScreen.setSplashScreenTheme(
                when (shown.look) {
                    Look.Dark -> R.style.Theme_BookDuet
                    Look.Light -> R.style.Theme_BookDuet_Light
                    Look.LikePhone -> R.style.Theme_BookDuet_LikePhone
                }
            )
        }
    }

    /** Android shows its start screen until the look is known, so that a light page never starts with a dark flash. */
    private fun holdUntil(known: () -> Boolean) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean = known().also {
                if (it) content.viewTreeObserver.removeOnPreDrawListener(this)
            }
        })
    }
}
