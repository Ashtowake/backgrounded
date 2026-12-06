package dev.backgrounded.domain.usecase

import android.content.Context
import android.provider.Settings.Global
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.backgrounded.data.datastore.SettingsStore
import dev.backgrounded.data.repository.AlbumRepository
import dev.backgrounded.domain.model.Trigger
import dev.backgrounded.domain.rotation.RotationResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A hidden album stays active only within the boot in which the user selected it.
 * The first process start after a reboot replaces it with a visible album.
 */
@Singleton
class RebootAlbumGuard
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settingsStore: SettingsStore,
        private val albumRepository: AlbumRepository,
        private val applyNextBackground: ApplyNextBackground,
    ) {
        private val mutex = Mutex()
        private var checked = false

        suspend fun enforce() =
            mutex.withLock {
                if (checked) return@withLock
                val bootCount = Global.getInt(context.contentResolver, Global.BOOT_COUNT, UNKNOWN)
                enforce(settingsStore, albumRepository, bootCount) { albumId ->
                    applyNextBackground.execute(Trigger.ALBUM_SWITCH, albumIdOverride = albumId) ==
                        RotationResult.Applied
                }
                checked = true
            }

        companion object {
            const val UNKNOWN = -1

            /** The first observed boot only records its count: an app update is not a reboot. */
            fun rebooted(
                seen: Int?,
                bootCount: Int,
            ): Boolean = seen != null && seen != bootCount

            suspend fun enforce(
                settingsStore: SettingsStore,
                albumRepository: AlbumRepository,
                bootCount: Int,
                switchTo: suspend (Long) -> Boolean,
            ) {
                if (bootCount == UNKNOWN) return
                val seen = settingsStore.seenBootCount()
                if (seen == bootCount) return
                if (rebooted(seen, bootCount)) leaveHiddenAlbum(settingsStore, albumRepository, switchTo)
                settingsStore.setSeenBootCount(bootCount)
            }

            private suspend fun leaveHiddenAlbum(
                settingsStore: SettingsStore,
                albumRepository: AlbumRepository,
                switchTo: suspend (Long) -> Boolean,
            ) {
                val activeId = settingsStore.settings.first().activeAlbumId ?: return
                if (albumRepository.getAlbum(activeId)?.isHidden != true) return
                val visible = albumRepository.observeAlbums().first().filter { !it.isHidden }
                val candidates = visible.sortedByDescending { it.rotationEnabled }
                if (candidates.any { switchTo(it.id) }) return
                settingsStore.commitPlayback(
                    albumId = null,
                    pairId = null,
                    changedAt = 0L,
                    paused = settingsStore.settings.first().rotationPaused,
                )
            }
        }
    }
