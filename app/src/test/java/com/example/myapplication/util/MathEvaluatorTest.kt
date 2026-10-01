package com.example.myapplication.util

import org.junit.Assert.assertEquals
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
