package dev.backgrounded.ui.photopicker

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Two fingers resize before children handle scroll/taps; a single finger remains untouched. */
@Composable
internal fun Modifier.pinchThumbnailGrid(onZoom: (Float) -> Unit): Modifier {
    val latestZoom by rememberUpdatedState(onZoom)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var scaling = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    scaling = true
                    val zoom = event.calculateZoom()
                    if (zoom.isFinite() && zoom > 0f) latestZoom(zoom)
                }
                if (scaling) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
