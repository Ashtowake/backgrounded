package dev.backgrounded.core.image

import dev.backgrounded.core.di.ApplicationScope
import dev.backgrounded.core.display.DisplayRepository
import dev.backgrounded.core.security.PinVault
import dev.backgrounded.data.datastore.SettingsStore
import dev.backgrounded.data.repository.AlbumRepository
import dev.backgrounded.domain.model.Background
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Unlock initiates bounded preview preparation independently of any gallery being open. */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("LongParameterList", "TooGenericExceptionCaught", "SwallowedException")
class HiddenPreviewWarmer
    @Inject
    constructor(
        vault: PinVault,
        albums: AlbumRepository,
        displays: DisplayRepository,
        previews: HiddenPreviewCache,
        composed: ComposedPreviewCache,
        settings: SettingsStore,
        @ApplicationScope scope: CoroutineScope,
    ) {
        init {
            scope.launch {
                vault.unlockedState.collectLatest { unlocked ->
                    try {
                        previews.begin(unlocked)
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        return@collectLatest
                    }
                    if (!unlocked) return@collectLatest
                    albums.observeAlbums().map { list -> list.filter { it.isHidden }.map { it.id } }
                        .distinctUntilChanged().flatMapLatest { ids ->
                            if (ids.isEmpty()) {
                                flowOf(emptyList<Background>())
                            } else {
                                combine(ids.map(albums::observeAssets)) { it.flatMap { assets -> assets } }
                            }
                        }.collectLatest { assets ->
                            val targets =
                                withContext(Dispatchers.Main.immediate) {
                                    val active = displays.activeTarget()
                                    displays.targets().sortedBy { it.target != active }
                                }
                            val activeAlbum = settings.settings.first().activeAlbumId
                            for (asset in assets.sortedBy { it.albumId != activeAlbum }) {
                                try {
                                    previews.prepare(asset, targets)
                                    for (target in targets) {
                                        val aspect =
                                            if (target.height > 0) {
                                                target.width.toFloat() / target.height
                                            } else {
                                                0.96f
                                            }
                                        dev.backgrounded.domain.model.WallpaperSurface.entries.forEach { surface ->
                                            composed.prefetchHidden(asset, surface, target.target, aspect)
                                        }
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: OutOfMemoryError) {
                                    // Retain usable previews; never retry failed warm-ups in a tight loop.
                                } catch (_: Exception) {
                                    // A failed warm-up leaves normal on-demand decoding available.
                                }
                            }
                        }
                }
            }
        }
    }
