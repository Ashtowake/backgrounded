package dev.backgrounded.ui.photopicker

import org.junit.Assert.assertEquals
import org.junit.Test

class DragSelectionTest {
    private val ids = (0..9).map { "photo-$it" }

    @Test fun `single image selection follows the finger and replaces a previous choice`() {
        assertEquals(setOf(ids[6]), DragSelection.update(ids, setOf(ids[1]), 2, 6, true, 1))
    }

    @Test fun `drag selects skipped cells between anchor and finger`() {
        assertEquals(ids.subList(2, 7).toSet(), DragSelection.update(ids, emptySet(), 2, 6, true, 100))
    }

    @Test fun `shrinking drag restores the original selection outside its new span`() {
        val original = setOf(ids[8])
        assertEquals(setOf(ids[8], ids[2], ids[3]), DragSelection.update(ids, original, 2, 3, true, 100))
    }

    @Test fun `deselection removes the span while retaining unrelated items`() {
        assertEquals(setOf(ids[0], ids[1], ids[8], ids[9]), DragSelection.update(ids, ids.toSet(), 2, 7, false, 100))
    }

    @Test fun `selection limit keeps the anchor even when dragging backwards`() {
        assertEquals(setOf(ids[8], ids[7]), DragSelection.update(ids, emptySet(), 8, 2, true, 2))
    }

    @Test fun `invalid hit preserves the original set`() {
        assertEquals(setOf(ids[0]), DragSelection.update(ids, setOf(ids[0]), -1, 2, true, 100))
    }
}
