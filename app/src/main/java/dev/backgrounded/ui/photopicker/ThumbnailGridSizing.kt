package dev.backgrounded.ui.photopicker

import kotlin.math.ceil

/** Preserve the original density; enlarged cells stop at useful phone/tablet preview sizes. */
internal object ThumbnailGridSizing {
    private const val MINIMUM_DP = 100f
    private const val SPACING_DP = 6f

    fun minimumColumns(width: Float): Int = if (width < 600f) 1 else maxOf(2, ceil(width / 480f).toInt())

    fun maximumSize(width: Float): Float {
        val columns = minimumColumns(width)
        return ((width - (columns - 1) * SPACING_DP) / columns).coerceAtLeast(1f)
    }

    fun clampSize(
        width: Float,
        preferred: Float,
    ): Float {
        val maximum = maximumSize(width)
        val minimum = minOf(MINIMUM_DP, maximum)
        return (if (preferred.isFinite()) preferred else minimum).coerceIn(minimum, maximum)
    }

    fun columns(
        width: Float,
        preferred: Float,
    ): Int {
        val size = clampSize(width, preferred)
        val maximum = ((width + SPACING_DP) / (minOf(MINIMUM_DP, width) + SPACING_DP)).toInt().coerceAtLeast(1)
        return ((width + SPACING_DP) / (size + SPACING_DP)).toInt().coerceIn(minimumColumns(width), maximum)
    }

    fun decodeSize(pixels: Int): Int =
        listOf(192, 256, 320, 384, 512, 640, 768, 1024).firstOrNull { it >= pixels } ?: 1024

    fun composedHeight(pixels: Int): Int =
        listOf(256, 320, 384, 512, 640, 768, 1024, 1536, 2048).firstOrNull { it >= pixels } ?: 2048
}
