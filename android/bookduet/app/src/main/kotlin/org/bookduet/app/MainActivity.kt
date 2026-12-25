package org.bookduet.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.flow.first
import org.bookduet.nav.To
import org.bookduet.player.PlayerService
import org.bookduet.screen.start.Started
import org.bookduet.ui.DuetTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as DuetApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val outside = app.outside(this)
        setContent {
            // Null for the moment the database takes to say it.
            val started by produceState<Boolean?>(null) { value = app.graph.settings.of(Started).first() }
            DuetTheme { started?.let { DuetApp(app.graph, outside, app.asked, isFirstStart = !it) } }
        }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // Not once more after a restart: the reader may be elsewhere by then.
        if (savedInstanceState == null) follow(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        // From the browser, where the reader signed in to a server.
        intent.dataString?.let { app.graph.byBrowser.back.value = it }
        if (intent.action != PlayerService.Show) return
        app.graph.listening.now.value?.let { app.asked.trySend(To.Player(it.work)) }
    }

    override fun onStart() {
        super.onStart()
        app.chores.opened()
    }
}
