package dev.backgrounded.ui.editor

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.backgrounded.R
import dev.backgrounded.domain.model.BackdropType
import dev.backgrounded.domain.model.BackgroundPair
import dev.backgrounded.domain.model.DisplayTarget
import dev.backgrounded.domain.model.FitMode
import dev.backgrounded.domain.model.Framing
import dev.backgrounded.domain.model.FramingKey
import dev.backgrounded.domain.model.ScrollMode
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.domain.render.GestureTransform
import kotlin.math.hypot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(onBack: () -> Unit) {
    val viewModel: EditorViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.orientation) { viewModel.refreshDisplayTargets() }
    val pair = state.pair ?: return
    val key = state.expandedKey ?: return
    val options = remember { EditorOptions() }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val leave = { if (state.unsaved) confirmLeave = true else onBack() }
    BackHandler(enabled = state.unsaved) { confirmLeave = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit)) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.save(onBack) }, enabled = state.unsaved) {
                        Text(stringResource(R.string.save))
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
                    }
                    EditorMenu(
                        expanded = menuOpen,
                        surface = key.surface,
                        options = options,
                        onDismiss = { menuOpen = false },
                        onCopy = viewModel::syncToCounterpart,
                        onReset = viewModel::reset,
                    )
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TargetSwitch(keys = orderedKeys(state), selected = key, onSelect = viewModel::expand)
            FramingEditor(
                state = state,
                pair = pair,
                viewModel = viewModel,
                options = options,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.unsaved_changes)) },
            confirmButton = {
                TextButton(onClick = { viewModel.save(onBack) }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = onBack) { Text(stringResource(R.string.discard)) }
                }
            },
        )
    }
}

/** Canvas aids that apply to every view of the pair. */
private class EditorOptions {
    var angleSnap by mutableStateOf(true)
    var showGrid by mutableStateOf(false)
}

@Composable
private fun EditorMenu(
    expanded: Boolean,
    surface: WallpaperSurface,
    options: EditorOptions,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onReset: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        val other = if (surface == WallpaperSurface.HOME) WallpaperSurface.LOCK else WallpaperSurface.HOME
        DropdownMenuItem(
            text = { Text(stringResource(R.string.copy_setup_to, stringResource(surfaceLabel(other)))) },
            onClick = {
                onCopy()
                onDismiss()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.reset)) },
            onClick = {
                onReset()
                onDismiss()
            },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.angle_snap)) },
            trailingIcon = { Checkbox(checked = options.angleSnap, onCheckedChange = null) },
            onClick = { options.angleSnap = !options.angleSnap },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.grid)) },
            trailingIcon = { Checkbox(checked = options.showGrid, onCheckedChange = null) },
            onClick = { options.showGrid = !options.showGrid },
        )
    }
}

