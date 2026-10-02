package com.example.myapplication.util

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorUtilsTest {

    @Test
    fun `six digit hex is opaque`() {
        assertEquals(Color(0xFF4CAF50), parseHexColorOrNull("#4CAF50"))
        assertEquals(Color(0xFF4CAF50), parseHexColorOrNull("#4caf50"))
    }

    @Test
    fun `eight digit hex keeps its alpha`() {
        assertEquals(Color(0x804CAF50), parseHexColorOrNull("#804CAF50"))
    }

    @Test
    fun `hash is optional and whitespace is trimmed`() {
        assertEquals(Color(0xFFF44336), parseHexColorOrNull("F44336"))
        assertEquals(Color(0xFFF44336), parseHexColorOrNull(" #F44336 "))
    }

    @Test
    fun `invalid values return null`() {
        assertNull(parseHexColorOrNull(""))
        assertNull(parseHexColorOrNull("#"))
        assertNull(parseHexColorOrNull("#FFF"))
        assertNull(parseHexColorOrNull("#GGGGGG"))
        assertNull(parseHexColorOrNull("#+12345"))
        assertNull(parseHexColorOrNull("red"))
        assertNull(parseHexColorOrNull("#1234567"))
    }

    @Test
    fun `colorFromHex falls back instead of throwing`() {
        assertEquals(Color.Gray, colorFromHex("garbage"))
        assertEquals(Color.Gray, colorFromHex(null))
        assertEquals(Color.Red, colorFromHex("", Color.Red))
        assertEquals(Color(0xFF4CAF50), colorFromHex("#4CAF50", Color.Red))
    }
}
