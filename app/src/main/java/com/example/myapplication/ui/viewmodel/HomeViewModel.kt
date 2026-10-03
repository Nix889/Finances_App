package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.BudgetRollover
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The dashboard: the selected month, planned savings and the once-a-month budget copy prompt. */
class HomeViewModel(
    private val month: MonthSession,
    savings: SavingsSession,
    balance: BalanceSession,
    private val rollover: BudgetRollover,
    private val appScope: AppScope
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear
    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val plannedSavings: StateFlow<Double> = savings.plannedSavings

    /** Unsettled untracked differences between balance checkpoints (see the wallet history hub). */
    val balanceGaps: StateFlow<List<BalanceGap>> = balance.gaps

    fun changeMonth(monthYear: String) = month.changeMonth(monthYear)

    private val _showBudgetConfirmation = MutableStateFlow(false)
    val showBudgetConfirmation: StateFlow<Boolean> = _showBudgetConfirmation.asStateFlow()

    /** Shows the prompt when the real current month is on screen and has not been handled yet. */
    fun checkMonthlyBudgetConfirmation() {
        if (rollover.shouldPrompt(month.currentMonthYear.value)) _showBudgetConfirmation.value = true
    }

    fun confirmMonthlyBudget(copyFromPreviousMonth: Boolean) {
        val current = month.currentMonthYear.value
        _showBudgetConfirmation.value = false
        appScope.launch { rollover.confirm(current, copyFromPreviousMonth) }
    }

    fun dismissBudgetConfirmation() {
        rollover.dismiss(month.currentMonthYear.value)
        _showBudgetConfirmation.value = false
    }
}
