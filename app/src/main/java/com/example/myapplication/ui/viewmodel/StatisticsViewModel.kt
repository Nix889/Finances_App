package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.repository.StatsRepository
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The statistics screen (rebuilt on `Period` and `StatRow` in a later phase). */
class StatisticsViewModel(
    private val month: MonthSession,
    savings: SavingsSession,
    balance: BalanceSession,
    private val stats: StatsRepository
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear
    val monthlyData: StateFlow<MonthlyData> = month.monthlyData
    val plannedSavings: StateFlow<Double> = savings.plannedSavings

    /** Unsettled untracked differences between balance checkpoints (for the footnote). */
    val balanceGaps: StateFlow<List<BalanceGap>> = balance.gaps

    fun changeMonth(monthYear: String) = month.changeMonth(monthYear)

    fun getTransactionsForRange(start: String, end: String): Flow<List<Transaction>> =
        stats.getTransactionsForRange(start, end)
}
