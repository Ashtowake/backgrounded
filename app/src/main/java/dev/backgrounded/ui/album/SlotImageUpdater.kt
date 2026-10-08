package dev.backgrounded.ui.album

import android.net.Uri
import dev.backgrounded.core.security.EncryptedImageStore
import dev.backgrounded.data.datastore.SettingsStore
import dev.backgrounded.data.importer.ImageImporter
import dev.backgrounded.data.importer.ImportedImage
import dev.backgrounded.data.importer.ManagedFolderStore
import dev.backgrounded.data.importer.ManagedSourceMover
import dev.backgrounded.data.repository.AlbumRepository
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.SourceType
import dev.backgrounded.domain.model.WallpaperSurface
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Prepare and protect a new asset before publishing it in a wallpaper pair. */
class SlotImageUpdater
    @Inject
    constructor(
        private val repository: AlbumRepository,
        private val importer: ImageImporter,
        private val settings: SettingsStore,
        private val folders: ManagedFolderStore,
        private val mover: ManagedSourceMover,
        private val encryption: EncryptedImageStore,
    ) {
        suspend fun existingImage(
            albumId: Long,
            uri: Uri,
        ): Long? {
            val images = repository.observeAssets(albumId).first()
            images.firstOrNull { it.storageRef == uri.toString() }?.let { return it.id }
            val hash = importer.contentHash(uri) ?: error("Could not read selected image")
            return images.firstOrNull { it.sha256 == hash }?.id
        }

        @Suppress("ReturnCount") // Each preparation stage can fail without changing the pair or deleting safe copies.
        suspend fun update(
            albumId: Long,
            pairId: Long,
            surface: WallpaperSurface,
            uri: Uri,
            moveOriginal: Boolean,
            sourceFolder: Uri?,
        ): String? {
            val pair = repository.getPair(pairId)
            val album = repository.getAlbum(albumId)
            if (pair?.albumId != albumId || album == null) return "Wallpaper pair is no longer available"
            if (moveOriginal && !album.isHidden) return "Album is no longer hidden; original was not moved"
            val imported = importer.import(uri) ?: return "Could not import selected image"
            val preferences = settings.settings.first()
            val assetId = repository.addStandaloneAsset(albumId, imported.toAsset(albumId, preferences.lockDimDefault))
            if (album.isHidden && preferences.encryptHidden && !encryption.encryptAsset(assetId)) {
                return "Could not encrypt the new image; original and pair are unchanged"
            }
            if (moveOriginal) {
                if (repository.getAlbum(albumId)?.isHidden != true) {
                    return "Album is no longer hidden; original was not moved"
                }
                val moved =
                    if (sourceFolder == null) {
                        mover.moveAssetFromFullAccess(assetId)
                    } else {
                        folders.grant(sourceFolder) && mover.moveAssetFromFolder(assetId, sourceFolder)
                    }
                if (!moved) {
                    return "Could not move the original. A safe copy is retained in the album; pair is unchanged."
                }
            }
            if (!repository.setPairExistingImage(pairId, surface, assetId)) {
                return "Wallpaper pair is no longer available; the image is retained in the album"
            }
            return null
        }

        private fun ImportedImage.toAsset(
            albumId: Long,
            dim: Boolean,
        ): Background =
            Background(
                id = 0, albumId = albumId, sourceType = SourceType.IMPORT, storageRef = filePath,
                displayName = displayName, sha256 = sha256, width = width, height = height,
                dimForLock = dim, sortIndex = 0, addedAt = System.currentTimeMillis(),
                framings =
                    Background.defaultFramings().mapValues {
                        it.value.copy(
                            rotationDegrees = orientationDegrees,
                        )
                    },
            )
    }
