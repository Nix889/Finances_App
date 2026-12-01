package com.example.myapplication.util

import android.content.Context
import android.content.Intent
import androidx.room.RoomDatabase
import java.io.File

/**
 * Erases everything the user entered: the Room database, the legacy JSON files (which would otherwise be
 * imported again), the lock and the setup state; then restarts into a first-run state. Safety copies in
 * `filesDir/safety-backups` and the display settings are kept. Reachable only from Settings; callers must
 * verify the user, get explicit confirmation and save a safety copy first.
 */
fun performFullAppReset(context: Context, db: RoomDatabase) {
    db.close()
    context.deleteDatabase("finance-db")
    listOf(File(context.filesDir, "finance_data"), context.filesDir).forEach { dir ->
        dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }?.forEach { it.delete() }
    }
    // commit, not apply: the process exits right below and a pending write would be lost.
    context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    context.getSharedPreferences("migration_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    restartApp(context)
}

private fun restartApp(context: Context) {
    val packageManager = context.packageManager
    val launchIntent = packageManager.getLaunchIntentForPackage(context.packageName)
    val restartIntent = Intent.makeRestartActivityTask(launchIntent?.component)
    context.startActivity(restartIntent)
    Runtime.getRuntime().exit(0)
}
