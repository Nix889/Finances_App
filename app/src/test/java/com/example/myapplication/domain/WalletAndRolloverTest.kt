package com.example.myapplication.domain

import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeCatalogRepository
import com.example.myapplication.fakes.FakeRolloverStore
import com.example.myapplication.fakes.FakeTransactionRepository
import com.example.myapplication.fakes.FakeWalletRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-01-15 12:00 UTC: inside the month the test data describes. */
private const val NOW = 1_768_478_400_000L

class UpdateWalletTest {

    private fun wallet(id: String = "w1", savings: Boolean = false) =
        Wallet(id = id, name = id, colorHex = "#000000", iconName = "Wallet", creationTimestamp = 0L, initialBalance = 0.0, isSavings = savings)

    private fun data(w: Wallet, balance: Double) = MonthlyData(
        monthYear = "2026-01",
        wallets = listOf(w),
        walletConfigs = listOf(WalletMonthlyConfig(w.id, "2026-01", balance))
    )

    private class Setup(scope: kotlinx.coroutines.CoroutineScope) {
        val wallets = FakeWalletRepository()
        val transactions = FakeTransactionRepository()
        val events = AppEvents()
        val log = EventLog(events, scope)
        val useCase = UpdateWallet(wallets, transactions, events, now = { NOW }, zone = java.time.ZoneOffset.UTC)
    }

    @Test
    fun `no adjustment when the typed balance matches`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        s.useCase.update(w.copy(name = "Renamed"), currentBalance = 100.0, current = data(w, 100.0))
        assertEquals("Renamed", s.wallets.updated.single().name)
        assertTrue(s.transactions.transactions.isEmpty())
    }

    @Test
    fun `a different balance records an adjustment of the difference`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        s.useCase.update(w, currentBalance = 130.5, current = data(w, 100.0))
        val adjustment = s.transactions.transactions.values.single()
        assertEquals(TransactionType.ADJUSTMENT, adjustment.type)
        assertEquals(30.5, adjustment.amount, 0.0)
        assertEquals("w1", adjustment.walletId)
        assertEquals(NOW, adjustment.dateTimestamp)
        assertEquals("", adjustment.categoryId)
    }

    @Test
    fun `an adjustment typed while viewing a past month is dated at the end of that month`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        val past = data(w, 100.0).copy(monthYear = "2025-11")
        s.useCase.update(w, currentBalance = 150.0, current = past)
        val adjustment = s.transactions.transactions.values.single()
        assertEquals(java.time.LocalDateTime.of(2025, 11, 30, 23, 59).toInstant(java.time.ZoneOffset.UTC).toEpochMilli(), adjustment.dateTimestamp)
        assertEquals("2025-11", java.time.Instant.ofEpochMilli(adjustment.dateTimestamp).atZone(java.time.ZoneOffset.UTC).let { java.time.YearMonth.from(it).toString() })
    }

    @Test
    fun `lowering the balance records a negative adjustment`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        s.useCase.update(w, currentBalance = 40.0, current = data(w, 100.0))
        assertEquals(-60.0, s.transactions.transactions.values.single().amount, 0.0)
    }

    @Test
    fun `balance null never adjusts`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        s.useCase.update(w, currentBalance = null, current = data(w, 100.0))
        assertTrue(s.transactions.transactions.isEmpty())
    }

    @Test
    fun `a wallet with active pots stays a savings wallet`() = runTest {
        val s = Setup(backgroundScope)
        val savings = wallet(savings = true)
        s.wallets.potsByWallet["w1"] = listOf(SavingPot(id = "p", name = "Trip", walletId = "w1"))
        s.useCase.update(savings.copy(isSavings = false), null, data(savings, 0.0))
        assertTrue(s.wallets.updated.single().isSavings)
        assertEquals(1, s.log.messages.size)
    }

    @Test
    fun `archived pots do not keep the flag`() = runTest {
        val s = Setup(backgroundScope)
        val savings = wallet(savings = true)
        s.wallets.potsByWallet["w1"] = listOf(SavingPot(id = "p", name = "Old", walletId = "w1", archived = true))
        s.useCase.update(savings.copy(isSavings = false), null, data(savings, 0.0))
        assertFalse(s.wallets.updated.single().isSavings)
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `an empty wallet can be archived and brought back`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        assertTrue(s.useCase.archive("w1", data(w, 0.0)))
        s.useCase.unarchive("w1")
        assertEquals(listOf("w1" to true, "w1" to false), s.wallets.archivedCalls)
    }

    @Test
    fun `a wallet holding money cannot be archived`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet()
        assertFalse(s.useCase.archive("w1", data(w, 25.0)))
        assertTrue(s.wallets.archivedCalls.isEmpty())
        assertEquals(1, s.log.messages.size)
    }

    @Test
    fun `a wallet with active pots cannot be archived`() = runTest {
        val s = Setup(backgroundScope)
        val w = wallet(savings = true)
        s.wallets.potsByWallet["w1"] = listOf(SavingPot(id = "p", name = "Trip", walletId = "w1"))
        assertFalse(s.useCase.archive("w1", data(w, 0.0)))
        assertTrue(s.wallets.archivedCalls.isEmpty())
    }

    @Test
    fun `archived wallets are left out of the active ones`() {
        val w = wallet()
        val data = data(w, 0.0).copy(wallets = listOf(w, wallet("w2").copy(archived = true)))
        assertEquals(listOf("w1"), data.activeWallets.map { it.id })
    }

    @Test
    fun `delete is refused while pots are active`() = runTest {
        val s = Setup(backgroundScope)
        s.wallets.potsByWallet["w1"] = listOf(SavingPot(id = "p", name = "Trip", walletId = "w1"))
        s.useCase.delete("w1", alsoDeleteTransactions = true)
        assertTrue(s.wallets.deleted.isEmpty())
        assertEquals(1, s.log.messages.size)
    }

    @Test
    fun `delete passes the transaction choice through`() = runTest {
        val s = Setup(backgroundScope)
        s.useCase.delete("w1", alsoDeleteTransactions = false)
        assertEquals(listOf("w1" to false), s.wallets.deleted)
    }
}

