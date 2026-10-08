package dev.backgrounded.ui.photopicker

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class BrowserFolder(val tree: Uri, val id: String, val name: String)

data class BrowserItem(val uri: Uri, val name: String, val directory: Boolean, val modified: Long, val size: Long) {
    fun thumbnailAsset(): Background =
        Background(
            id = -uri.toString().hashCode().toLong(), albumId = 0, sourceType = SourceType.SAF_LINK,
            storageRef = uri.toString(), displayName = name, sha256 = "picker:$modified:$size",
            width = 1, height = 1, dimForLock = false, sortIndex = 0, addedAt = modified,
            framings = Background.defaultFramings(),
        )
}

data class BrowserPage(val items: List<BrowserItem>, val nextOffset: Int?)

@Singleton
class PhotoBrowser
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun page(
            folder: BrowserFolder?,
            offset: Int,
        ): BrowserPage =
            withContext(Dispatchers.IO) {
                if (folder == null) mediaPage(offset) else documentPage(folder, offset)
            }

        private suspend fun mediaPage(offset: Int): BrowserPage {
            check(Environment.isExternalStorageManager()) { "File access is not granted" }
            val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val args =
                Bundle().apply {
                    putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, PAGE_SIZE + 1)
                    putInt(android.content.ContentResolver.QUERY_ARG_OFFSET, offset)
                    putStringArray(
                        android.content.ContentResolver.QUERY_ARG_SORT_COLUMNS,
                        arrayOf(MediaStore.Images.Media._ID),
                    )
                    putInt(
                        android.content.ContentResolver.QUERY_ARG_SORT_DIRECTION,
                        android.content.ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
                    )
                    putString(
                        android.content.ContentResolver.QUERY_ARG_SQL_SELECTION,
                        "is_pending = 0 AND is_trashed = 0",
                    )
                }
            val columns = arrayOf("_id", "_display_name", "date_modified", "_size")
            val cursor = context.contentResolver.query(base, columns, args, null) ?: error("Images unavailable")
            val items = mutableListOf<BrowserItem>()
            var more = false
            cursor.use {
                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (items.size == PAGE_SIZE) {
                        more = true
                        break
                    }
                    items.add(
                        BrowserItem(
                            ContentUris.withAppendedId(base, it.getLong(0)),
                            it.getString(1).orEmpty(),
                            false,
                            it.getLong(2),
                            it.getLong(3),
                        ),
                    )
                }
            }
            return BrowserPage(items, if (more) offset + PAGE_SIZE else null)
        }

        private suspend fun documentPage(
            folder: BrowserFolder,
            offset: Int,
        ): BrowserPage {
            val base = DocumentsContract.buildChildDocumentsUriUsingTree(folder.tree, folder.id)
            val columns =
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_SIZE,
                )
            val cursor = context.contentResolver.query(base, columns, null, null, null) ?: error("Folder unavailable")
            val items = mutableListOf<BrowserItem>()
            var rows = 0
            var more = false
            cursor.use {
                if (offset > 0) it.moveToPosition(offset - 1)
                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    if (rows++ == PAGE_SIZE) {
                        more = true
                        break
                    }
                    val mime = it.getString(2).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR || mime.startsWith("image/")) {
                        items.add(
                            BrowserItem(
                                DocumentsContract.buildDocumentUriUsingTree(folder.tree, it.getString(0)),
                                it.getString(1).orEmpty(),
                                mime == DocumentsContract.Document.MIME_TYPE_DIR,
                                if (it.isNull(3)) 0 else it.getLong(3),
                                if (it.isNull(4)) 0 else it.getLong(4),
                            ),
                        )
                    }
                }
            }
            return BrowserPage(items, if (more) offset + PAGE_SIZE else null)
        }

        private companion object {
            const val PAGE_SIZE = 200
        }
    }
