package org.bookduet.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.bookduet.nav.To
import org.bookduet.player.PlayerService
import org.bookduet.ui.DuetTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as DuetApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val outside = app.outside(this)
        setContent { DuetTheme { DuetApp(app.graph, outside, app.asked) } }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // Not once more after a restart: the reader may be elsewhere by then.
        if (savedInstanceState == null) follow(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        if (intent.action != PlayerService.Show) return
        app.graph.listening.now.value?.let { app.asked.trySend(To.Player(it.work)) }
    }
}