class BudgetRolloverTest {

    private fun rollover(store: FakeRolloverStore, catalog: FakeCatalogRepository = FakeCatalogRepository()) =
        BudgetRollover(catalog, store, realMonth = { "2026-05" })

    @Test
    fun `prompts for the real current month until it is handled`() {
        val store = FakeRolloverStore()
        val r = rollover(store)
        assertTrue(r.shouldPrompt("2026-05"))
        r.dismiss("2026-05")
        assertFalse(r.shouldPrompt("2026-05"))
    }

    @Test
    fun `never prompts for another month`() {
        val r = rollover(FakeRolloverStore())
        assertFalse(r.shouldPrompt("2026-04"))
        assertFalse(r.shouldPrompt("2026-06"))
    }

    @Test
    fun `a new month prompts again after last month was handled`() {
        val r = rollover(FakeRolloverStore(last = "2026-04"))
        assertTrue(r.shouldPrompt("2026-05"))
    }

    private fun budget(sub: String, month: String, amount: Double) = SubcategoryBudget(sub, month, amount)

    @Test
    fun `the offer is the previous month's budgets, without empty ones`() = runTest {
        val catalog = FakeCatalogRepository()
        catalog.budgets["2026-04"] = listOf(budget("lunch", "2026-04", 120.0), budget("bus", "2026-04", 0.0), budget("rent", "2026-04", 800.0))
        val offer = rollover(FakeRolloverStore(), catalog).offer("2026-05")
        assertEquals(listOf("lunch", "rent"), offer.map { it.subCategoryId })
    }

    @Test
    fun `the offer looks at december for january`() = runTest {
        val catalog = FakeCatalogRepository()
        catalog.budgets["2026-12"] = listOf(budget("lunch", "2026-12", 100.0))
        assertEquals(1, rollover(FakeRolloverStore(), catalog).offer("2027-01").size)
    }

    @Test
    fun `nothing is offered when the month already has budgets or the previous one had none`() = runTest {
        val catalog = FakeCatalogRepository()
        assertTrue(rollover(FakeRolloverStore(), catalog).offer("2026-05").isEmpty())
        catalog.budgets["2026-04"] = listOf(budget("lunch", "2026-04", 120.0))
        catalog.budgets["2026-05"] = listOf(budget("bus", "2026-05", 30.0))
        assertTrue(rollover(FakeRolloverStore(), catalog).offer("2026-05").isEmpty())
    }

    @Test
    fun `confirm sets the chosen budgets and remembers the month`() = runTest {
        val catalog = FakeCatalogRepository()
        val store = FakeRolloverStore()
        rollover(store, catalog).confirm("2026-05", mapOf("lunch" to 110.0))
        assertEquals(listOf("2026-05" to mapOf("lunch" to 110.0)), catalog.applied)
        assertEquals("2026-05", store.last)
    }

    @Test
    fun `confirming nothing and dismissing set nothing but remember the month`() = runTest {
        val catalog = FakeCatalogRepository()
        val store = FakeRolloverStore()
        rollover(store, catalog).confirm("2026-05", emptyMap())
        assertTrue(catalog.applied.isEmpty())
        assertEquals("2026-05", store.last)
        assertNull(FakeRolloverStore().last)
    }
}
