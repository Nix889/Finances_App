package com.example.myapplication.util

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.example.myapplication.domain.LockManager
import com.example.myapplication.domain.LockStore

/** [LockStore] in the `finance_prefs` SharedPreferences (cleared by a full app reset). */
private class PrefsLockStore(context: Context) : LockStore {
    private val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    override fun read(key: String): String? = prefs.getString(key, null)

    override fun write(values: Map<String, String?>) {
        val editor = prefs.edit()
        values.forEach { (key, value) -> if (value == null) editor.remove(key) else editor.putString(key, value) }
        // commit: a failed attempt must be on disk even if the process is killed right after it.
        editor.commit()
    }
}

/** The [LockManager] wired to the device clocks and preferences. */
fun createLockManager(context: Context): LockManager {
    val app = context.applicationContext
    return LockManager(
        store = PrefsLockStore(app),
        elapsed = SystemClock::elapsedRealtime,
        wall = System::currentTimeMillis,
        bootCount = { Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, 0) }
    )
}
