package com.example.myapplication.data.repository

import android.content.Context
import android.util.Log
import com.example.myapplication.data.model.MonthlyData
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "MigratingFinanceRepo"
private const val KEY_MIGRATED = "is_migrated_to_sql_v2"
private const val KEY_HANDLED = "handled_legacy_files"

/**
 * Wraps [RoomFinanceRepository] (the live data store) and, on first launch only, does a
 * best-effort one-time import of any legacy per-month JSON files left over from the app's
 * pre-Room storage format (app-internal `finance_data/` files only - the old "pick an
 * external folder" onboarding step and its SAF scanning were removed, since that folder was
 * never actually read again after the original one-time migration anyway).
 *
 * Importing a month REPLACES that month's transactions, so each file is imported at most once: the
 * files already dealt with are remembered, and a file that cannot be parsed is not tried again.
 * Only a failure that may pass (I/O, database) is retried on the next launch, and then only for
 * that file.
 *
 * Delegates every [FinanceRepository] call straight through to [roomRepository] via Kotlin
 * interface delegation, so this class only needs to contain the migration side-effect.
 */
class MigratingFinanceRepository(
    private val context: Context,
    private val moshi: Moshi,
    private val roomRepository: RoomFinanceRepository
) : FinanceRepository by roomRepository {

    private enum class Outcome { DONE, RETRY }

    private val prefs = context.getSharedPreferences("migration_prefs", Context.MODE_PRIVATE)

    init {
        val isMigrated = prefs.getBoolean(KEY_MIGRATED, false)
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

            val handled = prefs.getStringSet(KEY_HANDLED, emptySet()).orEmpty().toMutableSet()
            var allHandled = true
            candidates.forEach { file ->
                val key = "${file.parentFile?.name}/${file.name}"
                if (key in handled) return@forEach
                when (importFile(file)) {
                    Outcome.DONE -> handled += key
                    Outcome.RETRY -> allHandled = false
                }
            }

            prefs.edit().putStringSet(KEY_HANDLED, handled).putBoolean(KEY_MIGRATED, allHandled).apply()
        }
    }

    private suspend fun importFile(file: File): Outcome {
        return try {
            val data = moshi.adapter(MonthlyData::class.java).fromJson(file.readText())
            if (data != null) roomRepository.saveMonthlyData(data)
            Outcome.DONE
        } catch (e: JsonDataException) {
            Log.e(TAG, "Legacy JSON file ${file.name} is not a month file; skipped for good", e)
            Outcome.DONE
        } catch (e: JsonEncodingException) {
            Log.e(TAG, "Legacy JSON file ${file.name} is not valid JSON; skipped for good", e)
            Outcome.DONE
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import legacy JSON file ${file.name}; will retry it", e)
            Outcome.RETRY
        }
    }
}
