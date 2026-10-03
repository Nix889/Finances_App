package com.example.myapplication.ui.viewmodel

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodPreset
import com.example.myapplication.data.stats.StatRow
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.fakes.FakeMonthRepository
import com.example.myapplication.fakes.FakeStatsRepository
import com.example.myapplication.fakes.FakeWalletRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModelTest {

    private val today = LocalDate.of(2026, 3, 15)
    private val mar = YearMonth.of(2026, 3)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class Setup(scope: TestScope, today: LocalDate) {
        val months = FakeMonthRepository()
        val stats = FakeStatsRepository()
        val month = MonthSession(months, scope.backgroundScope, initialMonth = "2026-03")
        val vm = StatisticsViewModel(
            month = month,
            balance = BalanceSession(FakeWalletRepository(), scope.backgroundScope),
            stats = stats,
            today = { today },
            workDispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        )

        init {
            // Keep the state flow hot like a visible screen would.
            scope.backgroundScope.launch { vm.state.collect { } }
        }
    }

    private fun row(type: TransactionType, total: Double, month: String, category: String) =
        StatRow(month, type, category, null, "w1", total, 1)

    @Test
    fun `starts on the running month and loads the period and the one before it`() = runTest {
        val s = Setup(this, today)
        val ready = s.vm.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready
        assertEquals(Period.Month(mar), ready.report.period)
        assertTrue(Period.Month(mar) in s.stats.requestedPeriods)
        assertTrue(Period.Month(mar.minusMonths(1)) in s.stats.requestedPeriods)
        assertEquals(PeriodPreset.MONTH, s.vm.preset.value)
        assertEquals(StatisticsTab.OVERVIEW, s.vm.tab.value)
    }

    @Test
    fun `choosing a preset re-queries that period and its predecessor`() = runTest {
        val s = Setup(this, today)
        s.vm.selectPreset(PeriodPreset.LAST_3)
        val expected = Period.MonthRange(YearMonth.of(2026, 1), mar)
        s.vm.state.first { it is StatisticsUiState.Ready && it.report.period == expected }
        assertTrue(expected in s.stats.requestedPeriods)
        assertTrue(expected.previous() in s.stats.requestedPeriods)
        assertEquals(Period.MonthRange(YearMonth.of(2025, 10), YearMonth.of(2025, 12)), expected.previous())
    }

    @Test
    fun `stepping moves a month for monthly presets and a year for year presets`() = runTest {
        val s = Setup(this, today)
        s.vm.step(-1)
        assertEquals("2026-02", s.month.currentMonthYear.value)
        s.vm.step(1)
        s.vm.step(1)
        assertEquals("2026-04", s.month.currentMonthYear.value)

        s.vm.selectPreset(PeriodPreset.YEAR)
        s.vm.step(-1)
        assertEquals("2025-04", s.month.currentMonthYear.value)
        assertEquals(Period.Year(2025), s.vm.period.value)
    }

    @Test
    fun `back to this month returns to the current month`() = runTest {
        val s = Setup(this, today)
        s.vm.step(-5)
        s.vm.backToThisMonth()
        assertEquals("2026-03", s.month.currentMonthYear.value)
    }

    @Test
    fun `the report reflects the stored aggregates`() = runTest {
        val s = Setup(this, today)
        s.stats.rowsFor(Period.Month(mar)).value = listOf(
            row(TransactionType.INCOME, 3000.0, "2026-03", "salary"),
            row(TransactionType.EXPENSE, 1200.0, "2026-03", "rent")
        )
        s.months.dataFor("2026-03").value = MonthlyData(
            "2026-03", categories = listOf(Category("rent", "Rent", "x", "#2196F3", TransactionType.EXPENSE))
        )
        val ready = s.vm.state.first { it is StatisticsUiState.Ready && it.report.spending.rows.firstOrNull()?.name == "Rent" } as StatisticsUiState.Ready
        assertEquals(1800.0, ready.report.overview.cashFlow.net, 0.0)
        assertEquals("Rent", ready.report.spending.rows.single().name)
    }

    @Test
    fun `tab and trend category selections are remembered and shape the report`() = runTest {
        val s = Setup(this, today)
        s.vm.selectTab(StatisticsTab.TRENDS)
        assertEquals(StatisticsTab.TRENDS, s.vm.tab.value)

        s.vm.selectPreset(PeriodPreset.LAST_3)
        val range = Period.MonthRange(YearMonth.of(2026, 1), mar)
        s.stats.rowsFor(range).value = listOf(row(TransactionType.EXPENSE, 50.0, "2026-02", "food"))
        s.vm.selectTrendCategory("food")
        val ready = s.vm.state.first { it is StatisticsUiState.Ready && it.report.trends.category != null } as StatisticsUiState.Ready
        assertEquals(listOf(0.0, 50.0, 0.0), ready.report.trends.category!!.values)

        s.vm.selectTrendCategory(null)
        val cleared = s.vm.state.first { it is StatisticsUiState.Ready && it.report.trends.category == null } as StatisticsUiState.Ready
        assertNull(cleared.report.trends.category)
        assertNotNull(s.vm.trendCategory)
    }
}
