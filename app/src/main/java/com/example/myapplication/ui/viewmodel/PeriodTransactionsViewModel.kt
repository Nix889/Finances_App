package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.repository.StatsRepository
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.domain.MonthSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** The transactions behind a Statistics number: any period, narrowed by category, type or wallet. */
class PeriodTransactionsViewModel(
    month: MonthSession,
    private val stats: StatsRepository
) : ViewModel() {

    /** Categories, subcategories and wallets, for labels. */
    val monthlyData: StateFlow<MonthlyData> = month.monthlyData

    fun transactions(period: Period, filter: PeriodFilter): Flow<List<Transaction>> =
        stats.getTransactionsForPeriod(period, filter)
}