/** Selects which of the pair's compositions is on the canvas. */
@Composable
private fun TargetSwitch(
    keys: List<FramingKey>,
    selected: FramingKey,
    onSelect: (FramingKey) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Choice(
            values = keys.map { it.surface }.distinct(),
            selected = selected.surface,
            label = { stringResource(surfaceLabel(it)) },
            onSelect = { onSelect(selected.copy(surface = it)) },
            modifier = Modifier.weight(1f),
        )
        val displays = keys.map { it.display }.distinct()
        if (displays.size > 1) {
            Choice(
                values = displays,
                selected = selected.display,
                label = { stringResource(displayTargetLabel(it)) },
                onSelect = { onSelect(selected.copy(display = it)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun <T> Choice(
    values: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier =
            modifier.height(40.dp).clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape),
    ) {
        values.forEach { value ->
            val chosen = value == selected
            Box(
                modifier =
                    Modifier.weight(1f).fillMaxHeight()
                        .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(value),
                    style = MaterialTheme.typography.labelLarge,
                    color =
                        if (chosen) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FramingEditor(
    state: EditorUiState,
    pair: BackgroundPair,
    viewModel: EditorViewModel,
    options: EditorOptions,
    modifier: Modifier = Modifier,
) {
    val key = state.expandedKey ?: return
    val asset = pair.imageFor(key.surface)
    val framing = asset.framingFor(key.display, key.surface)
    val aspect = aspectOf(state, key.display)
    var adjustBackdrop by remember { mutableStateOf(false) }
    var openSection by remember { mutableStateOf<ControlSection?>(null) }
    val sections = ControlSection.entries.filter { it != ControlSection.SCROLL || key.surface == WallpaperSurface.HOME }
    val controlSection = openSection?.takeIf { it in sections }
    val showGrid = options.showGrid
    val angleSnapState = rememberUpdatedState(options.angleSnap)

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    Column(modifier = modifier) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            val canvasWidth = minOf(maxWidth, maxHeight * aspect * 0.96f)
            Box(
                modifier =
                    Modifier
                        .width(canvasWidth)
                        .height(canvasWidth / aspect)
                        .background(Color.Black)
                        .onSizeChanged { viewModel.setViewport(it.width, it.height) }
                        .pointerInput(key, adjustBackdrop) {
                            val minFingerDistance = MIN_FINGER_DISTANCE.toPx()
                            var lastTapAt = 0L
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val primaryId = firstDown.id
                                val primaryDownPosition = firstDown.position
                                val downAt = System.currentTimeMillis()
                                var primaryMoved = false
                                var startPair: GestureTransform.FingerPair? = null
                                var previousPair: GestureTransform.FingerPair? = null
                                var singlePointerPosition: Offset? = null

                                fun fingerPair(
                                    vector: Offset,
                                    centroid: Offset,
                                ): GestureTransform.FingerPair =
                                    GestureTransform.FingerPair(
                                        centroidX = centroid.x,
                                        centroidY = centroid.y,
                                        vectorX = vector.x,
                                        vectorY = vector.y,
                                    )

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    event.changes.firstOrNull { it.id == primaryId }?.let { primary ->
                                        if ((primary.position - primaryDownPosition).getDistance() >
                                            viewConfiguration.touchSlop
                                        ) {
                                            primaryMoved = true
                                        }
                                    }
                                    if (pressed.isEmpty()) {
                                        val endedAt = System.currentTimeMillis()
                                        viewModel.endGesture(angleSnapState.value)
                                        if (!primaryMoved && endedAt - downAt <= TAP_MAX_MILLIS) {
                                            val isDoubleTap =
                                                endedAt - lastTapAt <= DOUBLE_TAP_WINDOW_MILLIS
                                            lastTapAt = if (isDoubleTap) 0L else endedAt
                                            if (isDoubleTap) viewModel.align()
                                        }
                                        break
                                    } else if (pressed.size >= 2) {
                                        singlePointerPosition = null
                                        val first = pressed[0].position
                                        val second = pressed[1].position
                                        val vector = second - first
                                        val centroid = (first + second) / 2f
                                        val length = vector.getDistance()
                                        if (length >= minFingerDistance) {
                                            val currentPair = fingerPair(vector, centroid)
                                            val start = startPair
                                            if (start == null) {
                                                startPair = currentPair
                                                if (!adjustBackdrop) viewModel.beginGesture()
                                            } else if (adjustBackdrop) {
                                                val previous = previousPair
                                                if (previous != null) {
                                                    viewModel.transformBackdrop(
                                                        length / hypot(previous.vectorX, previous.vectorY),
                                                        (centroid.x - previous.centroidX) / size.width,
                                                        (centroid.y - previous.centroidY) / size.height,
                                                    )
                                                }
                                            } else {
                                                viewModel.updateGesture(
                                                    start = start,
                                                    current = currentPair,
                                                    frameWidth = size.width.toFloat(),
                                                    frameHeight = size.height.toFloat(),
                                                )
                                            }
                                            previousPair = currentPair
                                        } else {
                                            startPair = null
                                            previousPair = null
                                        }
                                    } else {
                                        val position = pressed.first().position
                                        val previousPosition = singlePointerPosition
                                        singlePointerPosition = position
                                        if (previousPosition != null &&
                                            size.width > 0 &&
                                            size.height > 0
                                        ) {
                                            val deltaX = (position.x - previousPosition.x) / size.width
                                            val deltaY = (position.y - previousPosition.y) / size.height
                                            if (adjustBackdrop) {
                                                viewModel.transformBackdrop(1f, deltaX, deltaY)
                                            } else {
                                                viewModel.panBy(deltaX, deltaY)
                                            }
                                        }
                                        startPair = null
                                        previousPair = null
                                    }
                                }
                            }
                        },
            ) {
                val preview = state.previews[key]?.asImageBitmap()
                if (preview != null) {
                    Image(
                        bitmap = preview,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (showGrid) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val color = Color.White.copy(alpha = 0.35f)
                        val stroke = 1.5.dp.toPx()
                        for (fraction in listOf(1f / 3f, 2f / 3f)) {
                            drawLine(
                                color = color,
                                start = Offset(size.width * fraction, 0f),
                                end = Offset(size.width * fraction, size.height),
                                strokeWidth = stroke,
                            )
                            drawLine(
                                color = color,
                                start = Offset(0f, size.height * fraction),
                                end = Offset(size.width, size.height * fraction),
                                strokeWidth = stroke,
                            )
                        }
                    }
                }
            }
        }

        if (controlSection != null) {
            Column(
                modifier =
                    Modifier.fillMaxWidth().heightIn(max = screenHeight * PANEL_MAX_FRACTION)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FramingControls(
                    section = controlSection,
                    framing = framing,
                    sourceWidth = asset.width,
                    sourceHeight = asset.height,
                    viewportAspect = aspect,
                    dimForLock = asset.dimForLock,
                    surface = key.surface,
                    scrollPreviews =
                        ScrollPreviews(
                            state.scrollStartPreview,
                            state.scrollEndPreview,
                            aspectOf(state, key.display),
                        ),
                    adjustBackdrop = adjustBackdrop,
                    onAdjustBackdrop = { adjustBackdrop = it },
                    viewModel = viewModel,
                )
            }
        }
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            sections.forEach { section ->
                val selected = controlSection == section
                TextButton(
                    onClick = {
                        openSection = if (selected) null else section
                        if (section != ControlSection.SLIDE || selected) viewModel.clearSlidePreview()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    colors =
                        ButtonDefaults.textButtonColors(
                            containerColor =
                                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        ),
                ) { Text(stringResource(section.label), maxLines = 1, softWrap = false) }
            }
        }
    }
}

private enum class ControlSection(val label: Int) {
    PLACEMENT(R.string.tool_placement),
    BACKGROUND(R.string.tool_background),
    SCROLL(R.string.tool_scroll),
    SLIDE(R.string.tool_slide),
    EFFECTS(R.string.tool_effects),
}

/** Tool controls take their own height; they scroll only when they would leave no room for the image. */
private const val PANEL_MAX_FRACTION = 0.5f

@Composable
private fun FramingControls(
    section: ControlSection,
    framing: Framing,
    sourceWidth: Int,
    sourceHeight: Int,
    viewportAspect: Float,
    dimForLock: Boolean,
    surface: WallpaperSurface,
    scrollPreviews: ScrollPreviews,
    adjustBackdrop: Boolean,
    onAdjustBackdrop: (Boolean) -> Unit,
    viewModel: EditorViewModel,
) {
    if (section == ControlSection.SLIDE) {
        SlideControls(framing, surface, viewModel)
        return
    }
    if (section == ControlSection.PLACEMENT) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FitMode.FILL, FitMode.FIT, FitMode.STRETCH).forEach { mode ->
                FilterChip(
                    selected = framing.fitMode == mode,
                    onClick = { viewModel.setFitMode(mode) },
                    label = { Text(stringResource(fitModeLabel(mode))) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = framing.mirrorX,
                onClick = { viewModel.setMirrorX(!framing.mirrorX) },
                label = { Text("Mirror horizontally") },
            )
            FilterChip(
                selected = framing.mirrorY,
                onClick = { viewModel.setMirrorY(!framing.mirrorY) },
                label = { Text("Mirror vertically") },
            )
        }

        if (framing.fitMode == FitMode.STRETCH) {
            val sourceAspect =
                sourceWidth.toFloat() * framing.crop.width /
                    (sourceHeight.toFloat() * framing.crop.height).coerceAtLeast(1f)
            val aspect = if (framing.rotationDegrees % 180 == 0) sourceAspect else 1f / sourceAspect
            val naturalX = minOf(1f, aspect / viewportAspect)
            val naturalY = minOf(1f, viewportAspect / aspect)
            Text(
                text = stringResource(R.string.stretch_x) + ": " + (framing.stretchX * naturalX * 100).toInt() + "%",
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = framing.stretchX * naturalX,
                onValueChange = { viewModel.setStretchX(it / naturalX) },
                valueRange = (STRETCH_MIN * naturalX)..(STRETCH_MAX * naturalX),
            )
            Text(
                text = stringResource(R.string.stretch_y) + ": " + (framing.stretchY * naturalY * 100).toInt() + "%",
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = framing.stretchY * naturalY,
                onValueChange = { viewModel.setStretchY(it / naturalY) },
                valueRange = (STRETCH_MIN * naturalY)..(STRETCH_MAX * naturalY),
            )
        }
    }
    if (section == ControlSection.BACKGROUND) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(BackdropType.NONE, BackdropType.BLUR, BackdropType.COLOR).forEach { type ->
                FilterChip(
                    selected = framing.backdrop == type,
                    onClick = { viewModel.setBackdropType(type) },
                    label = {
                        Text(
                            when (type) {
                                BackdropType.NONE -> stringResource(R.string.none)
                                BackdropType.BLUR -> stringResource(R.string.backdrop_blur)
                                BackdropType.COLOR -> stringResource(R.string.backdrop_color)
                            },
                        )
                    },
                )
            }
        }
        if (framing.backdrop != BackdropType.NONE) {
            if (framing.backdrop == BackdropType.BLUR) {
                Text(
                    text = stringResource(R.string.blur_intensity),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = framing.blurIntensity.toFloat(),
                    onValueChange = { viewModel.setBlurIntensity(it.toInt()) },
                    valueRange = 0f..100f,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Switch(checked = adjustBackdrop, onCheckedChange = onAdjustBackdrop)
                    Text(text = stringResource(R.string.adjust_backdrop))
                }
            } else {
                ColorPalette(
                    selected = framing.backdropColor,
                    onSelect = viewModel::setBackdropColor,
                )
            }
        }
    }
    if (section == ControlSection.SCROLL && surface == WallpaperSurface.HOME) {
        ScrollSettings(
            framing = framing,
            previews = scrollPreviews,
            viewModel = viewModel,
        )
    }

    if (section == ControlSection.EFFECTS) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Switch(
                checked = framing.gyroParallax,
                onCheckedChange = viewModel::setGyroParallax,
            )
            Text(text = stringResource(R.string.parallax))
        }
        if (framing.gyroParallax) {
            Text(
                text = stringResource(R.string.parallax_intensity) + ": " + framing.gyroIntensity + "%",
                style = MaterialTheme.typography.labelLarge,
            )
            Slider(
                value = framing.gyroIntensity.toFloat(),
                onValueChange = { viewModel.setGyroIntensity(it.toInt()) },
                valueRange = 0f..100f,
            )
        }

        if (surface == WallpaperSurface.LOCK) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Switch(checked = dimForLock, onCheckedChange = viewModel::setDimForLock)
                Text(text = stringResource(R.string.dim_lock))
            }
        }
    }
}

