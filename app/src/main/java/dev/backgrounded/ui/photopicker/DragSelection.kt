package dev.backgrounded.ui.photopicker

/** Range selection restores the original set when the drag shrinks or changes direction. */
object DragSelection {
    fun update(
        ids: List<String>,
        original: Set<String>,
        anchor: Int,
        current: Int,
        selecting: Boolean,
        maximum: Int,
    ): Set<String> {
        if (anchor !in ids.indices || current !in ids.indices) return original
        if (maximum == 1 && selecting) return setOf(ids[current])
        val span = ids.subList(minOf(anchor, current), maxOf(anchor, current) + 1)
        val range = if (current < anchor) span.asReversed() else span
        if (!selecting) return original - range.toSet()
        val available = (maximum - original.size).coerceAtLeast(0)
        return original + range.filter { it !in original }.take(available)
    }
}
