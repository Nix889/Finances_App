package com.example.myapplication.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEvaluatorTest {

    private fun eval(expr: String) = MathEvaluator.evaluate(expr)

    @Test
    fun `plain number`() = assertEquals(12.5, eval("12.5"), 0.0)

    @Test
    fun `blank is zero`() {
        assertEquals(0.0, eval(""), 0.0)
        assertEquals(0.0, eval("   "), 0.0)
    }

    @Test
    fun `multiplication binds tighter than addition`() {
        assertEquals(28.0, eval("12+8*2"), 0.0)
        assertEquals(10.0, eval("2*3+4"), 0.0)
    }

    @Test
    fun `subtraction is left associative`() = assertEquals(5.0, eval("10-2-3"), 0.0)

    @Test
    fun `division`() = assertEquals(2.5, eval("10/4"), 0.0)

    @Test
    fun `division by zero yields zero instead of infinity`() = assertEquals(0.0, eval("5/0"), 0.0)

    @Test
    fun `comma is accepted as decimal separator`() = assertEquals(2.5, eval("1,5+1"), 0.0)

    @Test
    fun `spaces are ignored`() = assertEquals(7.0, eval(" 3 + 4 "), 0.0)

    @Test
    fun `floating point sums stay within a cent`() = assertEquals(0.3, eval("0.1+0.2"), 0.001)

    @Test
    fun `trailing operator keeps the number typed so far`() = assertEquals(5.0, eval("5+"), 0.0)
}

class AmountInputTest {

    /** Presses every key, ignoring the ones the keypad refuses. */
    private fun press(keys: String): String = keys.fold("") { text, key -> AmountInput.append(text, key) ?: text }

    @Test
    fun `an operator needs a number before it`() {
        assertNull(AmountInput.append("", '+'))
        assertNull(AmountInput.append("", '*'))
        assertEquals("5+", AmountInput.append("5", '+'))
    }

    @Test
    fun `a new operator replaces the last one`() {
        assertEquals("5*", AmountInput.append("5+", '*'))
        assertEquals("5-", AmountInput.append("5.", '-'))
    }

    @Test
    fun `a number has one decimal point and at most two decimals`() {
        assertEquals("1.5", press("1.5"))
        assertEquals("1.5", press("1.5."))
        assertEquals("1.25", press("1.255"))
        assertEquals("1.5+2.5", press("1.5+2.5"))
        assertEquals("0.", press("."))
        assertEquals("5+0.", press("5+."))
    }

    @Test
    fun `numbers are limited in length and have no leading zeros`() {
        assertEquals("5", press("05"))
        assertEquals("0.5", press("0.5"))
        assertEquals("123456789012", press("1234567890123"))
    }

    @Test
    fun `a finished calculation is complete, an unfinished one or a division by zero is not`() {
        listOf("", "5", "12.5", "12+8*2", "10/4").forEach { assertTrue(it, AmountInput.isComplete(it)) }
        listOf("5+", "5.", "5/0", "5/0.0+1", "+5", "1.2.3+4").forEach { assertFalse(it, AmountInput.isComplete(it)) }
        assertTrue(AmountInput.isComplete("5/0.5"))
    }

    @Test
    fun `what is typed through the keypad is a complete expression`() {
        val typed = press("1.2+3")
        assertEquals("1.2+3", typed)
        assertTrue(AmountInput.isComplete(typed))
        assertFalse(AmountInput.isComplete(press("1.2+")))
    }
}

class SanitizeAmountInputTest {
    @Test
    fun `digits and one point are accepted and comma becomes point`() {
        assertEquals("12.5", sanitizeAmountInput("12,5"))
        assertEquals("", sanitizeAmountInput(""))
        assertNull(sanitizeAmountInput("1.2.3"))
        assertNull(sanitizeAmountInput("12a"))
    }

    @Test
    fun `a minus sign is only accepted at the start when negatives are allowed`() {
        assertNull(sanitizeAmountInput("-5"))
        assertEquals("-5", sanitizeAmountInput("-5", allowNegative = true))
        assertEquals("-", sanitizeAmountInput("-", allowNegative = true))
        assertNull(sanitizeAmountInput("5-", allowNegative = true))
    }
}
