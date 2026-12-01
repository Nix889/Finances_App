package com.example.myapplication.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.myapplication.domain.LockManager

/** The [LockManager] wired to the device clocks and the `finance_prefs` preferences (cleared by a full app reset). */
fun createLockManager(context: Context): LockManager {
    val app = context.applicationContext
    return LockManager(
        store = PrefsKeyValueStore(app, "finance_prefs"),
        elapsed = SystemClock::elapsedRealtime,
        wall = System::currentTimeMillis,
        bootCount = { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0) }
    )
}
