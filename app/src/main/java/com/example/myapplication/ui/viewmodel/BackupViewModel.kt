package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.AutoBackup
import com.example.myapplication.domain.BackupCopy
import com.example.myapplication.domain.BackupResult
import com.example.myapplication.domain.BackupService
import com.example.myapplication.domain.BackupStatus
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.RestoreOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Backups (automatic and manual), CSV export and restore. */
class BackupViewModel(
    month: MonthSession,
    private val backup: BackupService,
    private val events: AppEvents,
    private val appScope: AppScope,
    private val autoBackup: AutoBackup? = null
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear

    val backupStatus: StateFlow<BackupStatus> = autoBackup?.status ?: MutableStateFlow(BackupStatus())

    /** Shows a plain snackbar message (no Undo). */
    fun postMessage(message: String) = events.post(message)

    /** Runs [block] to the end even if the screen goes away, e.g. because the app locked. */
    fun runDetached(block: suspend () -> Unit) {
        appScope.launch { block() }
    }

    fun backUpNow() = runDetached {
        val result = autoBackup?.run(force = true) ?: return@runDetached
        postMessage(
            when (result) {
                BackupResult.SAVED, BackupResult.UNCHANGED -> "Backup saved."
                BackupResult.EMPTY -> "There is nothing to back up yet."
                BackupResult.FAILED -> "The backup failed."
            }
        )
    }

    /** @param uri the folder returned by the system folder picker. */
    fun useBackupFolder(uri: String) = runDetached {
        val result = autoBackup?.useFolder(uri) ?: return@runDetached
        postMessage(if (result == BackupResult.FAILED) "Could not back up to that folder." else "Backup folder set.")
    }

    fun stopUsingBackupFolder() = runDetached { autoBackup?.stopUsingFolder() }

    suspend fun backupCopies(): List<BackupCopy> = autoBackup?.copies().orEmpty()

    suspend fun readCopy(copy: BackupCopy): String? = autoBackup?.read(copy)

    suspend fun createBackupJson(currencyCode: String): String = backup.createBackupJson(currencyCode)

    suspend fun createCsv(monthYear: String?, currencyCode: String): String = backup.createCsv(monthYear, currencyCode)

    suspend fun restore(text: String): RestoreOutcome = backup.restore(text)

    /** @return a message describing the result, suitable for a snackbar. */
    suspend fun restoreFromText(text: String): String = backup.restoreFromText(text)
}
