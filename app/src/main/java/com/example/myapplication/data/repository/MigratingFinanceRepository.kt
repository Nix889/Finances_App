package com.example.myapplication.data.repository

import android.content.Context
import android.util.Log
import com.example.myapplication.data.model.MonthlyData
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "MigratingFinanceRepo"

/**
 * Wraps [RoomFinanceRepository] (the live data store) and, on first launch only, does a
 * best-effort one-time import of any legacy per-month JSON files left over from the app's
 * pre-Room storage format (app-internal `finance_data/` files only - the old "pick an
 * external folder" onboarding step and its SAF scanning were removed, since that folder was
 * never actually read again after the original one-time migration anyway).
 *
 * Delegates every [FinanceRepository] call straight through to [roomRepository] via Kotlin
 * interface delegation, so this class only needs to contain the migration side-effect.
 */
class MigratingFinanceRepository(
    private val context: Context,
    private val moshi: Moshi,
    private val roomRepository: RoomFinanceRepository
) : FinanceRepository by roomRepository {

    private val prefs = context.getSharedPreferences("migration_prefs", Context.MODE_PRIVATE)

    init {
        val isMigrated = prefs.getBoolean("is_migrated_to_sql_v2", false)
        if (!isMigrated) {
            migrateData()
        }
    }

    private fun migrateData() {
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            val candidates = mutableListOf<File>()
            File(context.filesDir, "finance_data")
                .takeIf { it.exists() }
                ?.listFiles { _, name -> name.endsWith(".json") }
                ?.let { candidates.addAll(it) }
            context.filesDir
                .listFiles { _, name -> name.endsWith(".json") }
                ?.let { candidates.addAll(it) }

            var allSucceeded = true
            candidates.forEach { file ->
                val imported = importFile(file)
                if (!imported) allSucceeded = false
            }

            // Only mark migration complete once every discovered file imported cleanly -
            // a partial failure now retries (harmlessly, since saveMonthlyData replaces
            // per-month) on the next launch instead of being silently marked "done".
            if (allSucceeded) {
                prefs.edit().putBoolean("is_migrated_to_sql_v2", true).apply()
            }
        }
    }

    private suspend fun importFile(file: File): Boolean {
        return try {
            val jsonContent = file.readText()
            val data = moshi.adapter(MonthlyData::class.java).fromJson(jsonContent)
            if (data != null) {
                roomRepository.saveMonthlyData(data)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import legacy JSON file ${file.name}", e)
            false
        }
    }
}
