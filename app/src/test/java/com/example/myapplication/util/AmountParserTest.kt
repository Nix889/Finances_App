package com.example.myapplication.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountParserTest {

    @Test
    fun `dot and comma decimals are both accepted`() {
        assertEquals(12.5, parseAmountOrNull("12.5")!!, 0.0)
        assertEquals(12.5, parseAmountOrNull("12,5")!!, 0.0)
        assertEquals(7.0, parseAmountOrNull("7")!!, 0.0)
    }

    @Test
    fun `last separator is the decimal point when both appear`() {
        assertEquals(1234.5, parseAmountOrNull("1.234,50")!!, 0.0)
        assertEquals(1234.5, parseAmountOrNull("1,234.50")!!, 0.0)
        assertEquals(1234567.89, parseAmountOrNull("1,234,567.89")!!, 0.0)
    }

    @Test
    fun `whitespace is ignored`() {
        assertEquals(7.0, parseAmountOrNull("  7 ")!!, 0.0)
        assertEquals(1234.0, parseAmountOrNull("1 234")!!, 0.0)
        assertEquals(1234.0, parseAmountOrNull("1 234")!!, 0.0)
    }

    @Test
    fun `junk is rejected`() {
        assertNull(parseAmountOrNull(""))
        assertNull(parseAmountOrNull("   "))
        assertNull(parseAmountOrNull("abc"))
        assertNull(parseAmountOrNull("1e5"))
        assertNull(parseAmountOrNull("NaN"))
        assertNull(parseAmountOrNull("Infinity"))
        assertNull(parseAmountOrNull("12d"))
        assertNull(parseAmountOrNull("1.2.3"))
        assertNull(parseAmountOrNull("1,2,3"))
        assertNull(parseAmountOrNull("1,5.2,3"))
        assertNull(parseAmountOrNull("."))
        assertNull(parseAmountOrNull("12."))
    }

    @Test
    fun `negatives need allowNegative`() {
        assertNull(parseAmountOrNull("-5"))
        assertEquals(-5.5, parseAmountOrNull("-5,5", allowNegative = true)!!, 0.0)
        assertNull(parseAmountOrNull("--5", allowNegative = true))
    }

    @Test
    fun `result is rounded to cents`() {
        assertEquals(1.01, parseAmountOrNull("1.005")!!, 0.0)
        assertEquals(0.3, parseAmountOrNull("0,3")!!, 0.0)
    }

    @Test
    fun `formatAmountInput drops a trailing zero fraction and round trips`() {
        assertEquals("1200", formatAmountInput(1200.0))
        assertEquals("12.5", formatAmountInput(12.5))
        assertEquals("0", formatAmountInput(0.0))
        assertEquals("12.35", formatAmountInput(12.345))
        assertEquals(12.5, parseAmountOrNull(formatAmountInput(12.5))!!, 0.0)
    }
}
