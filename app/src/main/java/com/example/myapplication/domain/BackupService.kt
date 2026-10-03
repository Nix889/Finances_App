package com.example.myapplication.domain

import com.example.myapplication.data.backup.BACKUP_FORMAT_VERSION
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.repository.BackupRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Backup JSON, CSV export and restore, on a background dispatcher, returning messages fit for a snackbar. */
class BackupService(
    private val repository: BackupRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val logError: (message: String, error: Throwable) -> Unit = { _, _ -> }
) {

    /** Serialises the whole database to backup JSON. */
    suspend fun createBackupJson(currencyCode: String): String = withContext(dispatcher) {
        BackupCodec.toJson(repository.readBackup(currencyCode))
    }

    /** CSV of one month's transactions ("yyyy-MM") or of all when [monthYear] is null. */
    suspend fun createCsv(monthYear: String?, currencyCode: String): String = withContext(dispatcher) {
        BackupCodec.toCsv(repository.readBackup(currencyCode), monthYear)
    }

    /**
     * Restores a backup file (replaces ALL data) or, for older exports, imports a single month.
     * @return a message describing the result, suitable for a snackbar.
     */
    suspend fun restoreFromText(text: String): String = withContext(dispatcher) {
        val bundle = BackupCodec.fromJson(text)
        when {
            bundle != null && bundle.backupVersion > BACKUP_FORMAT_VERSION ->
                "This backup was made by a newer version of the app."
            bundle != null -> try {
                repository.restoreBackup(bundle)
                "Backup restored (${bundle.transactions.size} transactions)."
            } catch (e: Exception) {
                logError("Backup restore failed", e)
                "Restore failed; your existing data was not changed."
            }
            else -> try {
                val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                val data = moshi.adapter(MonthlyData::class.java).fromJson(text)
                if (data != null) {
                    repository.saveMonthlyData(data)
                    "Imported ${data.monthYear}."
                } else "That file is not a valid export."
            } catch (e: Exception) {
                logError("Failed to import JSON data", e)
                "That file is not a valid export."
            }
        }
    }
}
