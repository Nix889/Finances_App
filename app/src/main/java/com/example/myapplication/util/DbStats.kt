package com.example.myapplication.util

import java.util.concurrent.atomic.AtomicInteger

/**
 * Debug-only SQL statement counter. MainActivity registers a Room query callback that increments
 * [statements] when the app is debuggable; repository code logs deltas around heavy operations
 * (tag "DbStats") so performance changes can be measured with `adb logcat -s DbStats`.
 */
object DbStats {
    val statements = AtomicInteger()
    @Volatile var enabled = false
}
