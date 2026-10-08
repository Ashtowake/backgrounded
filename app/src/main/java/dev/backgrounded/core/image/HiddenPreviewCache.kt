package dev.backgrounded.core.image

import android.content.Context
import android.graphics.Bitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.backgrounded.core.display.DisplayTargetInfo
import dev.backgrounded.core.security.PinVault
import dev.backgrounded.domain.model.Background
import dev.backgrounded.domain.model.DisplayTarget
import dev.backgrounded.domain.model.WallpaperSurface
import dev.backgrounded.domain.render.BackgroundRenderer
import dev.backgrounded.domain.render.BitmapLoader
import dev.backgrounded.domain.render.ScrollGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Warm composed thumbnails survive RAM eviction without persisting plaintext or full decoded albums. */
@Singleton
class HiddenPreviewCache
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val vault: PinVault,
        private val loader: BitmapLoader,
        private val renderer: BackgroundRenderer,
        private val memory: ImageMemoryBudget,
    ) {
        private val files = SessionPreviewFiles(File(context.cacheDir, "hidden-previews"))
        private val worker = Mutex()

        suspend fun begin(unlocked: Boolean) = withContext(Dispatchers.IO) { files.reset(unlocked) }

        suspend fun read(
            background: Background,
            surface: WallpaperSurface,
            target: DisplayTarget,
            aspect: Float,
            width: Int,
            height: Int,
        ): Bitmap? =
            withContext(Dispatchers.IO) {
                if (!vault.unlocked() || height > HEIGHT || width > previewWidth(aspect)) return@withContext null
                val id = identity(background, surface, target, aspect)
                val length = files.length(id) ?: return@withContext null
                memory.reserve(length * 2L + CODEC_SCRATCH_BYTES).use {
                    val encoded = files.read(id, length) ?: return@withContext null
                    try {
                        currentCoroutineContext().ensureActive()
                        val image = loader.decodePreparedPreview(encoded, width, height)
                        if (vault.unlocked()) image else null.also { image?.recycle() }
                    } finally {
                        encoded.fill(0)
                    }
                }
            }

        suspend fun prepare(
            background: Background,
            targets: List<DisplayTargetInfo>,
        ) = withContext(Dispatchers.Default) {
            worker.withLock {
                if (!vault.unlocked()) return@withLock
                val pending =
                    targets.flatMap { display ->
                        WallpaperSurface.entries.map { surface -> display to surface }
                    }.filter { (display, surface) ->
                        !files.contains(identity(background, surface, display.target, aspect(display)))
                    }
                if (pending.isEmpty()) return@withLock
                val source = loader.decodeThumbnail(background, 512) ?: return@withLock
                try {
                    for ((display, surface) in pending) {
                        currentCoroutineContext().ensureActive()
                        if (!vault.unlocked()) return@withLock
                        prepareComposition(background, display, surface, source)
                    }
                } finally {
                    source.recycle()
                }
            }
        }

        private suspend fun prepareComposition(
            background: Background,
            display: DisplayTargetInfo,
            surface: WallpaperSurface,
            source: Bitmap,
        ) {
            val aspect = aspect(display)
            val width = previewWidth(aspect)
            val framing = background.framingFor(display.target, surface)
            val preview =
                renderer.renderWindow(
                    framing, source, BackgroundRenderer.Viewport(width, HEIGHT),
                    ScrollGeometry.scrollFor(framing, width),
                    0.5f, background.dimForLock && surface == WallpaperSurface.LOCK, surface == WallpaperSurface.HOME,
                ) ?: return
            try {
                cachePreview(identity(background, surface, display.target, aspect), preview)
            } finally {
                preview.recycle()
            }
        }

        private suspend fun cachePreview(
            id: String,
            preview: Bitmap,
        ) {
            memory.reserve(SessionPreviewFiles.MAX_BYTES * 3L + CODEC_SCRATCH_BYTES).use {
                val bytes = encodePreview(preview)
                try {
                    val context = currentCoroutineContext()
                    context.ensureActive()
                    files.write(id, bytes) { context.ensureActive() }
                } finally {
                    bytes.fill(0)
                }
            }
        }

        private fun encodePreview(preview: Bitmap): ByteArray {
            val output = BoundedOutput()
            return try {
                check(preview.compress(Bitmap.CompressFormat.PNG, 100, output))
                output.toByteArray()
            } finally {
                output.wipe()
            }
        }

        private fun identity(
            background: Background,
            surface: WallpaperSurface,
            target: DisplayTarget,
            aspect: Float,
        ): String {
            val value =
                "${background.id}:${background.sourceType}:${background.storageRef}:${background.sha256}:" +
                    "$surface:$target:${background.framingFor(target, surface)}:${background.dimForLock}:" +
                    "${previewWidth(aspect)}:$HEIGHT"
            return MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }

        private fun previewWidth(aspect: Float): Int = (HEIGHT * aspect).toInt().coerceIn(1, 2048)

        private fun aspect(display: DisplayTargetInfo): Float =
            if (display.width > 0 && display.height > 0) display.width.toFloat() / display.height else 0.96f

        private class BoundedOutput : ByteArrayOutputStream() {
            override fun write(value: Int) {
                check(count < SessionPreviewFiles.MAX_BYTES)
                super.write(value)
            }

            override fun write(
                bytes: ByteArray,
                offset: Int,
                length: Int,
            ) {
                check(length <= SessionPreviewFiles.MAX_BYTES - count)
                super.write(bytes, offset, length)
            }

            fun wipe() = buf.fill(0)
        }

        private companion object {
            const val HEIGHT = 320
            const val CODEC_SCRATCH_BYTES = 1024L * 1024
        }
    }
