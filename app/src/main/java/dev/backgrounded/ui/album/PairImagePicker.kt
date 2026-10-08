package dev.backgrounded.ui.album

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.ui.photopicker.GalleryPreview
import dev.backgrounded.ui.photopicker.ThumbnailGridSizing
import dev.backgrounded.ui.photopicker.pinchThumbnailGrid
import kotlinx.coroutines.delay

@Composable
internal fun PairImagePicker(
    surface: WallpaperSurface,
    viewModel: AlbumViewModel,
    onSelect: (Long) -> Unit,
    onAddNew: () -> Unit,
    onDismiss: () -> Unit,
) {
    val images by viewModel.images.collectAsStateWithLifecycle()
    val target = viewModel.currentDisplay()
    val aspect = viewModel.displayAspect(target)
    val density = LocalDensity.current.density
    var gridWidth by remember { mutableStateOf(100f) }
    var cellSize by remember { mutableStateOf(100f) }
    val columns = ThumbnailGridSizing.columns(gridWidth, cellSize)
    val previewHeight = ThumbnailGridSizing.composedHeight((gridWidth * density / columns / maxOf(1f, aspect)).toInt())
    var draggingAsset by remember { mutableStateOf<Long?>(null) }
    var dragPoint by remember { mutableStateOf<Offset?>(null) }
    var gridHeight by remember { mutableStateOf(0) }
    val grid = rememberLazyGridState()

    fun hitAsset(point: Offset): Long? =
        grid.layoutInfo.visibleItemsInfo.firstOrNull {
            point.x >= it.offset.x && point.x < it.offset.x + it.size.width &&
                point.y >= it.offset.y && point.y < it.offset.y + it.size.height
        }?.key as? Long
    LaunchedEffect(dragPoint) {
        val point = dragPoint ?: return@LaunchedEffect
        while (true) {
            val delta =
                when {
                    point.y < 100f -> -24f
                    point.y > gridHeight - 100f -> 24f
                    else -> return@LaunchedEffect
                }
            if (grid.scrollBy(delta) == 0f) return@LaunchedEffect
            hitAsset(point)?.let { draggingAsset = it }
            delay(16)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.9f).heightIn(max = 640.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (surface == WallpaperSurface.HOME) "Set home image" else "Set lock image",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text("Images in this album", style = MaterialTheme.typography.labelLarge)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = grid,
                    modifier =
                        Modifier.weight(1f, fill = false).heightIn(min = 120.dp)
                            .onSizeChanged {
                                gridWidth = it.width / density
                                gridHeight = it.height
                            }
                            .pinchThumbnailGrid {
                                draggingAsset = null
                                dragPoint = null
                                cellSize = ThumbnailGridSizing.clampSize(gridWidth, cellSize * it)
                            }
                            .pointerInput(Unit) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { point ->
                                        hitAsset(point)?.let {
                                            draggingAsset = it
                                            dragPoint = point
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        if (draggingAsset != null) {
                                            change.consume()
                                            dragPoint = change.position
                                            hitAsset(change.position)?.let { draggingAsset = it }
                                        }
                                    },
                                    onDragEnd = {
                                        val selected = draggingAsset
                                        draggingAsset = null
                                        dragPoint = null
                                        selected?.let(onSelect)
                                    },
                                    onDragCancel = {
                                        draggingAsset = null
                                        dragPoint = null
                                    },
                                )
                            },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(images, key = { it.id }) { image ->
                        AlbumImageTile(
                            image,
                            surface,
                            viewModel,
                            aspect,
                            previewHeight,
                            Modifier.animateItem(),
                            draggingAsset?.let { it == image.id },
                            onSelect,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = onAddNew) { Text("Add new image") }
                }
            }
        }
    }
}

@Composable
private fun AlbumImageTile(
    image: Background,
    surface: WallpaperSurface,
    viewModel: AlbumViewModel,
    aspect: Float,
    previewHeight: Int,
    modifier: Modifier,
    selected: Boolean?,
    onSelect: (Long) -> Unit,
) {
    val target = viewModel.currentDisplay()
    val preview by remember(image, surface, target, aspect, previewHeight) {
        viewModel.pickerPreview(image, surface, target, aspect, previewHeight)
    }.collectAsStateWithLifecycle()
    var readyPreview by remember(image, surface, target, aspect) { mutableStateOf<android.graphics.Bitmap?>(null) }
    SideEffect { if (preview != null) readyPreview = preview }
    GalleryPreview(
        image.displayName,
        preview ?: readyPreview,
        modifier.fillMaxWidth().aspectRatio(1f).clickable { onSelect(image.id) },
        selected = selected,
        onToggle = { onSelect(image.id) },
        contentScale = ContentScale.Fit,
    )
}