private data class ScrollPreviews(
    val start: Bitmap?,
    val end: Bitmap?,
    val aspect: Float,
)

@Composable
private fun ScrollSettings(
    framing: Framing,
    previews: ScrollPreviews,
    viewModel: EditorViewModel,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Switch(
            checked = framing.scrollMode != ScrollMode.OFF,
            onCheckedChange = viewModel::setScrollEnabled,
        )
        Text(
            text = stringResource(R.string.scroll_behavior),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (framing.scrollMode != ScrollMode.OFF) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PageEdge(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.page_first),
                preview = previews.start,
                aspect = previews.aspect,
                value = framing.scrollStartFraction,
                onChange = viewModel::setScrollLeft,
            )
            PageEdge(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.page_last),
                preview = previews.end,
                aspect = previews.aspect,
                value = (framing.scrollStartFraction + framing.scrollSpanFraction).coerceIn(0f, 1f),
                onChange = viewModel::setScrollRight,
            )
        }
    }
}

@Composable
private fun PageEdge(
    label: String,
    preview: Bitmap?,
    aspect: Float,
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall)
        Box(
            modifier = Modifier.fillMaxWidth().height(PAGE_EDGE_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            val image = preview?.asImageBitmap()
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(PAGE_EDGE_HEIGHT).aspectRatio(aspect),
                )
            }
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
        )
    }
}

