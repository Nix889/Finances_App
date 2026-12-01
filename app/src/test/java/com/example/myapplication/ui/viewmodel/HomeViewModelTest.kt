package com.example.myapplication.ui.viewmodel

import com.example.myapplication.data.home.Hero
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.domain.AppEvents
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.BalanceSession
import com.example.myapplication.domain.BudgetRollover
import com.example.myapplication.domain.ConfirmRecurring
import com.example.myapplication.domain.RecurringSession
import com.example.myapplication.fakes.FakeRecurringRepository
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.domain.PotActions
import com.example.myapplication.domain.SavingsSession
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeMonthRepository
import com.example.myapplication.fakes.FakeRolloverStore
import com.example.myapplication.fakes.FakeSavingsRepository
import com.example.myapplication.fakes.FakeTransactionRepository
import com.example.myapplication.fakes.FakeWalletRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val today = LocalDate.of(2026, 3, 15)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class Setup(
        scope: TestScope,
        today: LocalDate,
        databaseAnswers: Boolean = true,
        dateTicks: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.flowOf(Unit),
        todayNow: () -> LocalDate = { today },
        catalogBudgets: Boolean = true
    ) {
        val catalog: com.example.myapplication.fakes.FakeCatalogRepository =
            if (catalogBudgets) FakeCatalogForHome() else com.example.myapplication.fakes.FakeCatalogRepository()
        val months = FakeMonthRepository().also { it.answers = databaseAnswers }
        val savings = FakeSavingsRepository()
        val store = FakeRolloverStore()
        val transactionRepo = FakeTransactionRepository()
        val recurringRepo = FakeRecurringRepository()
        val events = AppEvents()
        val log = EventLog(events, scope.backgroundScope)
        val month = MonthSession(months, scope.backgroundScope, initialMonth = "2026-03")
        val vm = HomeViewModel(
            month = month,
            savings = SavingsSession(savings, scope.backgroundScope),
            balance = BalanceSession(FakeWalletRepository(), scope.backgroundScope),
            transactions = transactionRepo,
            potActions = PotActions(savings, events, AppScope(scope), now = { 1_773_576_000_000L }, zone = ZoneOffset.UTC),
            rollover = BudgetRollover(catalog, store, realMonth = { "2026-03" }),
            recurring = RecurringSession(recurringRepo, scope.backgroundScope),
            confirmRecurring = ConfirmRecurring(transactionRepo, recurringRepo, events, AppScope(scope), zone = ZoneOffset.UTC),
            appScope = AppScope(scope),
            today = todayNow,
            workDispatcher = UnconfinedTestDispatcher(scope.testScheduler),
            dateTicks = dateTicks
        )

        init {
            scope.backgroundScope.launch { vm.state.collect { } }
        }
    }

    private class FakeCatalogForHome : com.example.myapplication.fakes.FakeCatalogRepository() {
        init {
            budgets["2026-02"] = listOf(SubcategoryBudget("lunch", "2026-02", 120.0))
        }
    }

    private fun wallet() = Wallet("w1", "Cash", "#000000", "Wallet", 0L, 0.0, false)

    private fun marchData(budget: Double? = 300.0) = MonthlyData(
        monthYear = "2026-03",
        wallets = listOf(wallet()),
        walletConfigs = listOf(WalletMonthlyConfig("w1", "2026-03", 1000.0)),
        categories = listOf(Category("food", "Food", "x", "#FF0000", TransactionType.EXPENSE)),
        categoryBudgets = if (budget != null) mapOf("food" to budget) else emptyMap()
    )

    private suspend fun Setup.ready() = (vm.state.first { it is HomeUiState.Ready } as HomeUiState.Ready).report

    @Test
    fun `the running month with a budget shows safe to spend`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        val report = s.vm.state.first { it is HomeUiState.Ready && it.report.hero is Hero.Daily }.let { (it as HomeUiState.Ready).report }
        assertEquals(YearMonth.of(2026, 3), report.month)
        assertEquals(1, report.wallets.size)
    }

    @Test
    fun `the dashboard stays loading until the database has answered`() = runTest {
        val s = Setup(this, today, databaseAnswers = false)
        advanceUntilIdle()
        assertEquals(HomeUiState.Loading, s.vm.state.value)
    }

    @Test
    fun `the days left move on when the date changes while the app stays open`() = runTest {
        var date = LocalDate.of(2026, 3, 15)
        val ticks = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(replay = 1)
        val s = Setup(this, date, dateTicks = ticks, todayNow = { date })
        s.months.dataFor("2026-03").value = marchData()
        ticks.emit(Unit)
        val before = (s.vm.state.first { it is HomeUiState.Ready && it.report.hero is Hero.Daily } as HomeUiState.Ready).report.hero as Hero.Daily

        date = LocalDate.of(2026, 3, 16)
        ticks.emit(Unit)
        val after = (s.vm.state.first { it is HomeUiState.Ready && (it.report.hero as? Hero.Daily)?.value?.daysLeft != before.value.daysLeft } as HomeUiState.Ready).report.hero as Hero.Daily

        assertEquals(before.value.daysLeft - 1, after.value.daysLeft)
    }

    @Test
    fun `stepping to another month shows its summary`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        s.months.dataFor("2026-02").value = marchData().copy(monthYear = "2026-02")
        s.vm.changeMonth("2026-02")
        val report = s.vm.state.first { it is HomeUiState.Ready && it.report.month == YearMonth.of(2026, 2) }.let { (it as HomeUiState.Ready).report }
        assertTrue(report.hero is Hero.MonthSummary)
        s.vm.backToThisMonth()
        assertEquals("2026-03", s.month.currentMonthYear.value)
    }

    private fun pot(rule: Double = 50.0) = SavingPot(
        id = "p", name = "Trip", kind = PotKind.OPEN, walletId = "vault", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = rule
    )

    @Test
    fun `reserving the suggested amounts applies them as one batch with one undo`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        s.savings.pots.value = listOf(pot(), pot().copy(id = "q", name = "Buffer", ruleValue = 20.0))
        s.vm.state.first { it is HomeUiState.Ready && it.report.pendingSuggestions.size == 2 }

        s.vm.reserveSuggested()
        advanceUntilIdle()

        assertEquals(setOf("p", "q"), s.savings.entries.value.map { it.potId }.toSet())
        assertTrue(s.savings.entries.value.all { it.source == EntrySource.SUGGESTION && it.note == "Suggested savings" })
        assertEquals(70.0, s.savings.entries.value.sumOf { it.amount }, 0.0)
        assertEquals(1, s.log.items.size)

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.savings.entries.value.isEmpty())
    }

    @Test
    fun `reserving with nothing pending does nothing`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        s.ready()
        s.vm.reserveSuggested()
        advanceUntilIdle()
        assertTrue(s.savings.entries.value.isEmpty())
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `last month's budgets are offered once for the real month and can be dismissed`() = runTest {
        val s = Setup(this, today)
        assertNull(s.vm.rolloverOffer.value)
        s.vm.checkMonthlyBudgetConfirmation()
        advanceUntilIdle()
        assertEquals(listOf("lunch"), s.vm.rolloverOffer.value!!.map { it.subCategoryId })

        s.vm.dismissRollover()
        assertNull(s.vm.rolloverOffer.value)
        assertEquals("2026-03", s.store.last)
        s.vm.checkMonthlyBudgetConfirmation()
        advanceUntilIdle()
        assertNull(s.vm.rolloverOffer.value)
    }

    @Test
    fun `applying the offer hides it, sets the chosen budgets and remembers the month`() = runTest {
        val s = Setup(this, today)
        s.vm.checkMonthlyBudgetConfirmation()
        advanceUntilIdle()
        s.vm.applyRollover(mapOf("lunch" to 100.0))
        advanceUntilIdle()
        assertNull(s.vm.rolloverOffer.value)
        assertEquals(listOf("2026-03" to mapOf("lunch" to 100.0)), s.catalog.applied)
        assertEquals("2026-03", s.store.last)
    }

    @Test
    fun `with nothing to offer the month is marked as handled without asking`() = runTest {
        val s = Setup(this, today, catalogBudgets = false)
        s.vm.checkMonthlyBudgetConfirmation()
        advanceUntilIdle()
        assertNull(s.vm.rolloverOffer.value)
        assertEquals("2026-03", s.store.last)
    }

    private fun rent() = com.example.myapplication.data.model.RecurringRule(
        id = "r1", amount = 800.0, walletId = "w1", categoryId = "food", concept = "Rent", dayOfMonth = 1, startMonth = "2026-01"
    )

    @Test
    fun `a due recurring item is shown, nothing is recorded until it is added, and Undo restores it`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        s.recurringRepo.rules.value = listOf(rent())
        val report = s.vm.state.first { it is HomeUiState.Ready && it.report.dueCount > 0 }.let { (it as HomeUiState.Ready).report }
        // January, February and March are all waiting, oldest first; nothing was posted by itself.
        assertEquals(3, report.dueCount)
        assertEquals(3, report.due.size)
        assertTrue(s.transactionRepo.transactions.isEmpty())

        s.vm.addDue(report.due.first())
        advanceUntilIdle()
        assertEquals(1, s.transactionRepo.transactions.size)
        s.vm.state.first { it is HomeUiState.Ready && it.report.dueCount == 2 }

        s.log.items.last().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.transactionRepo.transactions.isEmpty())
        s.vm.state.first { it is HomeUiState.Ready && it.report.dueCount == 3 }
    }

    @Test
    fun `skipping a due item records nothing and removes it`() = runTest {
        val s = Setup(this, today)
        s.months.dataFor("2026-03").value = marchData()
        s.recurringRepo.rules.value = listOf(rent().copy(startMonth = "2026-03"))
        val report = s.vm.state.first { it is HomeUiState.Ready && it.report.dueCount == 1 }.let { (it as HomeUiState.Ready).report }
        s.vm.skipDue(report.due.single())
        advanceUntilIdle()
        assertTrue(s.transactionRepo.transactions.isEmpty())
        s.vm.state.first { it is HomeUiState.Ready && it.report.dueCount == 0 }
    }
}
