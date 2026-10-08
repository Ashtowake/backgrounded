package dev.backgrounded.ui.photopicker

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@Composable
fun PhotoPickerDialog(
    maximum: Int,
    onDismiss: () -> Unit,
    onSystemPicker: () -> Unit,
    onSelected: (List<Uri>) -> Unit,
    title: String = "Add images",
) {
    val viewModel: PhotoPickerViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val grid = rememberLazyGridState()
    var dragPoint by remember { mutableStateOf<Offset?>(null) }
    var gridHeight by remember { mutableStateOf(0) }
    var gridWidth by remember { mutableStateOf(100f) }
    var cellSize by remember { mutableStateOf(100f) }
    val density = LocalDensity.current.density
    val columns = ThumbnailGridSizing.columns(gridWidth, cellSize)
    val thumbnailSize = ThumbnailGridSizing.decodeSize((gridWidth * density / columns).toInt())
    val photoIndex =
        remember(state.items) {
            state.items.filterNot { it.directory }.mapIndexed { index, item -> item.uri.toString() to index }.toMap()
        }
    val latestIndex by rememberUpdatedState(photoIndex)

    fun hitIndex(point: Offset): Int? =
        grid.layoutInfo.visibleItemsInfo.firstOrNull {
            point.x >= it.offset.x && point.x < it.offset.x + it.size.width &&
                point.y >= it.offset.y && point.y < it.offset.y + it.size.height
        }?.key?.toString()?.let { latestIndex[it] }
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            it?.let(viewModel::chooseFolder)
        }
    val grantPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.refresh() }
    LaunchedEffect(Unit) { viewModel.open(maximum) }
    DisposableEffect(Unit) { onDispose { viewModel.close() } }
    LaunchedEffect(grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index, state.items.size, state.nextOffset) {
        if ((grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) >= state.items.size - 12) viewModel.more()
    }
    LaunchedEffect(dragPoint, state.items.size) {
        val point = dragPoint ?: return@LaunchedEffect
        while (true) {
            val edge = 100f
            val delta =
                when {
                    point.y < edge -> -24f
                    point.y > gridHeight - edge -> 24f
                    else -> return@LaunchedEffect
                }
            val moved = grid.scrollBy(delta)
            hitIndex(point)?.let(viewModel::dragTo)
            if (moved == 0f) return@LaunchedEffect
            delay(16)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close picker") }
                    Text("$title · ${state.selected.size}/$maximum", modifier = Modifier.weight(1f))
                    Button(enabled = state.selected.isNotEmpty(), onClick = {
                        onSelected(state.selected.map(Uri::parse))
                        onDismiss()
                    }) { Text("Add") }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = onSystemPicker) { Text("System picker") }
                    TextButton(onClick = { folderPicker.launch(null) }) { Text("Choose folder") }
                    if (!state.fullAccess) {
                        TextButton(onClick = {
                            val opened =
                                launchFileAccess {
                                    grantPicker.launch(
                                        Intent(
                                            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                } ||
                                    launchFileAccess {
                                        grantPicker.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                    }
                            if (!opened) viewModel.accessUnavailable()
                        }) { Text("Grant file access") }
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.fullAccess) {
                        FilterChip(selected = state.path.isEmpty(), onClick = {
                            viewModel.selectSource(null)
                        }, label = { Text("All photos") })
                    }
                    state.folders.forEach { folder ->
                        FilterChip(selected = state.path.firstOrNull()?.tree == folder.tree, onClick = {
                            viewModel.selectSource(folder)
                        }, label = { Text(folder.name) })
                    }
                }
                if (state.path.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = state.path.size > 1, onClick = viewModel::up) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Directory up")
                        }
                        Text(state.path.last().name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text("Hold and drag to select. Pinch to resize previews.", style = MaterialTheme.typography.bodySmall)
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!state.fullAccess && state.folders.isEmpty()) {
                    Text(
                        "Choose a folder or grant file access to browse photos.",
                    )
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().onSizeChanged {
                        gridHeight = it.height
                        gridWidth = it.width / density
                    }.pinchThumbnailGrid { zoom ->
                        dragPoint = null
                        viewModel.endDrag()
                        cellSize = ThumbnailGridSizing.clampSize(gridWidth, cellSize * zoom)
                    }
                        .pointerInput(Unit) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                        point ->
                                    hitIndex(point)?.let {
                                        viewModel.startDrag(it)
                                        dragPoint = point
                                    }
                                },
                                onDrag = { change, _ ->
                                    if (dragPoint != null) {
                                        change.consume()
                                        dragPoint = change.position
                                        hitIndex(change.position)?.let(viewModel::dragTo)
                                    }
                                },
                                onDragEnd = {
                                    dragPoint = null
                                    viewModel.endDrag()
                                },
                                onDragCancel = {
                                    dragPoint = null
                                    viewModel.endDrag()
                                },
                            )
                        },
                ) {
                    LazyVerticalGrid(
                        GridCells.Fixed(columns),
                        state = grid,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(state.items, key = { it.uri.toString() }) { item ->
                            PhotoTile(
                                item,
                                item.uri.toString() in state.selected,
                                viewModel,
                                thumbnailSize,
                                Modifier.animateItem(),
                            )
                        }
                    }
                    if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

private fun launchFileAccess(launch: () -> Unit): Boolean =
    try {
        launch()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

@Composable
private fun PhotoTile(
    item: BrowserItem,
    selected: Boolean,
    viewModel: PhotoPickerViewModel,
    thumbnailSize: Int,
    modifier: Modifier,
) {
    val action = { if (item.directory) viewModel.enter(item) else viewModel.toggle(item) }
    val image by remember(item, thumbnailSize) {
        if (item.directory) {
            kotlinx.coroutines.flow.MutableStateFlow<android.graphics.Bitmap?>(null)
        } else {
            viewModel.thumbnails.observe(item.thumbnailAsset(), thumbnailSize)
        }
    }.collectAsStateWithLifecycle()
    var readyImage by remember(item) { mutableStateOf<android.graphics.Bitmap?>(null) }
    SideEffect { if (image != null) readyImage = image }
    GalleryPreview(
        item.name,
        image ?: readyImage,
        modifier.fillMaxWidth().aspectRatio(1f).clickable(onClick = action),
        selected = if (item.directory) null else selected,
        onToggle = action,
        directory = item.directory,
    )
}
