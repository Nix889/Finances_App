package com.example.myapplication.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MapLockStore : LockStore {
    val values = mutableMapOf<String, String>()
    override fun read(key: String): String? = values[key]
    override fun write(values: Map<String, String?>) {
        values.forEach { (k, v) -> if (v == null) this.values.remove(k) else this.values[k] = v }
    }
}

private const val PATTERN = "0124"
private const val WRONG = "8765"
private const val PASSWORD = "secret1"

class AppLockTest {

    private var elapsed = 1_000_000L
    private var wall = 1_700_000_000_000L
    private var boot = 1
    private val store = MapLockStore()
    private val lock = LockManager(store, { elapsed }, { wall }, { boot })

    private fun configured() {
        lock.setPattern(PATTERN)
        lock.setRecoveryPassword(PASSWORD)
    }

    private fun failPattern(times: Int) = repeat(times) {
        elapsed += lock.lockoutRemainingMillis(LockSecret.PATTERN)
        assertFalse(lock.verifyPattern(WRONG))
    }

    private fun waiting() = lock.lockoutRemainingMillis(LockSecret.PATTERN)

    @Test
    fun `the lock is on by default and has no credentials`() {
        assertEquals(LockStatus(enabled = true, hasPattern = false, hasPassword = false), lock.status())
    }

    @Test
    fun `credentials are not stored in plain text`() {
        configured()
        assertFalse(store.values.values.any { it == PATTERN || it == PASSWORD })
    }

    @Test
    fun `the wait doubles from 30 seconds and never exceeds 5 minutes`() {
        assertEquals(0L, lockoutDurationMillis(4))
        assertEquals(
            listOf(30_000L, 60_000L, 120_000L, 240_000L, 300_000L),
            (5..9).map { lockoutDurationMillis(it) }
        )
        listOf(31, 32, 37, 1_000, Int.MAX_VALUE).forEach { assertEquals(MAX_LOCKOUT_MS, lockoutDurationMillis(it)) }
    }

    @Test
    fun `during the wait even the right pattern is refused, afterwards it works`() {
        configured()
        failPattern(5)
        assertEquals(30_000L, waiting())
        assertFalse(lock.verifyPattern(PATTERN))
        elapsed += 30_000
        assertTrue(lock.verifyPattern(PATTERN))
        assertEquals(0L, waiting())
    }

    @Test
    fun `a reboot restarts the wait instead of stretching it`() {
        elapsed = 3L * 24 * 60 * 60 * 1000
        configured()
        failPattern(5)
        boot++
        elapsed = 5_000
        assertEquals(30_000L, waiting())
        elapsed += 30_000
        assertEquals(0L, waiting())
    }

    @Test
    fun `an expired wait does not come back after a reboot`() {
        configured()
        failPattern(5)
        elapsed += 30_000
        assertEquals(0L, waiting())
        boot++
        elapsed = 5_000
        assertEquals(0L, waiting())
    }

    @Test
    fun `the recovery password works during a pattern wait and has its own limit`() {
        configured()
        failPattern(5)
        assertTrue(lock.verifyRecoveryPassword(PASSWORD))
        repeat(5) { assertFalse(lock.verifyRecoveryPassword("nope-nope")) }
        assertFalse(lock.verifyRecoveryPassword(PASSWORD))
        assertEquals(30_000L, lock.lockoutRemainingMillis(LockSecret.PASSWORD))
    }

    @Test
    fun `a new pattern clears the wait and replaces the old one`() {
        configured()
        failPattern(5)
        lock.setPattern("6784")
        assertEquals(0L, waiting())
        assertFalse(lock.verifyPattern(PATTERN))
        assertTrue(lock.verifyPattern("6784"))
    }

    @Test
    fun `biometric success clears the failed attempts`() {
        configured()
        failPattern(5)
        lock.onBiometricSuccess()
        assertEquals(0L, waiting())
    }

    @Test
    fun `the pattern is required after three days without using it`() {
        configured()
        wall += PATTERN_REMINDER_MS - 1
        assertFalse(lock.patternRequired())
        wall += 1
        assertTrue(lock.patternRequired())
        assertTrue(lock.verifyPattern(PATTERN))
        assertFalse(lock.patternRequired())
    }

    @Test
    fun `setting the clock back requires the pattern`() {
        configured()
        wall -= 60L * 60 * 1000
        assertTrue(lock.patternRequired())
    }

    @Test
    fun `without a recovery password the pattern is never forced`() {
        lock.setPattern(PATTERN)
        wall += PATTERN_REMINDER_MS * 2
        assertFalse(lock.patternRequired())
    }

    @Test
    fun `an existing user gets a full window after creating the password`() {
        store.values["app_pattern_hash"] = "x"
        store.values["app_pattern_salt"] = "y"
        lock.setRecoveryPassword(PASSWORD)
        assertFalse(lock.patternRequired())
    }

    @Test
    fun `disabling forgets both credentials and enabling needs both again`() {
        configured()
        lock.disableLock()
        assertEquals(LockStatus(enabled = false, hasPattern = false, hasPassword = false), lock.status())
        lock.setPattern(PATTERN)
        assertTrue(runCatching { lock.enableLock() }.isFailure)
        lock.setRecoveryPassword(PASSWORD)
        lock.enableLock()
        assertTrue(lock.status().enabled)
    }

    @Test
    fun `a legacy plain pattern is hashed and still unlocks`() {
        store.values["app_pattern"] = PATTERN
        lock.migrateLegacyPlaintextPattern()
        assertFalse(store.values.containsKey("app_pattern"))
        assertTrue(lock.verifyPattern(PATTERN))
    }

    @Test
    fun `returning without having left does not lock`() {
        assertFalse(lock.consumeShouldLock(0))
    }

    @Test
    fun `the app locks after the chosen time away, once`() {
        lock.recordBackground(forPicker = false)
        elapsed += 5 * 60_000L - 1
        assertFalse(lock.consumeShouldLock(5))
        lock.recordBackground(forPicker = false)
        elapsed += 5 * 60_000L
        assertTrue(lock.consumeShouldLock(5))
        assertFalse(lock.consumeShouldLock(5))
    }

    @Test
    fun `immediate locking spares a short picker visit but not a long one`() {
        lock.recordBackground(forPicker = false)
        assertTrue(lock.consumeShouldLock(0))
        lock.recordBackground(forPicker = true)
        elapsed += PICKER_GRACE_MS - 1
        assertFalse(lock.consumeShouldLock(0))
        lock.recordBackground(forPicker = true)
        elapsed += PICKER_GRACE_MS
        assertTrue(lock.consumeShouldLock(0))
    }

    @Test
    fun `a reboot while away locks`() {
        lock.recordBackground(forPicker = false)
        boot++
        elapsed = 10
        assertTrue(lock.consumeShouldLock(30))
    }
}
