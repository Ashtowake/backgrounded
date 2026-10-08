package dev.backgrounded.domain.model

import dev.backgrounded.core.image.PairSetupClipboard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PairSetupTest {
    private fun image(id: Long): Background =
        Background(
            id, 1, SourceType.IMPORT, "image-$id.jpg", "Image $id", "hash-$id",
            1000, 2000, false, 0, 123, Background.defaultFramings(),
        )

    private fun source(): BackgroundPair {
        val frames =
            Background.keys().mapIndexed { index, key ->
                key to
                    Framing.DEFAULT.copy(
                        zoom = 1f + index, panX = index * 0.1f, mirrorX = true,
                        rotationDegrees = 15 * index, backdrop = BackdropType.BLUR,
                        slideModeOverride = SlideMode.RIGHT_TO_LEFT.name, slideSecondsPerScreen = 60f,
                    )
            }.toMap()
        return BackgroundPair(
            1,
            1,
            image(1).copy(framings = frames),
            image(2).copy(framings = frames, dimForLock = true),
            0,
            123,
        )
    }

    @Test fun `paste copies all four settings while preserving destination images and other surface settings`() {
        val target = BackgroundPair(2, 1, image(3), image(4), 2, 456)
        val setup = PairSetup.from(source())
        val result = setup.applyTo(target).associateBy { it.id }
        for (key in Background.keys()) {
            val original = target.imageFor(key.surface)
            val pasted = result.getValue(original.id)
            assertEquals(setup.framings.getValue(key), pasted.framingFor(key.display, key.surface))
            val other = if (key.surface == WallpaperSurface.HOME) WallpaperSurface.LOCK else WallpaperSurface.HOME
            assertEquals(original.framingFor(key.display, other), pasted.framingFor(key.display, other))
            assertEquals(original, pasted.copy(framings = original.framings, dimForLock = original.dimForLock))
        }
        assertFalse(result.getValue(target.home.id).dimForLock)
        assertEquals(true, result.getValue(target.lock.id).dimForLock)
    }

    @Test fun `a shared home lock image gets one update containing all four compositions`() {
        val shared = image(3)
        val target = BackgroundPair(2, 1, shared, shared, 2, 456)
        val setup = PairSetup.from(source())
        val result = setup.applyTo(target)
        assertEquals(1, result.size)
        assertEquals(setup.framings, result.single().framings)
        assertEquals(true, result.single().dimForLock)
        assertEquals(shared.storageRef, result.single().storageRef)
    }

    @Test fun `clipboard starts empty and holds a settings snapshot independent of the source pair`() {
        val clipboard = PairSetupClipboard()
        assertNull(clipboard.setup.value)
        val original = source()
        clipboard.copy(original)
        val modified = original.copy(home = original.home.copy(framings = Background.defaultFramings()))
        assertEquals(PairSetup.from(original), clipboard.setup.value)
        assertFalse(PairSetup.from(modified) == clipboard.setup.value)
    }
}
