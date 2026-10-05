package com.example.myapplication.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLockGuardTest {

    private var clock = 0L
    private val guard = ScreenLockGuard(windowMillis = 10_000L, now = { clock })

    @Test
    fun `a stop that was not announced is a real backgrounding`() {
        assertFalse(guard.consumeStop())
    }

    @Test
    fun `a stop right after a picker is launched is forgiven once`() {
        guard.armForSystemPicker()
        clock += 300
        assertTrue(guard.consumeStop())
        assertFalse(guard.consumeStop())
    }

    @Test
    fun `a stop long after arming is a real backgrounding`() {
        guard.armForSystemPicker()
        clock += 10_001
        assertFalse(guard.consumeStop())
    }
}
