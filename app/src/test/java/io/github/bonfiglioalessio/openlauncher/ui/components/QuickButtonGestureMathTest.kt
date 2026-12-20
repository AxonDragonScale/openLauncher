package io.github.bonfiglioalessio.openlauncher.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickButtonGestureMathTest {

    @Test
    fun `computeQuickButtonSwipeOffsetPx ignores downward drag and clamps upward lift`() {
        assertEquals(0f, computeQuickButtonSwipeOffsetPx(0f, 48f), 0.001f)
        assertEquals(0f, computeQuickButtonSwipeOffsetPx(30f, 48f), 0.001f)
        assertEquals(-18f, computeQuickButtonSwipeOffsetPx(-40f, 48f), 0.001f)
        assertEquals(-48f, computeQuickButtonSwipeOffsetPx(-200f, 48f), 0.001f)
        assertEquals(0f, computeQuickButtonSwipeOffsetPx(-50f, 0f), 0.001f)
    }

    @Test
    fun `isQuickButtonSwipeTriggered triggers only on sufficiently vertical upward drag`() {
        assertTrue(isQuickButtonSwipeTriggered(deltaX = 0f, deltaY = -96f, thresholdPx = 96f))
        assertTrue(isQuickButtonSwipeTriggered(deltaX = 50f, deltaY = -120f, thresholdPx = 96f))
        assertFalse(isQuickButtonSwipeTriggered(deltaX = 0f, deltaY = -60f, thresholdPx = 96f))
        assertFalse(isQuickButtonSwipeTriggered(deltaX = 160f, deltaY = -100f, thresholdPx = 96f))
        assertFalse(isQuickButtonSwipeTriggered(deltaX = 0f, deltaY = 120f, thresholdPx = 96f))
        assertFalse(isQuickButtonSwipeTriggered(deltaX = 0f, deltaY = -120f, thresholdPx = 0f))
    }
}
