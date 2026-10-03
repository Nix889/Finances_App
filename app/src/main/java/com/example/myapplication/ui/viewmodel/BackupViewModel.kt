package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.BackupService
import com.example.myapplication.domain.MonthSession
import kotlinx.coroutines.flow.StateFlow

/** Backup, CSV export and restore for Settings and the savings reset. */
class BackupViewModel(
    month: MonthSession,
    private val backup: BackupService,
    private val events: AppEvents
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear

    /** Shows a plain snackbar message (no Undo). */
    fun postMessage(message: String) = events.post(message)

    suspend fun createBackupJson(currencyCode: String): String = backup.createBackupJson(currencyCode)

    suspend fun createCsv(monthYear: String?, currencyCode: String): String = backup.createCsv(monthYear, currencyCode)

    /** @return a message describing the result, suitable for a snackbar. */
    suspend fun restoreFromText(text: String): String = backup.restoreFromText(text)
}
