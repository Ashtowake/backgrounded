package dev.backgrounded.domain.render

import dev.backgrounded.domain.model.Framing
import dev.backgrounded.domain.model.SlideMode
import kotlin.math.abs
import kotlin.math.hypot

/** One-way motion inside a shared range; every launcher panel retains reserved slide travel. */
object SlideMotion {
    data class Geometry(val imageWidth: Float, val imageHeight: Float, val width: Int, val height: Int)

    data class Plan(
        val mode: SlideMode,
        val durationMillis: Long,
        val travelPixels: Float,
        val rangeStart: Float,
        val rangeSpan: Float,
        val motionShare: Float,
        val reverseX: Boolean,
        val reverseY: Boolean,
        val fractionY: Boolean,
    )

    data class Position(val fractionX: Float?, val fractionY: Float?, val zoom: Float)

    data class Frame(val position: Position, val resetFrom: Position?, val resetAlpha: Float, val ended: Boolean)

    data class Preview(val mode: SlideMode, val durationSeconds: Float, val progress: Float)

    fun modeFor(
        framing: Framing,
        albumMode: SlideMode,
        intervalAlbum: Boolean,
    ): SlideMode = framing.slideModeOverride?.let(SlideMode::from) ?: if (intervalAlbum) albumMode else SlideMode.OFF

    fun plan(
        mode: SlideMode,
        durationSeconds: Float,
        framing: Framing,
        geometry: Geometry,
        scrolling: Boolean,
    ): Plan? {
        if (mode == SlideMode.OFF || geometry.width <= 0 || geometry.height <= 0) return null
        val start = framing.slideStartFraction.coerceIn(0f, 0.95f)
        val span = framing.slideEndFraction.coerceIn(start + 0.05f, 1f) - start
        val share = if (scrolling) framing.slideReservedFraction.coerceIn(0.05f, 0.95f) else 1f
        val x = abs(geometry.imageWidth - geometry.width) / geometry.width
        val y = abs(geometry.imageHeight - geometry.height) / geometry.height
        val length =
            when (mode) {
                SlideMode.OFF -> 0f
                SlideMode.LEFT_TO_RIGHT, SlideMode.RIGHT_TO_LEFT -> x * span * share
                SlideMode.DIAGONAL_UP_RIGHT -> hypot(x * share, y) * span
                SlideMode.ZOOM_IN -> ZOOM_RANGE / 2f * span
            }
        if (length < MIN_TRAVEL) return null
        val travelPixels =
            when (mode) {
                SlideMode.OFF -> 0f
                SlideMode.LEFT_TO_RIGHT, SlideMode.RIGHT_TO_LEFT -> x * geometry.width * span * share
                SlideMode.DIAGONAL_UP_RIGHT -> hypot(x * geometry.width * share, y * geometry.height) * span
                SlideMode.ZOOM_IN -> hypot(geometry.imageWidth, geometry.imageHeight) * ZOOM_RANGE / 2f * span
            }
        val reverse = (mode != SlideMode.RIGHT_TO_LEFT) == (geometry.imageWidth > geometry.width)
        return Plan(
            mode,
            (durationSeconds.coerceIn(1f, 3600f) * 1000).toLong(),
            travelPixels,
            start,
            span,
            share,
            reverse,
            geometry.imageHeight < geometry.height,
            mode == SlideMode.DIAGONAL_UP_RIGHT,
        )
    }

    fun frame(
        plan: Plan,
        elapsedMillis: Long,
        launcherOffset: Float,
        resetMillis: Int,
        advanceOnEnd: Boolean,
    ): Frame {
        val elapsed = elapsedMillis.coerceAtLeast(0)
        val reset = resetMillis.coerceIn(100, 3000).toLong()
        val phase =
            if (advanceOnEnd) {
                elapsed.coerceAtMost(plan.durationMillis)
            } else {
                elapsed % (plan.durationMillis + reset)
            }
        val progress = (phase.toFloat() / plan.durationMillis).coerceIn(0f, 1f)
        val restarting = !advanceOnEnd && phase >= plan.durationMillis
        val resetAlpha = if (restarting) (phase - plan.durationMillis).toFloat() / reset else 0f
        return Frame(
            position(plan, if (restarting) 0f else progress, launcherOffset),
            if (restarting) position(plan, 1f, launcherOffset) else null,
            resetAlpha,
            elapsed >= plan.durationMillis,
        )
    }

    fun position(
        plan: Plan,
        progress: Float,
        launcherOffset: Float,
    ): Position {
        if (plan.mode == SlideMode.ZOOM_IN) {
            return Position(null, null, 1f + ZOOM_RANGE * (plan.rangeStart + plan.rangeSpan * progress))
        }
        val movement = if (plan.reverseX) 1f - progress else progress
        val anchor = launcherOffset.coerceIn(0f, 1f) * (1f - plan.motionShare)
        val x = plan.rangeStart + plan.rangeSpan * (anchor + plan.motionShare * movement)
        val yProgress = if (plan.reverseY) 1f - progress else progress
        val y = if (plan.fractionY) plan.rangeStart + plan.rangeSpan * yProgress else null
        return Position(x.coerceIn(0f, 1f), y, 1f)
    }

    private const val ZOOM_RANGE = 0.2f
    private const val MIN_TRAVEL = 0.0001f
}
