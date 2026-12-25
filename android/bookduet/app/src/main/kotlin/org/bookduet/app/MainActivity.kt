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
import org.bookduet.screen.start.Started
import org.bookduet.ui.DuetTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DuetApplication
        val outside = app.outside(this)
        if (savedInstanceState == null) back(intent)
        setContent {
            // Null for the moment the database takes to say it.
            val started by produceState<Boolean?>(null) { value = app.graph.settings.of(Started).first() }
            DuetTheme { started?.let { DuetApp(app.graph.screens, outside, isFirstStart = !it) } }
        }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
    }

    override fun onStart() {
        super.onStart()
        (application as DuetApplication).chores.opened()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        back(intent)
    }

    /** From the browser, where the reader signed in to a server. */
    private fun back(intent: Intent) {
        intent.dataString?.let { (application as DuetApplication).graph.byBrowser.back.value = it }
    }
}
