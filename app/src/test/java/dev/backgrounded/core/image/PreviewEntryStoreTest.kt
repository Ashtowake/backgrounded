package dev.backgrounded.core.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PreviewEntryStoreTest {
    private class Entry(var bytes: Long = 0, var loading: Boolean = false)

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
