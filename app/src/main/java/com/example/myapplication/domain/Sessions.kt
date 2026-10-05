package com.example.myapplication.domain

import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.repository.MonthRepository
import com.example.myapplication.data.repository.SavingsRepository
import com.example.myapplication.data.savings.plannedSavings
import com.example.myapplication.data.savings.potBalances
import com.example.myapplication.data.savings.walletReserved
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

private const val STOP_TIMEOUT_MS = 5_000L

/**
 * The month shown on screen and its loaded data, shared by every screen so Home, Transactions and
 * Statistics always agree. Lives for the whole process; collection stops 5 s after the last screen
 * stops observing.
 */
class MonthSession(
    repository: MonthRepository,
    scope: CoroutineScope,
    initialMonth: String = YearMonth.now().toString()
) {
    private val _currentMonthYear = MutableStateFlow(initialMonth)
    val currentMonthYear: StateFlow<String> = _currentMonthYear.asStateFlow()

    /** What [monthlyData] holds until the database has answered; it looks like an empty app, so screens must not show it. */
    private val placeholder = MonthlyData(initialMonth)

    @OptIn(ExperimentalCoroutinesApi::class)
    val monthlyData: StateFlow<MonthlyData> = _currentMonthYear
        .flatMapLatest { repository.getMonthlyData(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), placeholder)

    /** True while [data] is the empty stand-in from before the first database answer. */
    fun isPlaceholder(data: MonthlyData): Boolean = data === placeholder

    init {
        // Every category needs its "General" subcategory; this used to piggy-back on month seeding.
        scope.launch { repository.reconcileGeneralSubcategories() }
    }

    fun changeMonth(monthYear: String) {
        _currentMonthYear.value = monthYear
    }
}

/** Saving pots, their entries and the figures derived from them, shared by every screen that shows savings. */
class SavingsSession(
    private val repository: SavingsRepository,
    scope: CoroutineScope
) {
    val pots: StateFlow<List<SavingPot>> = repository.getSavingPots()
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val entries: StateFlow<List<SavingEntry>> = repository.getSavingEntries()
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** potId -> balance (sum of its entries). */
    val potBalances: StateFlow<Map<String, Double>> = combine(pots, entries) { p, e -> potBalances(p, e) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /** walletId -> amount reserved by that wallet's active pots. */
    val walletReserved: StateFlow<Map<String, Double>> = combine(pots, potBalances) { p, balances ->
        p.map { it.walletId }.distinct().associateWith { walletReserved(it, p, balances) }
    }.stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /** "Planned savings this month": the fixed monthly amounts of active pots. */
    val plannedSavings: StateFlow<Double> = pots
        .map { plannedSavings(it) }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0.0)


    fun entriesForPot(potId: String): Flow<List<SavingEntry>> = repository.getSavingEntriesForPot(potId)
}

/** Balance checkpoints and the untracked differences between them, shared by Home, Wallets, Statistics and the history hub. */
class BalanceSession(
    repository: com.example.myapplication.data.repository.WalletRepository,
    scope: CoroutineScope
) {
    val timeline: StateFlow<com.example.myapplication.data.balance.BalanceTimeline> = repository.getBalanceTimeline()
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), com.example.myapplication.data.balance.BalanceTimeline())

    /** Every wallet's unsettled untracked differences. */
    val gaps: StateFlow<List<com.example.myapplication.data.balance.BalanceGap>> = timeline
        .map { it.gaps() }
        .stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())
}
