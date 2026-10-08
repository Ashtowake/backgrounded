package dev.backgrounded.core.image

import dev.backgrounded.core.security.EncryptedFileCodec
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.security.SecureRandom

/** Disposable encrypted thumbnails. File keys exist only for the current unlocked process session. */
internal class SessionPreviewFiles(private val directory: File) {
    private val random = SecureRandom()
    private val keys = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var generation = 0L
    private var active = false

    @Synchronized
    fun reset(unlocked: Boolean) {
        generation++
        active = false
        keys.values.forEach { it.fill(0) }
        keys.clear()
        directory.listFiles()?.forEach { it.delete() }
        if (unlocked) check(directory.mkdirs() || directory.isDirectory)
        active = unlocked
    }

    @Synchronized
    fun contains(id: String): Boolean = active && keys.containsKey(id) && file(id).isFile

    @Synchronized
    fun length(id: String): Int? {
        if (!contains(id)) return null
        return try {
            EncryptedFileCodec.plaintextLength(file(id), MAX_BYTES.toLong()).toInt()
        } catch (_: Exception) {
            discard(id)
            null
        }
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException") // A corrupt disposable preview becomes a cache miss.
    fun read(
        id: String,
        maximum: Int,
    ): ByteArray? {
        val snapshot =
            synchronized(this) {
                if (!contains(id)) return null
                Triple(generation, keys.getValue(id).copyOf(), file(id))
            }
        var bytes: ByteArray? = null
        try {
            val length = EncryptedFileCodec.plaintextLength(snapshot.third, minOf(maximum, MAX_BYTES).toLong()).toInt()
            val plaintext = ByteArray(length)
            bytes = plaintext
            EncryptedFileCodec.open(snapshot.third, snapshot.second, maxPlaintextBytes = length.toLong()).use {
                DataInputStream(it).readFully(plaintext)
                check(it.read() == -1)
            }
            return synchronized(this) {
                if (active && generation == snapshot.first) plaintext else null.also { plaintext.fill(0) }
            }
        } catch (failure: Exception) {
            bytes?.fill(0)
            synchronized(this) { if (generation == snapshot.first) discard(id) }
            return null
        } finally {
            snapshot.second.fill(0)
        }
    }

    fun write(
        id: String,
        bytes: ByteArray,
        checkActive: () -> Unit = {},
    ) {
        require(bytes.size in 1..MAX_BYTES)
        val snapshot =
            synchronized(this) {
                file(id)
                if (!active) return
                if (contains(id)) return
                generation to ByteArray(32).also(random::nextBytes)
            }
        val temporary = File(directory, "$id-${snapshot.first}.tmp")
        try {
            EncryptedFileCodec.write(
                ByteArrayInputStream(bytes),
                bytes.size.toLong(),
                temporary,
                snapshot.second,
                MAX_BYTES.toLong(),
                checkActive,
            )
            synchronized(this) {
                if (!active || generation != snapshot.first) return
                check(temporary.renameTo(file(id)))
                keys.put(id, snapshot.second.copyOf())?.fill(0)
                trim()
            }
        } finally {
            temporary.delete()
            snapshot.second.fill(0)
        }
    }

    private fun file(id: String): File {
        require(id.length == 64 && id.all { it in '0'..'9' || it in 'a'..'f' })
        return File(directory, "$id.bgp")
    }

    private fun trim() {
        var bytes = keys.keys.sumOf { file(it).length() }
        val iterator = keys.entries.iterator()
        while ((bytes > MAX_CACHE_BYTES || keys.size > MAX_ENTRIES) && iterator.hasNext()) {
            val entry = iterator.next()
            val file = file(entry.key)
            bytes -= file.length()
            file.delete()
            entry.value.fill(0)
            iterator.remove()
        }
    }

    private fun discard(id: String) {
        keys.remove(id)?.fill(0)
        file(id).delete()
    }

    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
        private const val MAX_CACHE_BYTES = 256L * 1024 * 1024
        private const val MAX_ENTRIES = 8192
    }
}
