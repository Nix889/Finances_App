package com.example.myapplication.ui.viewmodel

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.fakes.FakeCatalogRepository
import com.example.myapplication.fakes.FakeMonthRepository
import com.example.myapplication.fakes.FakeTransactionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoansViewModelTest {

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun loan(person: String, type: TransactionType, amount: Double) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "", walletId = "w1",
        type = type, personId = person, monthYear = "2026-03", concept = ""
    )

    private fun TestScope.viewModel(loans: List<Transaction>, catalog: FakeCatalogRepository): LoansViewModel {
        val transactions = FakeTransactionRepository().apply { this.loans.value = loans }
        val vm = LoansViewModel(MonthSession(FakeMonthRepository(), backgroundScope, "2026-03"), transactions, catalog, AppScope(this))
        backgroundScope.launch { vm.allLoanTransactions.collect {} }
        testScheduler.runCurrent()
        return vm
    }

    @Test
    fun `a person who still owes money cannot be deleted`() = runTest {
        val catalog = FakeCatalogRepository()
        val vm = viewModel(listOf(loan("p1", TransactionType.LOAN_GIVEN, 50.0), loan("p1", TransactionType.LOAN_TAKEN, 20.0)), catalog)
        assertFalse(vm.deletePerson("p1"))
        advanceUntilIdle()
        assertTrue(catalog.deletedPersons.isEmpty())
    }

    @Test
    fun `a person you owe money cannot be deleted either`() = runTest {
        val catalog = FakeCatalogRepository()
        val vm = viewModel(listOf(loan("p1", TransactionType.LOAN_TAKEN, 10.0)), catalog)
        assertFalse(vm.deletePerson("p1"))
        assertTrue(catalog.deletedPersons.isEmpty())
    }

    @Test
    fun `a settled person is deleted`() = runTest {
        val catalog = FakeCatalogRepository()
        val vm = viewModel(listOf(loan("p1", TransactionType.LOAN_GIVEN, 50.0), loan("p1", TransactionType.LOAN_TAKEN, 50.0)), catalog)
        assertTrue(vm.deletePerson("p1"))
        advanceUntilIdle()
        assertEquals(listOf("p1"), catalog.deletedPersons)
    }

    @Test
    fun `loans of other people do not block a person`() = runTest {
        val catalog = FakeCatalogRepository()
        val vm = viewModel(listOf(loan("someone-else", TransactionType.LOAN_GIVEN, 99.0)), catalog)
        assertTrue(vm.deletePerson("p1"))
        advanceUntilIdle()
        assertEquals(listOf("p1"), catalog.deletedPersons)
    }
}
