package dev.backgrounded.domain.render

import dev.backgrounded.domain.model.Framing
import dev.backgrounded.domain.model.SlideMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideMotionTest {
    private fun plan(
        scrolling: Boolean = true,
        scale: Int = 1,
    ): SlideMotion.Plan =
        SlideMotion.plan(
            SlideMode.RIGHT_TO_LEFT,
            10f,
            Framing.DEFAULT,
            SlideMotion.Geometry(2000f * scale, 2000f * scale, 1000 * scale, 2000 * scale),
            scrolling,
        )!!

    @Test fun `every home panel including the last retains reserved travel`() {
        val plan = plan()
        for (panel in listOf(0f, 0.5f, 1f)) {
            val start = SlideMotion.position(plan, 0f, panel)
            val end = SlideMotion.position(plan, 1f, panel)
            assertEquals(0.25f, end.fractionX!! - start.fractionX!!, 0.00001f)
            assertTrue(start.fractionX!! >= 0f && end.fractionX!! <= 1f)
        }
        assertEquals(0.75f, SlideMotion.position(plan, 0f, 1f).fractionX!!, 0f)
        assertEquals(1f, SlideMotion.position(plan, 1f, 1f).fractionX!!, 0f)
    }

    @Test fun `duration does not depend on screen pixel resolution`() {
        assertEquals(plan().durationMillis, plan(scale = 2).durationMillis)
        assertEquals(10000L, plan().durationMillis)
        assertEquals(plan().travelPixels * 2, plan(scale = 2).travelPixels, 0.001f)
    }

    @Test fun `wide images complete in the same duration with faster pixel movement`() {
        val wide =
            SlideMotion.plan(
                SlideMode.RIGHT_TO_LEFT,
                10f,
                Framing.DEFAULT,
                SlideMotion.Geometry(3000f, 2000f, 1000, 2000),
                true,
            )!!
        assertEquals(plan().durationMillis, wide.durationMillis)
        assertEquals(plan().travelPixels * 2, wide.travelPixels, 0.001f)
    }

    @Test fun `sixty seconds spans the complete slide regardless of range mode or scrolling`() {
        val framing = Framing.DEFAULT.copy(slideStartFraction = 0.4f, slideEndFraction = 0.6f)
        for (mode in SlideMode.entries.filter { it != SlideMode.OFF }) {
            for (scrolling in listOf(false, true)) {
                for (geometry in listOf(
                    SlideMotion.Geometry(1100f, 2000f, 1000, 2000),
                    SlideMotion.Geometry(8000f, 3000f, 1000, 2000),
                )) {
                    val plan = SlideMotion.plan(mode, 60f, framing, geometry, scrolling)!!
                    assertEquals(60000L, plan.durationMillis)
                    assertFalse(SlideMotion.frame(plan, 59999, 1f, 800, true).ended)
                    val halfway = SlideMotion.frame(plan, 30000, 1f, 800, false)
                    assertEquals(SlideMotion.position(plan, 0.5f, 1f), halfway.position)
                    assertNull(halfway.resetFrom)
                    assertTrue(SlideMotion.frame(plan, 60000, 1f, 800, true).ended)
                }
            }
        }
    }

    @Test fun `per image off overrides an enabled album default`() {
        assertEquals(
            SlideMode.OFF,
            SlideMotion.modeFor(Framing.DEFAULT.copy(slideModeOverride = "OFF"), SlideMode.LEFT_TO_RIGHT, true),
        )
    }

    @Test fun `per image on works without an album slide or interval schedule`() {
        val framing = Framing.DEFAULT.copy(slideModeOverride = "RIGHT_TO_LEFT")
        assertEquals(SlideMode.RIGHT_TO_LEFT, SlideMotion.modeFor(framing, SlideMode.OFF, true))
        assertEquals(SlideMode.RIGHT_TO_LEFT, SlideMotion.modeFor(framing, SlideMode.OFF, false))
    }

    @Test fun `unchanged images retain the interval album default`() {
        assertEquals(SlideMode.LEFT_TO_RIGHT, SlideMotion.modeFor(Framing.DEFAULT, SlideMode.LEFT_TO_RIGHT, true))
        assertEquals(SlideMode.OFF, SlideMotion.modeFor(Framing.DEFAULT, SlideMode.LEFT_TO_RIGHT, false))
    }

    @Test fun `no launcher scrolling gives slide the entire configured range`() {
        val plan = plan(scrolling = false)
        assertEquals(0f, SlideMotion.position(plan, 0f, 1f).fractionX!!, 0f)
        assertEquals(1f, SlideMotion.position(plan, 1f, 1f).fractionX!!, 0f)
        assertEquals(10000L, plan.durationMillis)
    }

    @Test fun `slide does not bounce and crossfades from end back to start`() {
        val plan = plan()
        val reset = SlideMotion.frame(plan, plan.durationMillis + 400, 1f, 800, false)
        assertNotNull(reset.resetFrom)
        assertEquals(1f, reset.resetFrom!!.fractionX!!, 0f)
        assertEquals(0.75f, reset.position.fractionX!!, 0f)
        assertEquals(0.5f, reset.resetAlpha, 0f)
        val restarted = SlideMotion.frame(plan, plan.durationMillis + 800, 1f, 800, false)
        assertNull(restarted.resetFrom)
        assertEquals(0.75f, restarted.position.fractionX!!, 0f)
    }

    @Test fun `advance at end reports completion without silently starting a new cycle`() {
        val plan = plan()
        assertFalse(SlideMotion.frame(plan, plan.durationMillis - 1, 0f, 800, true).ended)
        val ended = SlideMotion.frame(plan, plan.durationMillis + 1000, 0f, 800, true)
        assertTrue(ended.ended)
        assertNull(ended.resetFrom)
        assertEquals(0.25f, ended.position.fractionX!!, 0f)
    }

    @Test fun `custom range confines all panels and both animation endpoints`() {
        val framing =
            Framing.DEFAULT.copy(
                slideStartFraction = 0.2f,
                slideEndFraction = 0.8f,
                slideReservedFraction = 0.4f,
            )
        for (mode in listOf(SlideMode.LEFT_TO_RIGHT, SlideMode.RIGHT_TO_LEFT, SlideMode.DIAGONAL_UP_RIGHT)) {
            val plan = SlideMotion.plan(mode, 10f, framing, SlideMotion.Geometry(3000f, 3000f, 1000, 2000), true)!!
            for (panel in listOf(0f, 0.5f, 1f)) for (progress in listOf(0f, 0.5f, 1f)) {
                val position = SlideMotion.position(plan, progress, panel)
                assertTrue(position.fractionX!! >= 0.19999f && position.fractionX!! <= 0.80001f)
            }
        }
    }

    @Test fun `off produces no motion`() {
        assertNull(
            SlideMotion.plan(
                SlideMode.OFF,
                10f,
                Framing.DEFAULT,
                SlideMotion.Geometry(2000f, 2000f, 1000, 2000),
                true,
            ),
        )
    }

    @Test fun `diagonal movement remains upward for fit images smaller than the viewport`() {
        val plan =
            SlideMotion.plan(
                SlideMode.DIAGONAL_UP_RIGHT,
                10f,
                Framing.DEFAULT,
                SlideMotion.Geometry(800f, 1600f, 1000, 2000),
                true,
            )!!
        assertTrue(SlideMotion.position(plan, 0f, 1f).fractionY!! > SlideMotion.position(plan, 1f, 1f).fractionY!!)
    }

    @Test fun `exactly fitting images do not silently substitute zoom for slide`() {
        assertNull(
            SlideMotion.plan(
                SlideMode.LEFT_TO_RIGHT,
                10f,
                Framing.DEFAULT,
                SlideMotion.Geometry(1000f, 2000f, 1000, 2000),
                true,
            ),
        )
    }
}
