package org.bookduet.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/** Starts the app with the world of the tests around it instead of the real one. */
class EndToEndRunner : AndroidJUnitRunner() {
    override fun newApplication(loader: ClassLoader, name: String, context: Context): Application =
        super.newApplication(loader, TestDuet::class.java.name, context)

    /** Android explains once, over the page, how to leave the full screen. */
    override fun onStart() {
        uiAutomation.executeShellCommand("settings put secure immersive_mode_confirmations confirmed").close()
        super.onStart()
    }
}
