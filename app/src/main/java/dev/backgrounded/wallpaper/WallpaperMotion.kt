package dev.backgrounded.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import dev.backgrounded.domain.model.Framing
import dev.backgrounded.domain.model.SlideMode
import dev.backgrounded.domain.render.BackgroundRenderer
import dev.backgrounded.domain.render.ScrollGeometry
import dev.backgrounded.domain.render.SlideMotion

/** Prepared motion state does not own or allocate image resources. */
internal object WallpaperMotion {
    data class MotionConfig(
        val mode: SlideMode,
        val secondsPerScreen: Float,
        val advanceOnEnd: Boolean,
        val pairId: Long?,
        val changedAt: Long,
        val crossfadeMillis: Int,
    )

    data class SlideSettings(
        val config: MotionConfig,
        val plan: SlideMotion.Plan?,
        val startedAtMillis: Long,
        val introFrom: SlideMotion.Position? = null,
        val introStartedAt: Long = startedAtMillis,
    )

    fun prepare(
        bitmap: Bitmap,
        framing: Framing,
        scrolls: Boolean,
        viewport: BackgroundRenderer.Viewport,
        config: MotionConfig,
        previous: SlideSettings? = null,
        xOffset: Float,
    ): SlideSettings {
        val width = viewport.width
        val height = viewport.height
        if (previous?.config == config) return previous
        val destination =
            dev.backgrounded.domain.render.FitGeometry.placement(
                dev.backgrounded.domain.render.FitGeometry.Framing(
                    framing.fitMode,
                    framing.crop,
                    framing.zoom,
                    framing.panX,
                    framing.panY,
                    framing.stretchX,
                    framing.stretchY,
                ),
                bitmap.width,
                bitmap.height,
                width,
                height,
            ).destination
        val plan =
            SlideMotion.plan(
                config.mode,
                config.secondsPerScreen,
                framing,
                SlideMotion.Geometry(destination.width(), destination.height(), width, height),
                scrolls && ScrollGeometry.scrollFor(framing, width).slackPixels > 0,
            )
        val now = SystemClock.elapsedRealtime()
        val from =
            if (previous?.plan != null && plan != null) {
                SlideMotion.frame(
                    previous.plan,
                    now - previous.startedAtMillis,
                    xOffset,
                    config.crossfadeMillis,
                    false,
                ).position
            } else {
                null
            }
        return SlideSettings(config, plan, now + if (from != null) config.crossfadeMillis else 0, from, now)
    }

    fun frame(
        state: SlideSettings,
        now: Long,
        xOffset: Float,
        paused: Boolean,
    ): SlideMotion.Frame? =
        state.plan?.let { plan ->
            val config = state.config
            if (state.introFrom != null && now < state.startedAtMillis) {
                val alpha = ((now - state.introStartedAt).toFloat() / config.crossfadeMillis).coerceIn(0f, 1f)
                return@let SlideMotion.Frame(
                    SlideMotion.position(plan, 0f, xOffset),
                    state.introFrom,
                    alpha,
                    false,
                )
            }
            SlideMotion.frame(
                plan,
                now - state.startedAtMillis,
                xOffset,
                config.crossfadeMillis,
                config.advanceOnEnd && !paused,
            )
        }

    /** Reset blends reuse the prepared layer; they do not decode or duplicate the source bitmap. */
    inline fun draw(
        canvas: Canvas,
        width: Int,
        height: Int,
        alpha: Float,
        motion: SlideMotion.Frame?,
        drawPosition: (Float, SlideMotion.Position?) -> Unit,
    ) {
        val from = motion?.resetFrom
        if (from == null) {
            drawPosition(alpha, motion?.position)
            return
        }
        if (alpha < 1f) {
            canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (alpha * 255).toInt())
        }
        try {
            drawPosition(1f, from)
            drawPosition(motion.resetAlpha, motion.position)
        } finally {
            if (alpha < 1f) canvas.restore()
        }
    }
}
