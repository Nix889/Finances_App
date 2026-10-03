package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.home.HomeInput
import com.example.myapplication.data.home.HomeReport
import com.example.myapplication.data.home.buildHomeReport
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.BudgetRollover
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(val report: HomeReport) : HomeUiState
}

private data class SavingsSnapshot(
    val pots: List<SavingPot>,
    val entries: List<SavingEntry>,
    val balances: Map<String, Double>,
    val reserved: Map<String, Double>,
    val planned: Double
)

/**
 * The dashboard: one [HomeUiState] built off the main thread by the pure `buildHomeReport`, plus the
 * month stepper, the one-tap "reserve suggested amounts" and the once-a-month budget copy prompt.
 */
class HomeViewModel(
    private val month: MonthSession,
    savings: SavingsSession,
    balance: BalanceSession,
    transactions: TransactionRepository,
    private val potActions: PotActions,
    private val rollover: BudgetRollover,
    private val appScope: AppScope,
    private val today: () -> LocalDate = { LocalDate.now() },
    /** Where the report is computed; tests pass a test dispatcher. */
    workDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear

    private val savingsSnapshot = combine(savings.pots, savings.entries, savings.potBalances, savings.walletReserved, savings.plannedSavings) { p, e, b, r, planned ->
        SavingsSnapshot(p, e, b, r, planned)
    }

    val state: StateFlow<HomeUiState> = combine(
        month.monthlyData, savingsSnapshot, balance.gaps, transactions.getAllLoanTransactions()
    ) { data, snapshot, gaps: List<BalanceGap>, loans ->
        HomeUiState.Ready(
            buildHomeReport(
                HomeInput(
                    month = YearMonth.parse(data.monthYear),
                    today = today(),
                    data = data,
                    reservedByWallet = snapshot.reserved,
                    loans = loans,
                    pots = snapshot.pots,
                    potBalances = snapshot.balances,
                    entries = snapshot.entries,
                    gaps = gaps,
                    plannedSavings = snapshot.planned
                )
            )
        ) as HomeUiState
    }
        .flowOn(workDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState.Loading)

    fun changeMonth(monthYear: String) = month.changeMonth(monthYear)

    fun backToThisMonth() = month.changeMonth(YearMonth.from(today()).toString())

    /** Applies every pending savings suggestion as one batch (one Undo); does nothing when none is pending. */
    fun reserveSuggested() {
        val pending = (state.value as? HomeUiState.Ready)?.report?.pendingSuggestions.orEmpty()
        val allocations = pending.associate { it.pot.id to it.remaining }.filterValues { it > 0.0 }
        if (allocations.isEmpty()) return
        appScope.launch { potActions.applySuggestions(allocations, "Suggested savings") }
    }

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
