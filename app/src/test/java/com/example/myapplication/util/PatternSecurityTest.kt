package com.example.myapplication.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternSecurityTest {

    @Test
    fun `verify succeeds for the exact pattern and salt used to hash`() {
        val salt = PatternSecurity.generateSalt()
        val hash = PatternSecurity.hash("01258", salt)
        assertTrue(PatternSecurity.verify("01258", salt, hash))
    }

    @Test
    fun `verify fails for a different pattern`() {
        val salt = PatternSecurity.generateSalt()
        val hash = PatternSecurity.hash("01258", salt)
        assertFalse(PatternSecurity.verify("87654", salt, hash))
    }

    @Test
    fun `same pattern hashes differently with different salts`() {
        val saltA = PatternSecurity.generateSalt()
        val saltB = PatternSecurity.generateSalt()
        assertNotEquals(saltA, saltB)
        assertNotEquals(PatternSecurity.hash("0123", saltA), PatternSecurity.hash("0123", saltB))
    }

    @Test
    fun `hashing is deterministic for the same pattern and salt`() {
        val salt = PatternSecurity.generateSalt()
        assertEquals(PatternSecurity.hash("4567", salt), PatternSecurity.hash("4567", salt))
    }
}
