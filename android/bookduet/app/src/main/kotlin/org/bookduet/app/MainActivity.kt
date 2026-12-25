package org.bookduet.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.bookduet.ui.DuetTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DuetApplication
        val outside = app.outside(this)
        if (savedInstanceState == null) {
            app.chores.opened()
            back(intent)
        }
        setContent { DuetTheme { DuetApp(app.graph.screens, outside) } }
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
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
