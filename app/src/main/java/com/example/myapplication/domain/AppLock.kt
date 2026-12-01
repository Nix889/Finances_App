package com.example.myapplication.domain

import com.example.myapplication.util.PatternSecurity

const val MIN_PATTERN_DOTS = 4
const val MIN_PASSWORD_LENGTH = 6

private const val FAILURES_BEFORE_LOCKOUT = 5
private const val BASE_LOCKOUT_MS = 30_000L
const val MAX_LOCKOUT_MS = 300_000L

/** The pattern is asked again, instead of biometrics, once it has not been used for this long. */
const val PATTERN_REMINDER_MS = 3L * 24 * 60 * 60 * 1000

/** A clock sync may move the wall clock back a little; more than this asks for the pattern. */
private const val CLOCK_TOLERANCE_MS = 5L * 60 * 1000

/** How long a system file picker may stay open before returning from it asks to unlock. */
const val PICKER_GRACE_MS = 2L * 60 * 1000

/** How long the app waits after [failures] wrong attempts in a row; never more than [MAX_LOCKOUT_MS]. */
fun lockoutDurationMillis(failures: Int): Long {
    if (failures < FAILURES_BEFORE_LOCKOUT) return 0L
    // The shift is capped so a large failure count can never overflow into "no wait".
    val doublings = minOf(failures - FAILURES_BEFORE_LOCKOUT, 4)
    return minOf(BASE_LOCKOUT_MS shl doublings, MAX_LOCKOUT_MS)
}

/** The two secrets that unlock the app. Each counts its own failed attempts. */
enum class LockSecret(val prefix: String, val hashKey: String, val saltKey: String) {
    PATTERN("pattern", "app_pattern_hash", "app_pattern_salt"),
    PASSWORD("password", "recovery_hash", "recovery_salt")
}

data class LockStatus(val enabled: Boolean, val hasPattern: Boolean, val hasPassword: Boolean)

/** String key-value storage for the lock; backed by SharedPreferences in the app. */
interface LockStore {
    fun read(key: String): String?

    /** Writes every entry at once; a null value removes the key. */
    fun write(values: Map<String, String?>)
}

/**
 * All the rules of the app lock: credentials, wait after wrong attempts, the periodic pattern reminder
 * and re-locking after the app was in the background. No Android dependencies, so it is unit tested.
 *
 * @param elapsed milliseconds since boot (cannot be changed by the user, restarts on reboot)
 * @param wall wall clock milliseconds (survives reboot)
 * @param bootCount changes on every reboot, which tells whether a stored [elapsed] value is still comparable
 */
