package org.bookduet.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.bookduet.nav.To
import org.bookduet.nav.place
import org.bookduet.screen.settings.look.Appearance
import org.bookduet.screen.settings.privacy.LastCrash
import org.bookduet.ui.DuetTheme
import org.bookduet.ui.Look
import org.bookduet.ui.isDark
import org.bookduet.ui.pageOf

class MainActivity : ComponentActivity() {

    private val arriving = Channel<To>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DuetApplication
        val outside = app.outside(this)
        // After a turn or a restart by Android the reader is where they were, not where the intent once led.
        if (savedInstanceState == null) intent.place()?.let(arriving::trySend)
        val places = arriving.receiveAsFlow()
        var known = false
        setContent {
            val shown by app.graph.appearance.now.collectAsStateWithLifecycle(null)
            shown?.let {
                known = true
                Follow(it)
                DuetTheme(it.look, it.accent, it.trueBlack) {
                    DuetApp(app.graph.screens, outside, places) { LastCrash(app.graph.crashes) }
                }
            }
        }
        if (app.holdsFirstFrame) holdUntil { known }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.place()?.let(arriving::trySend)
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
