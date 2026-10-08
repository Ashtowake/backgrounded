package dev.backgrounded.core.image

import android.graphics.Bitmap
import dev.backgrounded.core.di.ApplicationScope
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.DisplayTarget
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.domain.render.BackgroundRenderer
import dev.backgrounded.domain.render.BitmapLoader
import dev.backgrounded.domain.render.ScrollGeometry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ComposedPreviewCache
    @Inject
    constructor(
        private val loader: BitmapLoader,
        private val renderer: BackgroundRenderer,
        private val memory: ImageMemoryBudget,
        private val thumbnails: ThumbnailCache,
        private val hiddenPreviews: HiddenPreviewCache,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private data class Key(
            val background: Background,
            val surface: WallpaperSurface,
            val target: DisplayTarget,
            val aspect: Float,
            val width: Int,
            val height: Int,
        )

        @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
        private class Entry(
            val key: Key,
            val onSubscribe: (Entry) -> Unit,
            val onUnsubscribe: (Entry) -> Unit,
            val state: MutableStateFlow<Bitmap?> = MutableStateFlow(null),
        ) :
            StateFlow<Bitmap?> by state {
            var loading = false
            var job: Job? = null
            var failedAt = 0L

            override suspend fun collect(collector: FlowCollector<Bitmap?>): Nothing {
                try {
                    state.onSubscription { onSubscribe(this@Entry) }.collect(collector)
                } finally {
                    onUnsubscribe(this)
                }
            }
        }

        private val entries =
            PreviewEntryStore<Key, Entry>(
                memory.previewCacheBytes,
                { it.state.value?.allocationByteCount?.toLong() ?: 0 },
                { it.loading || it.state.subscriptionCount.value > 0 },
            )
        private val live = mutableListOf<WeakReference<Entry>>()
        private val worker = Semaphore(1)
        private var epoch = 0L
        private var pending = 0

        init {
            scope.launch {
                var first = true
                thumbnails.version.collect {
                    if (first) {
                        first = false
                        return@collect
                    }
                    synchronized(this@ComposedPreviewCache) {
                        epoch++
                        entries.clear()
                        live.removeAll { it.get() == null }
                        live.mapNotNull { it.get() }.filter {
                            it.state.value == null && it.state.subscriptionCount.value > 0
                        }.forEach {
                            it.failedAt = 0
                            request(it)
                        }
                    }
                }
            }
        }

        @Synchronized
        fun observe(
            background: Background,
            surface: WallpaperSurface,
            target: DisplayTarget,
            aspect: Float,
            previewHeight: Int = 256,
        ): StateFlow<Bitmap?> {
            val height = previewHeight.coerceIn(256, 2048)
            val width = height * aspect
            val scale = minOf(1f, 2048f / maxOf(width, height.toFloat()))
            val key =
                Key(
                    background,
                    surface,
                    target,
                    aspect,
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                )
            val entry =
                entries.getOrPut(key) {
                    Entry(key, ::subscribed, ::unsubscribed).also { live.add(WeakReference(it)) }
                }
            live.removeAll { it.get() == null }
            trim()
            return entry
        }

        @Synchronized
        private fun subscribed(entry: Entry) {
            entries.touch(entry.key)
            request(entry)
        }

        @Synchronized
        private fun unsubscribed(entry: Entry) {
            if (entry.state.subscriptionCount.value > 0) return
            entries.touch(entry.key)
            entry.job?.cancel()
            trim()
        }

        @Synchronized
        fun prefetchHidden(
            background: Background,
            surface: WallpaperSurface,
            target: DisplayTarget,
            aspect: Float,
        ) {
            request(observe(background, surface, target, aspect) as Entry)
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.DelicateCoroutinesApi::class)
        private fun request(entry: Entry) {
            if (entry.loading || entry.state.value != null) return
            if (entry.failedAt != 0L && android.os.SystemClock.elapsedRealtime() - entry.failedAt < 60000) return
            if (pending >= MAX_PENDING) return
            pending++
            entry.loading = true
            val generation = epoch
            // Atomic start guarantees queue accounting is released even if cancelled before dispatch.
            entry.job =
                scope.launch(Dispatchers.Default, start = CoroutineStart.ATOMIC) {
                    var source: Bitmap? = null
                    var preview: Bitmap? = null
                    var completed = false
                    try {
                        worker.withPermit {
                            if (generation != epoch) return@withPermit
                            val key = entry.key
                            preview =
                                hiddenPreviews.read(
                                    key.background, key.surface, key.target, key.aspect, key.width, key.height,
                                )
                            if (preview != null) return@withPermit
                            source = loader.decodeThumbnail(key.background, maxOf(512, key.width, key.height))
                                ?: return@withPermit
                            val framing = key.background.framingFor(key.target, key.surface)
                            preview =
                                renderer.renderWindow(
                                    framing, requireNotNull(source),
                                    BackgroundRenderer.Viewport(
                                        key.width,
                                        key.height,
                                    ),
                                    ScrollGeometry.scrollFor(
                                        framing,
                                        key.width,
                                    ),
                                    0.5f, key.background.dimForLock && key.surface == WallpaperSurface.LOCK,
                                    key.surface == WallpaperSurface.HOME,
                                )
                        }
                        currentCoroutineContext().ensureActive()
                        completed = true
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (failure: OutOfMemoryError) {
                        preview = null
                        completed = true
                    } catch (failure: Exception) {
                        preview = null
                        completed = true
                    } finally {
                        source?.recycle()
                        synchronized(this@ComposedPreviewCache) {
                            pending--
                            entry.loading = false
                            entry.job = null
                            if (generation == epoch && completed) {
                                entry.state.value = preview
                                if (preview == null) entry.failedAt = android.os.SystemClock.elapsedRealtime()
                                entries.touch(entry.key)
                            } else {
                                preview?.recycle()
                            }
                            trim()
                            live.mapNotNull { it.get() }
                                .filter { it.state.subscriptionCount.value > 0 }.forEach(::request)
                        }
                    }
                }
        }

        private fun trim() {
            entries.trim()
        }

        private companion object {
            const val MAX_PENDING = 8
        }
    }
