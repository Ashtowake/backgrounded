package dev.backgrounded.core.image

/** Byte-bounded LRU. A queued load keeps its identity until completion, without owning bitmap recycling. */
internal class PreviewEntryStore<K, V>(
    private val maximumBytes: Long,
    private val sizeOf: (V) -> Long,
    private val loading: (V) -> Boolean,
    private val maximumEntries: Int = 1024,
) {
    private val entries = LinkedHashMap<K, V>(16, 0.75f, true)

    fun getOrPut(
        key: K,
        create: () -> V,
    ): V = entries.getOrPut(key, create)

    fun clear() = entries.clear()

    fun trim() {
        var bytes = entries.values.sumOf(sizeOf)
        val iterator = entries.entries.iterator()
        while ((bytes > maximumBytes || entries.size > maximumEntries) && iterator.hasNext()) {
            val entry = iterator.next().value
            if (loading(entry)) continue
            bytes -= sizeOf(entry)
            iterator.remove()
        }
    }
}
