package com.example.myapplication.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveTest {

    @Test
    fun `width classes switch at 600 and 840 dp`() {
        assertEquals(WindowWidth.Compact, windowWidthOf(0))
        assertEquals(WindowWidth.Compact, windowWidthOf(599))
        assertEquals(WindowWidth.Medium, windowWidthOf(600))
        assertEquals(WindowWidth.Medium, windowWidthOf(839))
        assertEquals(WindowWidth.Expanded, windowWidthOf(840))
        assertEquals(WindowWidth.Expanded, windowWidthOf(1280))
    }

    @Test
    fun `only compact is not wide`() {
        assertFalse(WindowWidth.Compact.isWide)
        assertTrue(WindowWidth.Medium.isWide)
        assertTrue(WindowWidth.Expanded.isWide)
    }
}
