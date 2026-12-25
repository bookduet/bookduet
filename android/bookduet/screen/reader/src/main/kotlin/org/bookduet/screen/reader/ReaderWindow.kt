package org.bookduet.screen.reader

import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

private const val DarkIcons =
    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS

/** Hides the phone's own bars over the page. A swipe from the edge shows them for a moment. */
@Composable
internal fun PhoneBars(hidden: Boolean, dark: Boolean) {
    val bars = LocalActivity.current?.window?.insetsController ?: return
    DisposableEffect(bars) {
        val behaviour = bars.systemBarsBehavior
        val icons = bars.systemBarsAppearance and DarkIcons
        bars.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            bars.show(WindowInsets.Type.systemBars())
            bars.systemBarsBehavior = behaviour
            bars.setSystemBarsAppearance(icons, DarkIcons)
        }
    }
    DisposableEffect(bars, hidden, dark) {
        if (hidden) bars.hide(WindowInsets.Type.systemBars()) else bars.show(WindowInsets.Type.systemBars())
        bars.setSystemBarsAppearance(if (dark) 0 else DarkIcons, DarkIcons)
        onDispose { }
    }
}

/** Reading is long, and nothing is touched meanwhile. [on] ends when the reader has fallen asleep over it. */
@Composable
internal fun KeepScreenOn(on: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, on) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

/** [level] is from 0 to 1, or as bright as the phone when it is below 0. */
@Composable
internal fun Brightness(level: Float) {
    val window = LocalActivity.current?.window ?: return
    val before = remember(window) { window.attributes.screenBrightness }
    DisposableEffect(window) { onDispose { window.brightness(before) } }
    DisposableEffect(window, level) {
        window.brightness(if (level < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else level)
        onDispose { }
    }
}

private fun Window.brightness(level: Float) {
    attributes = attributes.apply { screenBrightness = level }
}

/** Gives [onKey] the volume keys, wherever the focus is. True is for up. Null leaves them to the phone. */
@Composable
internal fun VolumeKeysTurn(onKey: ((Boolean) -> Unit)?) {
    val window = LocalActivity.current?.window ?: return
    val turn by rememberUpdatedState(onKey)
    DisposableEffect(window) {
        val before = window.callback
        val keys = Keys(before) { event ->
            val now = turn
            val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
            if (now == null || !volume) return@Keys false
            // One page for one press, however long it is held.
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                now(event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            }
            true
        }
        window.callback = keys
        onDispose {
            keys.taken = false
            if (window.callback === keys) window.callback = before
        }
    }
}

private class Keys(private val before: Window.Callback, private val onKey: (KeyEvent) -> Boolean) :
    Window.Callback by before {
    var taken = true

    override fun dispatchKeyEvent(event: KeyEvent) = (taken && onKey(event)) || before.dispatchKeyEvent(event)

    // These two have a body in the interface, which `by` leaves in place.
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
        before.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = before.onPointerCaptureChanged(hasCapture)
}
