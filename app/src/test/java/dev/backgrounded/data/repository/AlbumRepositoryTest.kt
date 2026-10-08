package dev.backgrounded.data.repository

import android.content.Context
import androidx.room.Room
import dev.backgrounded.data.db.BackgroundedDatabase
import dev.backgrounded.data.db.EncryptedAssetEntity
import dev.backgrounded.data.db.ManagedSourceEntity
import dev.backgrounded.data.db.OperationJournalEntity
import dev.backgrounded.data.importer.ImageStore
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.DisplayTarget
import dev.backgrounded.domain.model.FitMode
import dev.backgrounded.domain.model.FramingKey
import dev.backgrounded.domain.model.SourceType
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.ui.albums.AlbumsUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AlbumRepositoryTest {
    @Test
    fun `deleting active album requests replacement and selecting another resolves it`() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries().build()
            try {
                val repository = AlbumRepository(database, ImageStore(context))
                val active = repository.createAlbum("Active")
                val other = repository.createAlbum("Other")
                val replacement = repository.createAlbum("Replacement")
                assertTrue(repository.deleteAlbum(other))
                val before = AlbumsUiState(repository.observeAlbums().first(), activeAlbumId = active)
                assertFalse(before.needsActiveSelection)

                assertTrue(repository.deleteAlbum(active))
                val after = AlbumsUiState(repository.observeAlbums().first(), activeAlbumId = active)
                assertTrue(after.needsActiveSelection)
                assertEquals(listOf(replacement), after.visibleAlbums.map { it.id })
                assertFalse(after.copy(activeAlbumId = replacement).needsActiveSelection)
                assertFalse(after.copy(activeAlbumId = null).needsActiveSelection)
            } finally {
                database.close()
            }
        }

    @Test
    fun `crossfade settings are independent for each album`() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val repository = AlbumRepository(database, ImageStore(context))
                val first = repository.createAlbum("First")
                val second = repository.createAlbum("Second")
                repository.setCrossfade(first, false, 1200)
                repository.setCrossfade(second, true, 2500)

                assertEquals(false, repository.getAlbum(first)!!.crossfadeEnabled)
                assertEquals(1200, repository.getAlbum(first)!!.crossfadeDurationMs)
                assertEquals(true, repository.getAlbum(second)!!.crossfadeEnabled)
                assertEquals(2500, repository.getAlbum(second)!!.crossfadeDurationMs)
            } finally {
                database.close()
            }
        }

    @Test
    fun `albums and pairs round trip`() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val repository = AlbumRepository(database, ImageStore(context))
                val albumId = repository.createAlbum("Test album")
                val pairId = repository.addPair(albumId, background(albumId))

                val albums = repository.observeAlbums().first()
                assertEquals(1, albums.size)
                assertEquals("Test album", albums.first().name)

                val pairs = repository.pairsFor(albumId)
                assertEquals(1, pairs.size)
                assertEquals(pairId, pairs.first().id)
                assertEquals(
                    FitMode.FILL,
                    pairs.first().home.framingFor(DisplayTarget.INNER, WallpaperSurface.HOME).fitMode,
                )
                assertEquals(
                    FitMode.FILL,
                    pairs.first().lock.framingFor(DisplayTarget.COVER, WallpaperSurface.LOCK).fitMode,
                )

                val stored = repository.getPair(pairId)
                assertNotNull(stored)
                val key = FramingKey(DisplayTarget.INNER, WallpaperSurface.HOME)
                val updatedFraming =
                    stored!!.home.framingFor(DisplayTarget.INNER, WallpaperSurface.HOME)
                        .copy(zoom = 2f)
                repository.updateAsset(
                    stored.home.copy(framings = stored.home.framings + (key to updatedFraming)),
                )
                assertEquals(
                    2f,
                    repository.getPair(pairId)!!
                        .home
                        .framingFor(DisplayTarget.INNER, WallpaperSurface.HOME)
                        .zoom,
                    0.0001f,
                )

                repository.updateRotationState(albumId, pairId, changedAt = 42L, shuffleBag = listOf(pairId))
                val album = repository.getAlbum(albumId)
                assertNotNull(album)
                assertEquals(pairId, album!!.lastAppliedPairId)
                assertEquals(42L, album.lastChangedAt)
            } finally {
                database.close()
            }
        }

    @Test
    fun `hiding an album keeps it in the list with the flag`() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val repository = AlbumRepository(database, ImageStore(context))
                val albumId = repository.createAlbum("Hidden")
                repository.setHidden(albumId, true)
                assertEquals(true, repository.getAlbum(albumId)?.isHidden)
            } finally {
                database.close()
            }
        }

    @Test
    fun `reordering pairs changes the rotation list order`() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries().build()
            try {
                val repository = AlbumRepository(database, ImageStore(context))
                val albumId = repository.createAlbum("Order")
                val first = repository.addPair(albumId, background(albumId).copy(displayName = "first"))
                val second = repository.addPair(albumId, background(albumId).copy(displayName = "second"))
                val third = repository.addPair(albumId, background(albumId).copy(displayName = "third"))

                repository.reorderPairs(listOf(third, first, second))

                assertEquals(listOf(third, first, second), repository.pairsFor(albumId).map { it.id })
            } finally {
                database.close()
            }
        }

    @Test fun `reusing protected hidden images preserves their records after both pair slots change`() =
        runBlocking {
            withFixture { db, repository ->
                val album = repository.createAlbum("Hidden")
                repository.setHidden(album, true)
                val pair =
                    repository.addPair(
                        album,
                        background(album).copy(sourceType = SourceType.ENCRYPTED_IMPORT),
                    )
                val old = repository.getPair(pair)!!.home.id
                db.managedSourceDao().upsert(
                    ManagedSourceEntity(old, "tree", "document", "original.jpg", "hash", "MOVED"),
                )
                db.encryptedAssetDao().upsert(EncryptedAssetEntity(old, 2, byteArrayOf(1), byteArrayOf(2)))
                db.hardeningDao().recordOperation(
                    OperationJournalEntity(
                        "pending-test", "RESTORE", "READY", old, "source", "destination", "hash", null, null, 1L,
                    ),
                )
                val chosen = repository.addStandaloneAsset(album, background(album).copy(displayName = "chosen.jpg"))
                assertTrue(repository.setPairExistingImage(pair, WallpaperSurface.HOME, chosen))
                assertTrue(repository.setPairExistingImage(pair, WallpaperSurface.LOCK, chosen))
                assertEquals(chosen, repository.getPair(pair)!!.home.id)
                assertEquals(chosen, repository.getPair(pair)!!.lock.id)
                assertNotNull(repository.getAsset(old))
                assertEquals("original.jpg", db.managedSourceDao().get(old)?.originalName)
                assertNotNull(db.encryptedAssetDao().get(old))
                assertEquals(1, db.hardeningDao().operationsForAsset(old))
                assertEquals(1, repository.pairsFor(album).size)
            }
        }

    @Test fun `pair image selection rejects images outside its album or missing IDs`() =
        runBlocking {
            withFixture { _, repository ->
                val album = repository.createAlbum("One")
                val other = repository.createAlbum("Other")
                val pair = repository.addPair(album, background(album))
                val before = repository.getPair(pair)
                val outside = repository.addStandaloneAsset(other, background(other))
                assertFalse(repository.setPairExistingImage(pair, WallpaperSurface.HOME, outside))
                assertFalse(repository.setPairExistingImage(pair, WallpaperSurface.LOCK, Long.MAX_VALUE))
                assertEquals(before, repository.getPair(pair))
            }
        }

    @Test fun `new slot imports do not create pairs or delete the previously added images`() =
        runBlocking {
            withFixture { _, repository ->
                val album = repository.createAlbum("Album")
                val pair = repository.addPair(album, background(album))
                val old = repository.getPair(pair)!!.home.id
                assertTrue(
                    repository.setPairImage(pair, WallpaperSurface.HOME, background(album).copy(displayName = "home")),
                )
                assertTrue(
                    repository.setPairImage(pair, WallpaperSurface.LOCK, background(album).copy(displayName = "lock")),
                )
                assertNotNull(repository.getAsset(old))
                assertEquals(3, repository.observeAssets(album).first().size)
                assertEquals(1, repository.pairsFor(album).size)
            }
        }

    private suspend fun withFixture(block: suspend (BackgroundedDatabase, AlbumRepository) -> Unit) {
        val context: Context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java).build()
        try {
            block(db, AlbumRepository(db, ImageStore(context)))
        } finally {
            db.close()
        }
    }

    private fun background(albumId: Long): Background =
        Background(
            id = 0,
            albumId = albumId,
            sourceType = SourceType.IMPORT,
            storageRef = "unused",
            displayName = "image.jpg",
            sha256 = "hash",
            width = 100,
            height = 200,
            dimForLock = true,
            sortIndex = 0,
            addedAt = 1L,
            framings = Background.defaultFramings(),
        )
}
