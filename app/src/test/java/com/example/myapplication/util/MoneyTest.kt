package com.example.myapplication.util

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyTest {

    @Test
    fun `rounds to two decimal places using half-up`() {
        assertEquals(2.01, 2.005.round(), 0.0)
        assertEquals(2.00, 1.995.round(), 0.0)
        assertEquals(-2.01, (-2.005).round(), 0.0)
    }

    @Test
    fun `leaves already-rounded values unchanged`() {
        assertEquals(19.99, 19.99.round(), 0.0)
        assertEquals(0.0, 0.0.round(), 0.0)
    }

    @Test
    fun `NaN and Infinite collapse to zero instead of propagating`() {
        assertEquals(0.0, Double.NaN.round(), 0.0)
        assertEquals(0.0, Double.POSITIVE_INFINITY.round(), 0.0)
        assertEquals(0.0, Double.NEGATIVE_INFINITY.round(), 0.0)
    }
}
