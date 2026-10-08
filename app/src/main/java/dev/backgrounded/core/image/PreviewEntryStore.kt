package dev.backgrounded.core.image

/** Byte-bounded LRU. Pinned entries retain their identity without owning bitmap recycling. */
internal class PreviewEntryStore<K, V>(
    private val maximumBytes: Long,
    private val sizeOf: (V) -> Long,
    private val pinned: (V) -> Boolean,
    private val maximumEntries: Int = 1024,
) {
    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)

    fun getOrPut(
        key: K,
        create: () -> V,
    ): V = entries.getOrPut(key, create)

    fun touch(key: K) {
        entries[key]
    }

    fun clear() = entries.clear()

    fun trim() {
        var bytes = entries.values.sumOf(sizeOf)
        val iterator = entries.entries.iterator()
        while ((bytes > maximumBytes || entries.size > maximumEntries) && iterator.hasNext()) {
            val entry = iterator.next().value
            if (pinned(entry)) continue
            bytes -= sizeOf(entry)
            iterator.remove()
        }
    }
}
