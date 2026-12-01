package com.example.myapplication.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.ui.viewmodel.CategoriesViewModel
import com.example.myapplication.ui.viewmodel.HomeViewModel
import com.example.myapplication.ui.viewmodel.LoansViewModel
import com.example.myapplication.ui.viewmodel.PeriodTransactionsViewModel
import com.example.myapplication.ui.viewmodel.RecurringViewModel
import com.example.myapplication.ui.viewmodel.SavingsViewModel
import com.example.myapplication.ui.viewmodel.SettingsViewModel
import com.example.myapplication.ui.viewmodel.StatisticsViewModel
import com.example.myapplication.ui.viewmodel.TransactionsViewModel
import com.example.myapplication.ui.viewmodel.WalletHistoryViewModel
import com.example.myapplication.ui.viewmodel.WalletsViewModel

/** Creates every ViewModel from the [AppContainer]. Screens call `viewModel(factory = ...)` inside their navigation destination. */
class AppViewModelFactory(private val c: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(HomeViewModel::class.java) ->
            HomeViewModel(c.monthSession, c.savingsSession, c.balanceSession, c.repository, c.potActions, c.budgetRollover, c.recurringSession, c.confirmRecurring, c.appScope, quickPicks = c.quickPicks)
        modelClass.isAssignableFrom(RecurringViewModel::class.java) ->
            RecurringViewModel(c.monthSession, c.recurringSession, c.confirmRecurring, c.manageRecurring, c.repository, c.appScope)
        modelClass.isAssignableFrom(TransactionsViewModel::class.java) ->
            TransactionsViewModel(c.monthSession, c.savingsSession, c.balanceSession, c.recordTransactions, c.potActions, c.repository, c.repository, c.appScope, c.quickPicks)
        modelClass.isAssignableFrom(WalletsViewModel::class.java) ->
            WalletsViewModel(c.monthSession, c.savingsSession, c.balanceSession, c.repository, c.updateWallet, c.appScope)
        modelClass.isAssignableFrom(CategoriesViewModel::class.java) ->
            CategoriesViewModel(c.monthSession, c.repository, c.appScope)
        modelClass.isAssignableFrom(LoansViewModel::class.java) ->
            LoansViewModel(c.monthSession, c.repository, c.repository, c.appScope)
        modelClass.isAssignableFrom(SavingsViewModel::class.java) ->
            SavingsViewModel(c.monthSession, c.savingsSession, c.potActions, c.appScope)
        modelClass.isAssignableFrom(StatisticsViewModel::class.java) ->
            StatisticsViewModel(c.monthSession, c.balanceSession, c.repository, savings = c.savingsSession)
        modelClass.isAssignableFrom(PeriodTransactionsViewModel::class.java) ->
            PeriodTransactionsViewModel(c.monthSession, c.repository)
        modelClass.isAssignableFrom(WalletHistoryViewModel::class.java) ->
            WalletHistoryViewModel(c.monthSession, c.balanceSession, c.manageBalanceHistory, c.appScope)
        modelClass.isAssignableFrom(BackupViewModel::class.java) ->
            BackupViewModel(c.monthSession, c.backupService, c.events, c.appScope, c.autoBackup)
        modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
            SettingsViewModel(c.settingsRepository)
        else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    } as T
}
