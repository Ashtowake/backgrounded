package dev.backgrounded.ui.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.backgrounded.domain.model.Framing
import dev.backgrounded.domain.model.ScheduleType
import dev.backgrounded.domain.model.ScrollMode
import dev.backgrounded.domain.model.SlideMode
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.domain.render.SlideMotion
import kotlin.math.pow

@Composable
internal fun SlideControls(
    framing: Framing,
    surface: WallpaperSurface,
    viewModel: EditorViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val seconds = framing.slideSecondsPerScreen ?: state.album?.slideSecondsPerScreen ?: 108f
    val albumMode = state.album?.slideMode ?: SlideMode.OFF
    val intervalAlbum = state.album?.scheduleType == ScheduleType.INTERVAL
    val mode = SlideMotion.modeFor(framing, albumMode, intervalAlbum)
    var lastEnabledMode by remember(state.pair?.id, state.expandedKey) {
        mutableStateOf(mode.takeUnless { it == SlideMode.OFF } ?: SlideMode.LEFT_TO_RIGHT)
    }
    SideEffect { if (mode != SlideMode.OFF) lastEnabledMode = mode }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(
            checked = mode != SlideMode.OFF,
            onCheckedChange = { enabled ->
                val selected = if (enabled) lastEnabledMode else SlideMode.OFF
                viewModel.setSlideFraming(framing.copy(slideModeOverride = selected.name), 0f)
            },
        )
        Text("Slide")
    }
    if (mode == SlideMode.OFF) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(
            selected = framing.slideModeOverride == null,
            enabled = intervalAlbum && albumMode != SlideMode.OFF,
            onClick = { viewModel.setSlideFraming(framing.copy(slideModeOverride = null), 0f) },
            label = { Text("Album default") },
        )
        SlideMode.entries.filter { it != SlideMode.OFF }.forEach { mode ->
            FilterChip(
                selected = framing.slideModeOverride == mode.name,
                onClick = { viewModel.setSlideFraming(framing.copy(slideModeOverride = mode.name), 0f) },
                label = { Text(modeLabel(mode)) },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(
            checked = framing.slideSecondsPerScreen != null,
            onCheckedChange = { enabled ->
                viewModel.setSlideFraming(framing.copy(slideSecondsPerScreen = if (enabled) seconds else null), 0f)
            },
        )
        Text("Override album duration")
    }
    Text("Slide duration: %.1f seconds".format(seconds))
    Slider(
        value = ((seconds - 1f) / 3599f).coerceIn(0f, 1f).pow(1f / 3f),
        enabled = framing.slideSecondsPerScreen != null,
        onValueChange = { viewModel.setSlideFraming(framing.copy(slideSecondsPerScreen = 1f + 3599f * it.pow(3)), 0f) },
    )
    Text("Shared range start: %.0f%%".format(framing.slideStartFraction * 100))
    Slider(
        value = framing.slideStartFraction,
        valueRange = 0f..(framing.slideEndFraction - 0.05f).coerceAtLeast(0f),
        onValueChange = { viewModel.setSlideFraming(framing.copy(slideStartFraction = it), 0f) },
    )
    Text("Shared range end: %.0f%%".format(framing.slideEndFraction * 100))
    Slider(
        value = framing.slideEndFraction,
        valueRange = (framing.slideStartFraction + 0.05f).coerceAtMost(1f)..1f,
        onValueChange = { viewModel.setSlideFraming(framing.copy(slideEndFraction = it), 1f) },
    )
    if (surface == WallpaperSurface.HOME && framing.scrollMode != ScrollMode.OFF) {
        Text("Range reserved for slide: %.0f%%".format(framing.slideReservedFraction * 100))
        Slider(
            value = framing.slideReservedFraction,
            valueRange = 0.05f..0.95f,
            onValueChange = { viewModel.setSlideFraming(framing.copy(slideReservedFraction = it), 0f) },
        )
        Text("Home panel position")
        Slider(
            value = state.scrollPreview,
            onValueChange = { viewModel.setSlidePreview(state.slidePreviewProgress ?: 0f, it) },
        )
    }
    Text("Slide preview")
    Slider(
        value = state.slidePreviewProgress ?: 0f,
        onValueChange = { viewModel.setSlidePreview(it, state.scrollPreview) },
    )
}

private fun modeLabel(mode: SlideMode): String =
    when (mode) {
        SlideMode.OFF -> "Off"
        SlideMode.LEFT_TO_RIGHT -> "Left → Right"
        SlideMode.RIGHT_TO_LEFT -> "Right → Left"
        SlideMode.DIAGONAL_UP_RIGHT -> "Lower left → Upper right"
        SlideMode.ZOOM_IN -> "Zoom in"
    }