class LockManager(
    private val store: LockStore,
    private val elapsed: () -> Long,
    private val wall: () -> Long,
    private val bootCount: () -> Int
) {

    fun status() = LockStatus(
        enabled = store.read(KEY_ENABLED) != "false",
        hasPattern = has(LockSecret.PATTERN),
        hasPassword = has(LockSecret.PASSWORD)
    )

    // ---- credentials ------------------------------------------------------------------------

    fun setPattern(pattern: String) {
        require(pattern.length >= MIN_PATTERN_DOTS) { "Pattern too short" }
        store.write(
            credential(LockSecret.PATTERN, pattern) + clearedAttempts(LockSecret.PATTERN) +
                (KEY_LAST_PATTERN to wall().toString())
        )
    }

    fun setRecoveryPassword(password: String) {
        require(password.length >= MIN_PASSWORD_LENGTH) { "Password too short" }
        val startWindow = if (store.read(KEY_LAST_PATTERN) == null) mapOf(KEY_LAST_PATTERN to wall().toString()) else emptyMap()
        store.write(credential(LockSecret.PASSWORD, password) + clearedAttempts(LockSecret.PASSWORD) + startWindow)
    }

    /** False when wrong, or when a wait is running (such an attempt is not checked nor counted). */
    fun verifyPattern(pattern: String): Boolean {
        val ok = attempt(LockSecret.PATTERN, pattern)
        if (ok) store.write(mapOf(KEY_LAST_PATTERN to wall().toString()))
        return ok
    }

    fun verifyRecoveryPassword(password: String): Boolean = attempt(LockSecret.PASSWORD, password)

    fun onBiometricSuccess() = store.write(clearedAttempts(LockSecret.PATTERN))

    /**
     * True when biometrics must give way to the pattern, so it is not forgotten. Never true without a
     * recovery password: someone who forgot the pattern before creating one must still be able to get in.
     */
    fun patternRequired(): Boolean {
        if (!has(LockSecret.PASSWORD)) return false
        val last = store.read(KEY_LAST_PATTERN)?.toLongOrNull() ?: return true
        val since = wall() - last
        return since >= PATTERN_REMINDER_MS || since < -CLOCK_TOLERANCE_MS
    }

    /** Turns the lock on; both credentials must have been set first. */
    fun enableLock() {
        check(has(LockSecret.PATTERN) && has(LockSecret.PASSWORD)) { "Set a pattern and a password first" }
        store.write(mapOf(KEY_ENABLED to "true"))
    }

    /** Turns the lock off and forgets both credentials. */
    fun disableLock() {
        val removed = LockSecret.entries.flatMap { listOf(it.hashKey, it.saltKey) + clearedAttempts(it).keys }
        store.write(removed.associateWith { null } + (KEY_LAST_PATTERN to null) + (KEY_ENABLED to "false"))
    }

    /** Replaces the plain-text pattern stored by early versions with its hash. */
    fun migrateLegacyPlaintextPattern() {
        val legacy = store.read(KEY_LEGACY_PATTERN) ?: return
        val hashed = if (has(LockSecret.PATTERN)) emptyMap() else credential(LockSecret.PATTERN, legacy)
        store.write(hashed + (KEY_LEGACY_PATTERN to null))
    }

    // ---- wait after wrong attempts ------------------------------------------------------------

    /**
     * Milliseconds still to wait before [secret] can be tried again. A reboot restarts the current wait
     * (so it cannot be skipped by rebooting) and it can never exceed the duration earned by the failures.
     */
    fun lockoutRemainingMillis(secret: LockSecret): Long {
        val until = store.read(secret.untilKey)?.toLongOrNull() ?: return 0L
        val duration = lockoutDurationMillis(failures(secret))
        val now = elapsed()
        val sameBoot = store.read(secret.bootKey)?.toIntOrNull() == bootCount()
        val effective = if (!sameBoot || until - now > duration) {
            (now + duration).also { store.write(waitUntil(secret, it)) }
        } else until
        if (effective <= now) {
            store.write(mapOf(secret.untilKey to null, secret.bootKey to null))
            return 0L
        }
        return effective - now
    }

    private fun attempt(secret: LockSecret, value: String): Boolean {
        if (lockoutRemainingMillis(secret) > 0) return false
        val hash = store.read(secret.hashKey) ?: return false
        val salt = store.read(secret.saltKey) ?: return false
        if (PatternSecurity.verify(value, salt, hash)) {
            store.write(clearedAttempts(secret))
            return true
        }
        val count = failures(secret) + 1
        val duration = lockoutDurationMillis(count)
        val wait = if (duration > 0) waitUntil(secret, elapsed() + duration) else emptyMap()
        store.write(wait + (secret.failuresKey to count.toString()))
        return false
    }

    // ---- re-lock after background -------------------------------------------------------------

    /** Remembers when the app left the foreground. [forPicker] marks that only a system file picker covered it. */
    fun recordBackground(forPicker: Boolean) {
        store.write(
            mapOf(
                KEY_BACKGROUND_AT to elapsed().toString(),
                KEY_BACKGROUND_BOOT to bootCount().toString(),
                KEY_BACKGROUND_PICKER to forPicker.toString()
            )
        )
    }

    /** Called when the app returns: true when it was away long enough to lock again. Forgets the record. */
    fun consumeShouldLock(autoLockMinutes: Int): Boolean {
        val at = store.read(KEY_BACKGROUND_AT)?.toLongOrNull() ?: return false
        val boot = store.read(KEY_BACKGROUND_BOOT)?.toIntOrNull()
        val forPicker = store.read(KEY_BACKGROUND_PICKER) == "true"
        store.write(mapOf(KEY_BACKGROUND_AT to null, KEY_BACKGROUND_BOOT to null, KEY_BACKGROUND_PICKER to null))
        if (boot != bootCount()) return true
        val limit = maxOf(autoLockMinutes * 60_000L, if (forPicker) PICKER_GRACE_MS else 0L)
        return elapsed() - at >= limit
    }

    // ---- storage helpers ----------------------------------------------------------------------

    private fun has(secret: LockSecret) = store.read(secret.hashKey) != null && store.read(secret.saltKey) != null

    private fun failures(secret: LockSecret) = store.read(secret.failuresKey)?.toIntOrNull() ?: 0

    private fun credential(secret: LockSecret, value: String): Map<String, String?> {
        val salt = PatternSecurity.generateSalt()
        return mapOf(secret.hashKey to PatternSecurity.hash(value, salt), secret.saltKey to salt)
    }

    private fun waitUntil(secret: LockSecret, until: Long): Map<String, String?> =
        mapOf(secret.untilKey to until.toString(), secret.bootKey to bootCount().toString())

    private fun clearedAttempts(secret: LockSecret): Map<String, String?> =
        mapOf(secret.failuresKey to null, secret.untilKey to null, secret.bootKey to null)

    private val LockSecret.failuresKey get() = "${prefix}_failures"
    private val LockSecret.untilKey get() = "${prefix}_wait_until"
    private val LockSecret.bootKey get() = "${prefix}_wait_boot"

    private companion object {
        const val KEY_ENABLED = "lock_enabled"
        const val KEY_LEGACY_PATTERN = "app_pattern"
        const val KEY_LAST_PATTERN = "last_pattern_use"
        const val KEY_BACKGROUND_AT = "background_at"
        const val KEY_BACKGROUND_BOOT = "background_boot"
        const val KEY_BACKGROUND_PICKER = "background_picker"
    }
}
