package dev.backgrounded.domain.usecase

import android.content.Context
import androidx.room.Room
import dev.backgrounded.data.datastore.SettingsStore
import dev.backgrounded.data.db.BackgroundedDatabase
import dev.backgrounded.data.importer.ImageStore
import dev.backgrounded.data.repository.AlbumRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RebootAlbumGuardTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore(context)

    private fun withRepository(block: suspend (AlbumRepository) -> Unit) =
        runBlocking {
            val database =
                Room.inMemoryDatabaseBuilder(context, BackgroundedDatabase::class.java)
                    .allowMainThreadQueries().build()
            try {
                block(AlbumRepository(database, ImageStore(context)))
            } finally {
                database.close()
            }
        }

    private suspend fun enforce(
        repository: AlbumRepository,
        bootCount: Int,
        usable: Set<Long>,
    ): List<Long> {
        val attempts = mutableListOf<Long>()
        RebootAlbumGuard.enforce(settings, repository, bootCount) { albumId ->
            attempts += albumId
            (albumId in usable).also { if (it) settings.setActiveAlbum(albumId) }
        }
        return attempts
    }

    @Test
    fun hiddenAlbumIsReplacedOnlyAfterReboot() =
        withRepository { repository ->
            val visible = repository.createAlbum("Visible")
            val hidden = repository.createAlbum("Hidden")
            repository.setHidden(hidden, true)
            settings.setActiveAlbum(hidden)
            settings.setSeenBootCount(7)

            assertEquals(emptyList<Long>(), enforce(repository, bootCount = 7, usable = setOf(visible)))
            assertEquals(hidden, settings.settings.first().activeAlbumId)

            assertEquals(listOf(visible), enforce(repository, bootCount = 8, usable = setOf(visible)))
            assertEquals(visible, settings.settings.first().activeAlbumId)
            assertEquals(8, settings.seenBootCount())

            settings.setActiveAlbum(hidden)
            assertEquals(emptyList<Long>(), enforce(repository, bootCount = 8, usable = setOf(visible)))
            assertEquals(hidden, settings.settings.first().activeAlbumId)
        }

    @Test
    fun firstObservedBootIsNotAReboot() {
        assertFalse(RebootAlbumGuard.rebooted(seen = null, bootCount = 3))
        assertFalse(RebootAlbumGuard.rebooted(seen = 3, bootCount = 3))
        assertTrue(RebootAlbumGuard.rebooted(seen = 3, bootCount = 4))
    }

    @Test
    fun visibleAlbumSurvivesReboot() =
        withRepository { repository ->
            val visible = repository.createAlbum("Visible")
            settings.setActiveAlbum(visible)
            settings.setSeenBootCount(1)
            assertEquals(emptyList<Long>(), enforce(repository, bootCount = 2, usable = setOf(visible)))
            assertEquals(visible, settings.settings.first().activeAlbumId)
        }

    @Test
    fun unusableVisibleAlbumsAreSkippedAndNoneLeavesNoActiveAlbum() =
        withRepository { repository ->
            val empty = repository.createAlbum("Empty")
            val usable = repository.createAlbum("Usable")
            val hidden = repository.createAlbum("Hidden")
            repository.setHidden(hidden, true)
            settings.setActiveAlbum(hidden)
            settings.setSeenBootCount(1)
            assertEquals(listOf(empty, usable), enforce(repository, bootCount = 2, usable = setOf(usable)))
            assertEquals(usable, settings.settings.first().activeAlbumId)

            settings.setActiveAlbum(hidden)
            assertEquals(listOf(empty, usable), enforce(repository, bootCount = 3, usable = emptySet()))
            assertNull(settings.settings.first().activeAlbumId)
            assertNull(settings.settings.first().currentPairId)
        }

    @Test
    fun unknownBootCountChangesNothing() =
        withRepository { repository ->
            val hidden = repository.createAlbum("Hidden")
            repository.setHidden(hidden, true)
            settings.setActiveAlbum(hidden)
            settings.setSeenBootCount(1)
            enforce(repository, bootCount = RebootAlbumGuard.UNKNOWN, usable = emptySet())
            assertEquals(hidden, settings.settings.first().activeAlbumId)
            assertEquals(1, settings.seenBootCount())
        }
}
