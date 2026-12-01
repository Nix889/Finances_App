package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.repository.StatsRepository
import com.example.myapplication.data.stats.ConceptTotal
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodBudgets
import com.example.myapplication.data.stats.PeriodPreset
import com.example.myapplication.data.stats.StatRow
import com.example.myapplication.data.stats.StatisticsInput
import com.example.myapplication.data.stats.StatisticsReport
import com.example.myapplication.data.stats.buildStatisticsReport
import com.example.myapplication.data.stats.resolvePeriod
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.SavingsSession
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

enum class StatisticsTab(val label: String) {
    OVERVIEW("Overview"), SPENDING("Spending"), COMPARE("Compare"), BUDGETS("Budgets"), TRENDS("Trends")
}

sealed interface StatisticsUiState {
    data object Loading : StatisticsUiState
    data class Ready(val report: StatisticsReport) : StatisticsUiState
}

private data class Sources(
    val rows: List<StatRow>,
    val previousRows: List<StatRow>,
    val concepts: List<ConceptTotal>,
    val compareMonths: List<YearMonth>,
    val compareRows: List<StatRow>
)

/**
 * The analysis-only Statistics screen: the selected preset and tab, and one [StatisticsUiState] built
 * off the main thread from the period's aggregates. The anchor month is the shared `MonthSession`
 * month, so the stepper agrees with Home and Transactions.
 */
class StatisticsViewModel(
    private val month: MonthSession,
    balance: BalanceSession,
    private val stats: StatsRepository,
    private val today: () -> LocalDate = { LocalDate.now() },
    /** Where the report is computed; tests pass a test dispatcher. */
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** Saving pot entries, to tell how much was put aside in the period; null counts none. */
    savings: SavingsSession? = null
) : ViewModel() {

    private val savingEntries: Flow<List<SavingEntry>> = savings?.entries ?: flowOf(emptyList())

    private val _preset = MutableStateFlow(PeriodPreset.MONTH)
    val preset: StateFlow<PeriodPreset> = _preset.asStateFlow()

    private val _tab = MutableStateFlow(StatisticsTab.OVERVIEW)
    val tab: StateFlow<StatisticsTab> = _tab.asStateFlow()

    private val _trendCategory = MutableStateFlow<String?>(null)
    val trendCategory: StateFlow<String?> = _trendCategory.asStateFlow()

    val currentMonthYear: StateFlow<String> = month.currentMonthYear
    val monthlyData: StateFlow<MonthlyData> = month.monthlyData

    /** The period the chips and the stepper currently stand for. */
    val period: StateFlow<Period> = combine(_preset, month.currentMonthYear) { preset, anchor ->
        resolvePeriod(preset, YearMonth.parse(anchor), today())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, resolvePeriod(PeriodPreset.MONTH, YearMonth.parse(month.currentMonthYear.value), today()))

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<StatisticsUiState> = combine(period, _trendCategory) { p, c -> p to c }
        .flatMapLatest { (p, trendCategory) ->
            // The Compare tab always looks at the last months up to the one on screen, whatever the preset.
            val compareWindow = Period.MonthRange(YearMonth.parse(month.currentMonthYear.value).minusMonths(COMPARE_MONTHS - 1L), YearMonth.parse(month.currentMonthYear.value))
            val sources = combine(
                stats.getStatRows(p),
                stats.getStatRows(p.previous()),
                stats.getTopConcepts(p, TOP_CONCEPTS),
                stats.getStatRows(compareWindow)
            ) { rows, previous, concepts, compareRows ->
                Sources(rows, previous, concepts, compareWindow.months(), compareRows)
            }
            combine(sources, stats.getBudgets(p), month.monthlyData, balance.timeline, savingEntries) { s, budgets, data, timeline, entries ->
                build(p, s, budgets, data, timeline, trendCategory, entries)
            }
        }
        .flowOn(workDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatisticsUiState.Loading)

    private fun build(
        p: Period,
        s: Sources,
        budgets: PeriodBudgets,
        data: MonthlyData,
        timeline: BalanceTimeline,
        trendCategory: String?,
        entries: List<SavingEntry>
    ): StatisticsUiState = StatisticsUiState.Ready(
        buildStatisticsReport(
            StatisticsInput(
                period = p,
                rows = s.rows,
                previousRows = s.previousRows,
                topConcepts = s.concepts,
                categories = data.categories,
                subcategories = data.subcategories,
                categoryBudgets = budgets.categoryBudgets,
                subcategoryBudgets = budgets.subcategoryBudgets,
                timeline = timeline,
                walletIds = data.wallets.map { it.id },
                today = today(),
                trendCategoryId = trendCategory,
                compareMonths = s.compareMonths,
                compareRows = s.compareRows,
                reservedInPots = p.months().map { it.toString() }.toSet().let { months ->
                    entries.filter { it.monthYear in months }.sumOf { it.amount }
                }
            )
        )
    )

    fun selectPreset(preset: PeriodPreset) {
        _preset.value = preset
    }

    fun selectTab(tab: StatisticsTab) {
        _tab.value = tab
    }

    fun selectTrendCategory(categoryId: String?) {
        _trendCategory.value = categoryId
    }

    /** Moves the anchor month by one step of the current preset (a month, or a year for Year / YTD). */
    fun step(direction: Int) {
        val anchor = YearMonth.parse(month.currentMonthYear.value)
        month.changeMonth(anchor.plusMonths(direction * _preset.value.stepMonths).toString())
    }

    fun backToThisMonth() = month.changeMonth(YearMonth.from(today()).toString())

    private companion object {
        const val TOP_CONCEPTS = 8
        const val COMPARE_MONTHS = 6
    }
}
