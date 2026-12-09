package de.todonc.ui.screen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskSwipeDistanceTest {
    @Test
    fun revealedWidthTracksLeftSwipeAndStaysWithinRowBounds() {
        assertEquals(0f, revealedSwipeWidth(0f, 1_000), 0f)
        assertEquals(250f, revealedSwipeWidth(-250f, 1_000), 0f)
        assertEquals(1_000f, revealedSwipeWidth(-1_500f, 1_000), 0f)
        assertEquals(0f, revealedSwipeWidth(100f, 1_000), 0f)
        assertEquals(0f, revealedSwipeWidth(-100f, 0), 0f)
    }

    @Test
    fun deletionRequiresAtLeastHalfTheRowWidth() {
        assertFalse(shouldDeleteSwipe(-499f, 1_000))
        assertTrue(shouldDeleteSwipe(-500f, 1_000))
        assertTrue(shouldDeleteSwipe(-501f, 1_000))
    }

    @Test
    fun swipeDecisionUsesAbsoluteDistanceAndRejectsZeroWidth() {
        assertTrue(shouldDeleteSwipe(500f, 1_000))
        assertFalse(shouldDeleteSwipe(-100f, 0))
    }
}
