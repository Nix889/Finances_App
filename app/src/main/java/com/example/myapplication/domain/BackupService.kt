package com.example.myapplication.domain

import com.example.myapplication.data.backup.BACKUP_FORMAT_VERSION
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.backup.checkIntegrity
import com.example.myapplication.data.repository.BackupRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Backup JSON, CSV export and restore, on a background dispatcher, returning messages fit for a snackbar. */
class BackupService(
    private val repository: BackupRepository,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Stores a copy of the current data (backup JSON) before a restore replaces it; throws when it cannot. */
    private val saveSafetyCopy: (json: String) -> Unit = {},
    /** Same, before the user erases all data. */
    private val saveResetCopy: (json: String) -> Unit = {},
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

    /** @return false when the copy could not be saved, in which case the data must not be erased. */
    suspend fun saveCopyBeforeReset(currencyCode: String): Boolean = withContext(dispatcher) {
        try {
            saveResetCopy(BackupCodec.toJson(repository.readBackup(currencyCode)))
            true
        } catch (e: Exception) {
            logError("Could not save a safety copy before erasing", e)
            false
        }
    }

    /**
     * Restores a backup file, replacing ALL data. A copy of the current data is saved first; when that or
     * the restore fails, nothing is changed.
     * @return a message describing the result, suitable for a snackbar.
     */
    suspend fun restoreFromText(text: String): String = withContext(dispatcher) {
        val bundle = BackupCodec.fromJson(text) ?: return@withContext "That file is not a valid backup."
        if (bundle.backupVersion > BACKUP_FORMAT_VERSION) {
            return@withContext "This backup was made by a newer version of the app."
        }
        val integrity = bundle.checkIntegrity()
        integrity.blocking?.let {
            return@withContext "This backup is inconsistent ($it); your existing data was not changed."
        }
        try {
            saveSafetyCopy(BackupCodec.toJson(repository.readBackup(bundle.currencyCode)))
        } catch (e: Exception) {
            logError("Could not save a safety copy before restoring", e)
            return@withContext "Could not save a safety copy of your current data, so nothing was changed."
        }
        try {
            repository.restoreBackup(bundle)
        } catch (e: Exception) {
            logError("Backup restore failed", e)
            return@withContext "Restore failed; your existing data was not changed."
        }
        buildString {
            append("Backup restored (${bundle.transactions.size} transactions). A copy of your previous data was kept in the app's storage.")
            if (integrity.orphanTransactions > 0) {
                append(" ${integrity.orphanTransactions} transactions refer to a wallet that is not in the backup.")
            }
        }
    }
}
