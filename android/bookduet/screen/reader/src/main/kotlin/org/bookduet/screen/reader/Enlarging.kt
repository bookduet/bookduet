package org.bookduet.screen.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

private const val Closest = 5f

/** What two fingers have done to the page. */
private data class Enlarged(val scale: Float = 1f, val at: Offset = Offset.Zero) {

    /** The point under the fingers stays there, and the page never leaves the screen. */
    fun by(zoom: Float, pan: Offset, around: Offset, size: Size): Enlarged {
        val next = (scale * zoom).coerceIn(1f, Closest)
        val moved = around - (around - at) * (next / scale) + pan
        val room = Offset(size.width * (next - 1), size.height * (next - 1))
        return Enlarged(next, Offset(moved.x.coerceIn(-room.x, 0f), moved.y.coerceIn(-room.y, 0f)))
    }
}

/** Lets two fingers enlarge a page that is a picture, and one move it about while it is large. */
@Composable
internal fun Modifier.enlarging(on: Boolean): Modifier {
    if (!on) return this
    var page by remember { mutableStateOf(Enlarged()) }
    return clipToBounds().pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.count { it.pressed }
                val pan = event.calculatePan()
                // A tap that doesn't move still turns the page.
                if (fingers > 1 || page.scale > 1f && pan != Offset.Zero) {
                    val around = event.calculateCentroid(useCurrent = false)
                    val size = Size(size.width.toFloat(), size.height.toFloat())
                    if (around.isSpecified) page = page.by(event.calculateZoom(), pan, around, size)
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }.graphicsLayer {
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = page.scale
        scaleY = page.scale
        translationX = page.at.x
        translationY = page.at.y
    }
}
