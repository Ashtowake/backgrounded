package dev.backgrounded.core.image

import android.graphics.Bitmap
import dev.backgrounded.core.di.ApplicationScope
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.render.BitmapLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ThumbnailCache
    @Inject
    constructor(
        private val bitmapLoader: BitmapLoader,
        private val memory: ImageMemoryBudget,
        private val vault: dev.backgrounded.core.security.PinVault,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        @OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
        private class Entry(
            val background: Background,
            val size: Int,
            val onSubscribe: (Entry) -> Unit,
            val image: MutableStateFlow<Bitmap?> = MutableStateFlow(null),
        ) : StateFlow<Bitmap?> by image {
            var loading = false
            var failedAt = 0L

            override suspend fun collect(collector: FlowCollector<Bitmap?>): Nothing =
                image.onSubscription { onSubscribe(this@Entry) }.collect(collector)
        }

        private val live = mutableListOf<java.lang.ref.WeakReference<Entry>>()
        private var pending = 0

        private val entries =
            PreviewEntryStore<String, Entry>(
                memory.previewCacheBytes,
                { it.image.value?.allocationByteCount?.toLong() ?: 0 },
                { it.loading },
            )
        private val mutableVersion = MutableStateFlow(0)
        val version: StateFlow<Int> = mutableVersion.asStateFlow()
        private var epoch = 0L

        init {
            scope.launch {
                vault.unlockedState.collect { evictAll() }
            }
        }

        @Synchronized
        fun observe(
            background: Background,
            size: Int,
        ): StateFlow<Bitmap?> {
            val key = "${background.id}:${background.sourceType}:${background.storageRef}:${background.sha256}:$size"
            val entry =
                entries.getOrPut(key) {
                    Entry(background, size, ::subscribed).also { live.add(java.lang.ref.WeakReference(it)) }
                }
            live.removeAll { it.get() == null }
            request(entry)
            trim()
            return entry
        }

        @Synchronized
        private fun subscribed(entry: Entry) {
            request(entry)
        }

        @Suppress("TooGenericExceptionCaught", "SwallowedException")
        private fun request(entry: Entry) {
            if (entry.loading || entry.image.value != null) return
            if (entry.failedAt != 0L && android.os.SystemClock.elapsedRealtime() - entry.failedAt < 60000) return
            if (pending >= MAX_PENDING) return
            pending++
            entry.loading = true
            val generation = epoch
            scope.launch(Dispatchers.IO) {
                var image: Bitmap? = null
                try {
                    image = bitmapLoader.decodeGalleryThumbnail(entry.background, entry.size)
                } catch (
                    cancelled: kotlinx.coroutines.CancellationException,
                ) {
                    throw cancelled
                } catch (failure: Exception) {
                    image = null
                } finally {
                    synchronized(this@ThumbnailCache) {
                        pending--
                        entry.loading = false
                        if (generation == epoch) {
                            entry.image.value = image
                            if (image == null) entry.failedAt = android.os.SystemClock.elapsedRealtime()
                        } else if (entry.image.subscriptionCount.value > 0) {
                            request(entry)
                        }
                        trim()
                        live.mapNotNull { it.get() }.filter { it.image.subscriptionCount.value > 0 }.forEach(::request)
                    }
                }
            }
        }

        fun get(
            background: Background,
            size: Int,
        ): Bitmap? = observe(background, size).value

        @Synchronized
        fun evictAll() {
            bitmapLoader.clearFailures()
            epoch++
            entries.clear()
            live.removeAll { it.get() == null }
            live.mapNotNull { it.get() }.filter { it.image.value == null }.forEach {
                it.failedAt = 0
                request(it)
            }
            mutableVersion.update { it + 1 }
        }

        private fun trim() {
            entries.trim()
        }

        private companion object {
            const val MAX_PENDING = 8
        }
    }