@Composable
private fun ColorPalette(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PALETTE.forEach { color ->
            Box(
                modifier =
                    Modifier
                        .size(32.dp)
                        .background(Color(color), CircleShape)
                        .border(
                            width = if (color == selected) 3.dp else 1.dp,
                            color = MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        )
                        .clickable { onSelect(color) },
            )
        }
    }
}

private fun orderedKeys(state: EditorUiState): List<FramingKey> {
    val displays =
        listOf(DisplayTarget.COVER, DisplayTarget.INNER)
            .filter { display -> state.targets.any { it.target == display } }
            .ifEmpty { listOf(DisplayTarget.INNER) }
    return listOf(WallpaperSurface.LOCK, WallpaperSurface.HOME).flatMap { surface ->
        displays.map { display -> FramingKey(display, surface) }
    }
}

private fun aspectOf(
    state: EditorUiState,
    display: DisplayTarget,
): Float {
    val info = state.targets.firstOrNull { it.target == display }
    if (info == null || info.width <= 0 || info.height <= 0) return 0.462f
    return info.width.toFloat() / info.height
}

private fun surfaceLabel(surface: WallpaperSurface): Int =
    when (surface) {
        WallpaperSurface.HOME -> R.string.surface_home
        WallpaperSurface.LOCK -> R.string.surface_lock
    }

private fun displayTargetLabel(target: DisplayTarget): Int =
    when (target) {
        DisplayTarget.COVER -> R.string.display_front_short
        DisplayTarget.INNER -> R.string.display_inner_short
    }

private fun fitModeLabel(mode: FitMode): Int =
    when (mode) {
        FitMode.FILL -> R.string.fit_fill
        FitMode.FIT -> R.string.fit_fit
        FitMode.BACKGROUND_FILL -> R.string.fit_background
        FitMode.STRETCH -> R.string.fit_stretch
    }

private val PALETTE =
    listOf(
        0xFF000000.toInt(),
        0xFF1B1B1F.toInt(),
        0xFF381E72.toInt(),
        0xFF6750A4.toInt(),
        0xFF2E5E4E.toInt(),
        0xFF7A4E2D.toInt(),
        0xFF8C1D18.toInt(),
        0xFFB3261E.toInt(),
    )

private const val STRETCH_MIN = 0.1f
private const val STRETCH_MAX = 3f
private const val DOUBLE_TAP_WINDOW_MILLIS = 300L
private const val TAP_MAX_MILLIS = 300L
private val MIN_FINGER_DISTANCE = 28.dp
private val PAGE_EDGE_HEIGHT = 110.dp
