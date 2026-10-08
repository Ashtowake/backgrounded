package dev.backgrounded.ui.photopicker

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.backgrounded.core.image.ThumbnailCache
import dev.backgrounded.data.importer.ManagedFolderStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PhotoPickerState(
    val items: List<BrowserItem> = emptyList(),
    val selected: Set<String> = emptySet(),
    val folders: List<BrowserFolder> = emptyList(),
    val path: List<BrowserFolder> = emptyList(),
    val fullAccess: Boolean = false,
    val loading: Boolean = false,
    val nextOffset: Int? = null,
    val error: String? = null,
)

@HiltViewModel
class PhotoPickerViewModel
    @Inject
    constructor(
        private val browser: PhotoBrowser,
        private val grants: ManagedFolderStore,
        val thumbnails: ThumbnailCache,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(PhotoPickerState())
        val state = mutableState.asStateFlow()
        private var job: Job? = null
        private var generation = 0L
        private var dragOriginal = emptySet<String>()
        private var dragAnchor = -1
        private var dragSelecting = true
        private var maximum = 100

        fun open(maxItems: Int) {
            maximum = maxItems
            mutableState.update { it.copy(selected = emptySet()) }
            refresh()
        }

        fun close() {
            generation++
            job?.cancel()
            endDrag()
        }

        fun accessUnavailable() {
            mutableState.update {
                it.copy(error = "File-access settings unavailable. Choose a folder or use the system picker.")
            }
        }

        fun refresh() {
            val folders =
                grants.folders.value.map { ref ->
                    val tree = Uri.parse(ref)
                    val id = DocumentsContract.getTreeDocumentId(tree)
                    BrowserFolder(tree, id, id.substringAfterLast('/').substringAfter(':').ifBlank { "Folder" })
                }
            val full = Environment.isExternalStorageManager()
            val path =
                state.value.path.ifEmpty {
                    if (!full && folders.isNotEmpty()) {
                        listOf(
                            folders.first(),
                        )
                    } else {
                        emptyList()
                    }
                }
            mutableState.update { it.copy(fullAccess = full, folders = folders, path = path) }
            load(reset = true)
        }

        fun chooseFolder(uri: Uri) {
            if (!grants.grant(uri) && !grants.grantRead(uri)) {
                mutableState.update { it.copy(error = "Could not retain access to this folder") }
                return
            }
            val id = DocumentsContract.getTreeDocumentId(uri)
            selectSource(BrowserFolder(uri, id, id.substringAfterLast('/').substringAfter(':').ifBlank { "Folder" }))
            refresh()
        }

        fun selectSource(folder: BrowserFolder?) {
            endDrag()
            mutableState.update { it.copy(path = listOfNotNull(folder)) }
            load(reset = true)
        }

        fun enter(item: BrowserItem) {
            val tree = state.value.path.lastOrNull()?.tree ?: return
            mutableState.update {
                it.copy(path = it.path + BrowserFolder(tree, DocumentsContract.getDocumentId(item.uri), item.name))
            }
            load(reset = true)
        }

        fun up() {
            mutableState.update { it.copy(path = it.path.dropLast(1)) }
            load(reset = true)
        }

        fun more() {
            if (!state.value.loading && state.value.nextOffset != null) load(reset = false)
        }

        fun toggle(item: BrowserItem) {
            val id = item.uri.toString()
            mutableState.update {
                it.copy(
                    selected =
                        if (id in it.selected) {
                            it.selected - id
                        } else if (maximum == 1) {
                            setOf(id)
                        } else if (it.selected.size < maximum) {
                            it.selected + id
                        } else {
                            it.selected
                        },
                )
            }
        }

        fun startDrag(index: Int) {
            val items = state.value.items.filterNot { it.directory }
            if (index !in items.indices) return
            dragOriginal = state.value.selected
            dragSelecting = items[index].uri.toString() !in dragOriginal
            dragAnchor = index
            dragTo(index)
        }

        fun dragTo(index: Int) {
            val ids = state.value.items.filterNot { it.directory }.map { it.uri.toString() }
            val selected = DragSelection.update(ids, dragOriginal, dragAnchor, index, dragSelecting, maximum)
            mutableState.update { it.copy(selected = selected) }
        }

        fun endDrag() {
            dragAnchor = -1
            dragOriginal = emptySet()
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException") // Provider failures are reported in the picker.
        private fun load(reset: Boolean) {
            job?.cancel()
            val epoch = ++generation
            val snapshot = state.value
            val offset = if (reset) 0 else snapshot.nextOffset ?: return
            if (snapshot.path.isEmpty() && !snapshot.fullAccess) {
                mutableState.update { it.copy(items = emptyList(), loading = false, nextOffset = null) }
                return
            }
            mutableState.update { it.copy(loading = true, error = null, items = if (reset) emptyList() else it.items) }
            job =
                viewModelScope.launch {
                    try {
                        val page = browser.page(snapshot.path.lastOrNull(), offset)
                        if (generation == epoch) {
                            mutableState.update {
                                it.copy(
                                    items =
                                        ((if (reset) emptyList() else it.items) + page.items).distinctBy {
                                                item ->
                                            item.uri
                                        },
                                    loading = false, nextOffset = page.nextOffset,
                                )
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        if (generation == epoch) {
                            mutableState.update {
                                it.copy(
                                    loading = false,
                                    error = "Could not read photos. Grant access again or use the system picker.",
                                )
                            }
                        }
                    }
                }
        }
    }
