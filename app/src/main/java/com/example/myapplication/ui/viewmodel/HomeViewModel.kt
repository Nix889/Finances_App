package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.home.HomeInput
import com.example.myapplication.data.home.HomeReport
import com.example.myapplication.data.home.buildHomeReport
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.repository.TransactionRepository
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.BudgetRollover
import com.example.myapplication.domain.ConfirmRecurring
import com.example.myapplication.domain.RecurringSession
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.QuickPick
import com.example.myapplication.domain.QuickPicks
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Ready(val report: HomeReport) : HomeUiState
}

private const val DATE_CHECK_INTERVAL_MS = 60_000L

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
    recurring: RecurringSession,
    private val confirmRecurring: ConfirmRecurring,
    private val appScope: AppScope,
    private val today: () -> LocalDate = { LocalDate.now() },
    /** Where the report is computed; tests pass a test dispatcher. */
    workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Fires now and then so the report notices that the date changed while the app stayed open; tests pass a single tick. */
    dateTicks: Flow<Unit> = flow { while (true) { emit(Unit); delay(DATE_CHECK_INTERVAL_MS) } },
    quickPicks: QuickPicks? = null
) : ViewModel() {

    val currentMonthYear: StateFlow<String> = month.currentMonthYear

    /** Shortcuts to register a transaction in one tap (pinned first, then the most used). */
    val quickPicks: StateFlow<List<QuickPick>> = quickPicks?.picks ?: MutableStateFlow(emptyList())

    private val pickStore = quickPicks

    fun togglePin(pick: QuickPick) {
        pickStore?.togglePin(pick)
    }

    private val savingsSnapshot = combine(savings.pots, savings.entries, savings.potBalances, savings.walletReserved, savings.plannedSavings) { p, e, b, r, planned ->
        SavingsSnapshot(p, e, b, r, planned)
    }

    private val recurringSnapshot = combine(recurring.rules, recurring.handled) { rules, handled -> rules to handled }

    /** The current date, re-read every so often, so "days left" and due items move on at midnight. */
    private val currentDate: Flow<LocalDate> = dateTicks.map { today() }.distinctUntilChanged()

    @Suppress("UNCHECKED_CAST")
    val state: StateFlow<HomeUiState> = combine(
        month.monthlyData, savingsSnapshot, balance.gaps, transactions.getAllLoanTransactions(), recurringSnapshot, currentDate
    ) { values: Array<Any?> ->
        val data = values[0] as MonthlyData
        val snapshot = values[1] as SavingsSnapshot
        val gaps = values[2] as List<BalanceGap>
        val loans = values[3] as List<com.example.myapplication.data.model.Transaction>
        val (rules, handled) = values[4] as Pair<List<com.example.myapplication.data.model.RecurringRule>, Set<String>>
        val date = values[5] as LocalDate
        // Until the database answers, the month holds an empty stand-in that would flash "Add a wallet to start".
        if (month.isPlaceholder(data)) return@combine HomeUiState.Loading
        HomeUiState.Ready(
            buildHomeReport(
                HomeInput(
                    month = YearMonth.parse(data.monthYear),
                    today = date,
                    data = data,
                    reservedByWallet = snapshot.reserved,
                    loans = loans,
                    pots = snapshot.pots,
                    potBalances = snapshot.balances,
                    entries = snapshot.entries,
                    gaps = gaps,
                    plannedSavings = snapshot.planned,
                    recurringRules = rules,
                    handledRecurring = handled
                )
            )
        )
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

    /** Records a due recurring item as suggested (or with an adjusted [amount]/[date]); Undo comes from the snackbar. */
    fun addDue(occurrence: DueOccurrence, amount: Double? = null, date: LocalDate? = null) {
        appScope.launch { confirmRecurring.add(occurrence, amount, date) }
    }

    fun skipDue(occurrence: DueOccurrence) {
        appScope.launch { confirmRecurring.skip(occurrence) }
    }

    private val _rolloverOffer = MutableStateFlow<List<SubcategoryBudget>?>(null)

    /** The previous month's budgets offered for reuse; null while there is nothing to offer. */
    val rolloverOffer: StateFlow<List<SubcategoryBudget>?> = _rolloverOffer.asStateFlow()

    /**
     * Offers last month's budgets when the real current month is on screen and has not been handled yet. A month
     * that already has budgets, or a previous one without, is simply marked as handled.
     */
    fun checkMonthlyBudgetConfirmation() {
        val current = month.currentMonthYear.value
        if (!rollover.shouldPrompt(current)) return
        viewModelScope.launch {
            val offer = rollover.offer(current)
            if (offer.isEmpty()) rollover.dismiss(current) else _rolloverOffer.value = offer
        }
    }

    /** Sets the budgets the user kept (subcategory id -> amount). */
    fun applyRollover(amounts: Map<String, Double>) {
        val current = month.currentMonthYear.value
        _rolloverOffer.value = null
        appScope.launch { rollover.confirm(current, amounts) }
    }

    fun dismissRollover() {
        rollover.dismiss(month.currentMonthYear.value)
        _rolloverOffer.value = null
    }
}
