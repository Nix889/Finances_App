package com.example.myapplication.util

import android.os.SystemClock

/**
 * Opening a system file picker (export, import) sends the app to the background, which would count as leaving
 * the app and lock it on return when the auto-lock is "Immediately". Arm the guard right before launching a
 * picker; the activity's next stop is then recorded as a picker visit, which gets a short grace period before
 * locking (see `LockManager.consumeShouldLock`). Only a stop within [windowMillis] of arming counts, so a
 * picker that never opened cannot soften a later real backgrounding.
 */
class ScreenLockGuard(
    private val windowMillis: Long = 10_000L,
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    @Volatile
    private var armedAt: Long = NOT_ARMED

    fun armForSystemPicker() {
        armedAt = now()
    }

    /** True once, when the app stops soon after [armForSystemPicker]. */
    fun consumeStop(): Boolean {
        val armed = armedAt
        armedAt = NOT_ARMED
        return armed != NOT_ARMED && now() - armed <= windowMillis
    }

    private companion object {
        const val NOT_ARMED = Long.MIN_VALUE
    }
}

/** Shared by the activity (which reads it on stop) and the screens that launch pickers. */
val screenLockGuard = ScreenLockGuard()
