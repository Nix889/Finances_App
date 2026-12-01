package com.example.myapplication.app

import android.content.Context
import com.example.myapplication.data.repository.FinanceRepository
import com.example.myapplication.data.settings.SettingsRepository
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.AutoBackup
import com.example.myapplication.domain.KeyValueStore
import com.example.myapplication.domain.MemoryKeyValueStore
import com.example.myapplication.domain.QuickPicks
import com.example.myapplication.domain.BackupService
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.ManageBalanceHistory
import com.example.myapplication.domain.BudgetRollover
import com.example.myapplication.domain.BudgetRolloverStore
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.ConfirmRecurring
import com.example.myapplication.domain.ManageRecurring
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.RecurringSession
import com.example.myapplication.domain.RecordTransactions
import com.example.myapplication.domain.SavingsSession
import com.example.myapplication.domain.UpdateWallet
import com.example.myapplication.data.backup.SafetyBackups
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * Hand-written dependency container: one per process (owned by [FinanceApp]), so the database, the
 * selected month and the snackbar bus survive rotation and navigation. ViewModels receive what they
 * need from here through [AppViewModelFactory]; tests build their own with fakes.
 *
 * [scope] is the app-lifetime scope. Anything that must finish even after its screen is closed (a
 * save followed by navigating back, an Undo run from the app-wide snackbar) runs on it, never on a
 * ViewModel scope.
 */
class AppContainer(
    val repository: FinanceRepository,
    val settingsRepository: SettingsRepository,
    rolloverStore: BudgetRolloverStore,
    scope: CoroutineScope,
    logError: (message: String, error: Throwable) -> Unit = { _, _ -> },
    /** Where a copy of the data is kept before a restore replaces it; null (tests) keeps none. */
    safetyBackupDir: java.io.File? = null,
    /** Automatic copies; null (tests) makes none. */
    val autoBackup: AutoBackup? = null,
    /** Where the pinned shortcuts are kept. */
    quickPickStore: KeyValueStore = MemoryKeyValueStore()
) {
    val appScope = AppScope(scope)
    val events = AppEvents()

    val monthSession = MonthSession(repository, scope)
    val savingsSession = SavingsSession(repository, scope)

    val recordTransactions = RecordTransactions(repository, events, appScope)
    val updateWallet = UpdateWallet(repository, repository, events)
    val budgetRollover = BudgetRollover(repository, rolloverStore)
    val potActions = PotActions(repository, events, appScope)
    private val safetyBackups = safetyBackupDir?.let { SafetyBackups(it) }
    private val resetBackups = safetyBackupDir?.let { SafetyBackups(it, prefix = SafetyBackups.BEFORE_ERASE) }
    val backupService = BackupService(
        repository,
        saveSafetyCopy = { json -> safetyBackups?.save(json) },
        saveResetCopy = { json -> resetBackups?.save(json) },
        logError = logError
    )

    /** Shortcuts for the combinations used most over the last 90 days, plus the pinned ones. */
    val quickPicks = QuickPicks(
        frequent = flow {
            val cutoff = System.currentTimeMillis() - 90L * 24 * 60 * 60 * 1000
            emitAll(repository.getFrequentCombos(cutoff, 12))
        },
        store = quickPickStore,
        scope = scope
    )

    val balanceSession = BalanceSession(repository, scope)
    val manageBalanceHistory = ManageBalanceHistory(repository, repository, events, appScope)

    val recurringSession = RecurringSession(repository, scope)
    val confirmRecurring = ConfirmRecurring(repository, repository, events, appScope)
    val manageRecurring = ManageRecurring(repository, events, appScope)
}

/** Remembers the last confirmed budget month in the `finance_prefs` SharedPreferences (cleared by a full app reset). */
class PrefsBudgetRolloverStore(context: Context) : BudgetRolloverStore {
    private val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    override fun lastConfirmedMonth(): String? = prefs.getString(KEY, "")?.takeIf { it.isNotEmpty() }

    override fun setLastConfirmedMonth(month: String) {
        prefs.edit().putString(KEY, month).apply()
    }

    private companion object {
        const val KEY = "last_confirmed_budget_month"
    }
}
