package com.example.myapplication.util

import android.content.Context
import android.content.Intent
import androidx.room.RoomDatabase

/**
 * Recovery path for a forgotten pattern: since the pattern is now a one-way hash (see
 * [PatternSecurity]), there is no way to recover or reset it in place. The only honest
 * escape hatch is a full local wipe - clears every SharedPreferences file this app owns and
 * deletes the Room database, then restarts the app into a clean first-run state. Callers must
 * get explicit, unambiguous user confirmation before invoking this: it is irreversible.
 */
fun performFullAppReset(context: Context, db: RoomDatabase) {
    db.close()
    context.deleteDatabase("finance-db")
    context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    context.getSharedPreferences("migration_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    restartApp(context)
}

private fun restartApp(context: Context) {
    val packageManager = context.packageManager
    val launchIntent = packageManager.getLaunchIntentForPackage(context.packageName)
    val restartIntent = Intent.makeRestartActivityTask(launchIntent?.component)
    context.startActivity(restartIntent)
    Runtime.getRuntime().exit(0)
}
