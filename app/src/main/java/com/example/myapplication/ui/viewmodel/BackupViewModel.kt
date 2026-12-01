package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BackupService
import com.example.myapplication.domain.MonthSession
import kotlinx.coroutines.flow.StateFlow

/** Backup, CSV export and restore for Settings. */
class BackupViewModel(
    month: MonthSession,
    private val backup: BackupService,
    private val events: AppEvents,
    private val appScope: AppScope
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear

    /** Shows a plain snackbar message (no Undo). */
    fun postMessage(message: String) = events.post(message)

    /** Runs [block] to the end even if the screen goes away, e.g. because the app locked. */
    fun runDetached(block: suspend () -> Unit) {
        appScope.launch { block() }
    }

    suspend fun createBackupJson(currencyCode: String): String = backup.createBackupJson(currencyCode)

    suspend fun createCsv(monthYear: String?, currencyCode: String): String = backup.createCsv(monthYear, currencyCode)

    /** @return a message describing the result, suitable for a snackbar. */
    suspend fun restoreFromText(text: String): String = backup.restoreFromText(text)
}
