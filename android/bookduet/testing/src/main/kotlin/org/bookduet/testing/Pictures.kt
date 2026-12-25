package org.bookduet.testing

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import org.bookduet.ui.DuetTheme
import org.bookduet.ui.Look
import org.robolectric.RuntimeEnvironment

private enum class Shown(val size: String, val look: Look = Look.Dark, val fontScale: Float = 1f) {
    Dark("w393dp-h851dp"),
    Light("w393dp-h851dp", Look.Light),
    Unfolded("w832dp-h907dp"),
    LargeText("w393dp-h851dp", fontScale = 2f),
}

/**
 * Compares [screen] with its approved pictures: dark, light, unfolded and in the largest text, as `<name>_dark.png`
 * and so on. `./gradlew recordRoborazziDebug` makes them anew; look at them before committing.
 */
@OptIn(ExperimentalRoborazziApi::class)
fun checkPictures(name: String, screen: @Composable () -> Unit) {
    Shown.entries.forEach { shown ->
        RuntimeEnvironment.setQualifiers("en-rGB-${shown.size}-xhdpi")
        RuntimeEnvironment.setFontScale(shown.fontScale)
        captureRoboImage("src/test/screens/${name}_${shown.name.lowercase()}.png") {
            DuetTheme(shown.look) { Surface(Modifier.fillMaxSize(), content = screen) }
        }
    }
}
