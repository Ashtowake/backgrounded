package dev.backgrounded.domain.model

/** Settings only: no image identities, source paths, encryption keys, or album metadata. */
data class PairSetup(val framings: Map<FramingKey, Framing>, val dimForLock: Boolean) {
    fun applyTo(pair: BackgroundPair): List<Background> {
        val updated = linkedMapOf<Long, Background>()
        for (key in Background.keys()) {
            val image = pair.imageFor(key.surface)
            val current = updated[image.id] ?: image
            updated[image.id] =
                current.copy(
                    framings = current.framings + (key to framings.getValue(key)),
                    dimForLock = if (key.surface == WallpaperSurface.LOCK) dimForLock else current.dimForLock,
                )
        }
        return updated.values.toList()
    }

    companion object {
        fun from(pair: BackgroundPair): PairSetup =
            PairSetup(
                Background.keys().associateWith {
                        key ->
                    pair.imageFor(key.surface).framingFor(key.display, key.surface)
                },
                pair.lock.dimForLock,
            )
    }
}
