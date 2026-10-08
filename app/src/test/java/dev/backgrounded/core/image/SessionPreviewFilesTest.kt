package dev.backgrounded.core.image

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SessionPreviewFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    private val id = "a".repeat(64)
    private val content = "PRIVATE_THUMBNAIL".toByteArray()

    @Test fun `ready previews remain reusable until lock and are never stored as plaintext`() {
        val directory = temporary.newFolder()
        val store = SessionPreviewFiles(directory)
        store.reset(true)
        store.write(id, content)
        repeat(3) { assertArrayEquals(content, store.read(id, content.size)) }
        assertFalse(File(directory, "$id.bgp").readBytes().toString(Charsets.ISO_8859_1).contains("PRIVATE_THUMBNAIL"))
        store.reset(false)
        assertFalse(store.contains(id))
        assertNull(store.read(id, content.size))
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun `a new process cannot recover old session keys or thumbnails`() {
        val directory = temporary.newFolder()
        val old = SessionPreviewFiles(directory)
        old.reset(true)
        old.write(id, content)
        val restarted = SessionPreviewFiles(directory)
        assertNull(restarted.read(id, content.size))
        restarted.reset(true)
        assertFalse(restarted.contains(id))
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun `authenticated preview read rejects altered and appended data`() {
        val directory = temporary.newFolder()
        val store = SessionPreviewFiles(directory)
        store.reset(true)
        store.write(id, content)
        val file = File(directory, "$id.bgp")
        val altered = file.readBytes()
        altered[altered.lastIndex] = (altered.last().toInt() xor 1).toByte()
        file.writeBytes(altered)
        assertNull(store.read(id, content.size))
        assertFalse(store.contains(id))
        store.write(id, content)
        file.appendBytes(byteArrayOf(1))
        assertNull(store.read(id, content.size))
        assertFalse(store.contains(id))
    }

    @Test fun `cache corruption leaves a miss that can be regenerated`() {
        val directory = temporary.newFolder()
        val store = SessionPreviewFiles(directory)
        store.reset(true)
        store.write(id, content)
        File(directory, "$id.bgp").writeBytes(byteArrayOf(1))
        assertNull(store.length(id))
        assertFalse(store.contains(id))
        store.write(id, content)
        assertArrayEquals(content, store.read(id, content.size))
    }

    @Test fun `lock during generation rejects the late write`() {
        val directory = temporary.newFolder()
        val store = SessionPreviewFiles(directory)
        store.reset(true)
        store.write(id, content) { store.reset(false) }
        assertNull(store.read(id, content.size))
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    @Test fun `cancellation removes only the unfinished preview`() {
        val directory = temporary.newFolder()
        val store = SessionPreviewFiles(directory)
        store.reset(true)
        store.write(id, content)
        try {
            store.write("b".repeat(64), content) { throw CancellationException() }
        } catch (_: CancellationException) {
            // Expected; the previously committed thumbnail must still be readable.
        }
        assertArrayEquals(content, store.read(id, content.size))
        assertTrue(directory.listFiles()!!.none { it.name.endsWith(".tmp") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `oversized preview input is rejected before any file is created`() {
        val store = SessionPreviewFiles(temporary.newFolder())
        store.reset(true)
        store.write(id, ByteArray(SessionPreviewFiles.MAX_BYTES + 1))
    }
}
