package dev.backgrounded.core.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PreviewEntryStoreTest {
    private class Entry(var bytes: Long = 0, var loading: Boolean = false, var visible: Boolean = false)

    @Test fun `visible decoded previews keep their identity during cache pressure`() {
        val store = PreviewEntryStore<Int, Entry>(3, { it.bytes }, { it.loading || it.visible })
        val visible = store.getOrPut(0) { Entry(2, visible = true) }
        for (key in 1..20) {
            store.getOrPut(key) { Entry(1) }
            store.trim()
        }
        assertSame(visible, store.getOrPut(0) { error("Visible cell would trigger a duplicate load") })
        visible.visible = false
        store.getOrPut(21) { Entry(3) }
        store.trim()
        var reloads = 0
        store.getOrPut(0) { Entry().also { reloads++ } }
        assertEquals(1, reloads)
    }

    @Test fun `leaving the viewport marks a recently viewed entry as most recently used`() {
        val store = PreviewEntryStore<Int, Entry>(2, { it.bytes }, { it.loading || it.visible })
        val first = store.getOrPut(0) { Entry(1, visible = true) }
        store.getOrPut(1) { Entry(1) }
        first.visible = false
        store.touch(0)
        store.getOrPut(2) { Entry(1) }
        store.trim()
        assertSame(first, store.getOrPut(0) { error("Recently scrolled cell was evicted first") })
    }

    @Test fun `fold sized thumbnails retain multiple screens within the existing byte budget`() {
        val side = dev.backgrounded.ui.photopicker.ThumbnailGridSizing.composedHeight(300)
        val store = PreviewEntryStore<Int, Entry>(32L * 1024 * 1024, { it.bytes }, { it.loading })
        val first = store.getOrPut(0) { Entry(side.toLong() * side * 4) }
        for (key in 1..69) {
            store.getOrPut(key) { Entry(side.toLong() * side * 4) }
            store.trim()
        }
        assertSame(first, store.getOrPut(0) { error("Unnecessarily oversized previews exhausted the cache") })
    }

    @Test fun `scrolling through more than 128 small previews retains recently decoded entries`() {
        val store = PreviewEntryStore<Int, Entry>(1024, { it.bytes }, { it.loading })
        val first = store.getOrPut(0) { Entry(1) }
        for (key in 1..200) store.getOrPut(key) { Entry(1) }
        store.trim()
        assertSame(first, store.getOrPut(0) { error("Decoded image was unnecessarily evicted") })
    }

    @Test fun `metadata pressure does not evict an in flight load or cause another decode`() {
        val store = PreviewEntryStore<Int, Entry>(1024, { it.bytes }, { it.loading }, maximumEntries = 2)
        val pending = store.getOrPut(0) { Entry(loading = true) }
        for (key in 1..10) {
            store.getOrPut(key) { Entry(1) }
            store.trim()
        }
        assertSame(pending, store.getOrPut(0) { error("Duplicate decode created") })
        pending.loading = false
        pending.bytes = 1
        store.trim()
        assertSame(pending, store.getOrPut(0) { error("Recently used image was evicted") })
    }

    @Test fun `byte limit evicts the least recently used image while preserving a revisited image`() {
        val store = PreviewEntryStore<Int, Entry>(3, { it.bytes }, { it.loading })
        val recent = store.getOrPut(0) { Entry(1) }
        for (key in 1..2) store.getOrPut(key) { Entry(1) }
        store.getOrPut(0) { error("Cache miss") }
        store.getOrPut(3) { Entry(1) }
        store.trim()
        assertSame(recent, store.getOrPut(0) { error("Recent image was evicted") })
        var replacementLoads = 0
        store.getOrPut(1) {
            replacementLoads++
            Entry(1)
        }
        assertEquals(1, replacementLoads)
    }

    @Test fun `invalidation rejects cached entries without modifying consumer owned values`() {
        val store = PreviewEntryStore<Int, Entry>(10, { it.bytes }, { it.loading })
        val owned = store.getOrPut(0) { Entry(3) }
        store.clear()
        assertEquals(3L, owned.bytes)
        var loads = 0
        store.getOrPut(0) {
            loads++
            Entry(3)
        }
        assertEquals(1, loads)
    }
}
