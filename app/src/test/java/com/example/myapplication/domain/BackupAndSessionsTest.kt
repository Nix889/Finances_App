package com.example.myapplication.domain

import com.example.myapplication.data.backup.BACKUP_FORMAT_VERSION
import com.example.myapplication.data.backup.BackupBundle
import com.example.myapplication.data.backup.BackupCodec
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.fakes.FakeBackupRepository
import com.example.myapplication.fakes.FakeMonthRepository
import com.example.myapplication.fakes.FakeSavingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupServiceTest {

    private fun service(
        repo: FakeBackupRepository,
        scheduler: kotlinx.coroutines.test.TestCoroutineScheduler,
        errors: MutableList<String> = mutableListOf(),
        saveSafetyCopy: (String) -> Unit = {}
    ) = BackupService(repo, StandardTestDispatcher(scheduler), saveSafetyCopy) { message, _ -> errors += message }

    private fun expense(id: String, month: String) = Transaction(
        id = id, amount = 5.0, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "c", walletId = "w1",
        type = TransactionType.EXPENSE, monthYear = month
    )

    private fun repositoryWithData() = FakeBackupRepository().apply {
        bundle = bundle.copy(transactions = listOf(expense("current", "2026-01")))
    }

    @Test
    fun `an empty backup is refused and nothing is touched`() = runTest {
        val repo = repositoryWithData()
        val saved = mutableListOf<String>()
        val outcome = service(repo, testScheduler) { saved += it }.restore("{\"backupVersion\":6}")
        assertEquals(RestoreOutcome(false, "This backup is empty; your existing data was not changed."), outcome)
        assertTrue(saved.isEmpty())
        assertNull(repo.restored)
    }

    @Test
    fun `restoring over no data keeps no safety copy`() = runTest {
        val repo = FakeBackupRepository()
        val saved = mutableListOf<String>()
        val incoming = BackupCodec.toJson(BackupBundle(transactions = listOf(expense("new", "2026-02"))))
        val outcome = service(repo, testScheduler) { saved += it }.restore(incoming)
        assertTrue(outcome.restored)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `backup json round trips through restore`() = runTest {
        val repo = FakeBackupRepository().apply { bundle = bundle.copy(transactions = listOf(expense("a", "2026-01"))) }
        val svc = service(repo, testScheduler)
        val json = svc.createBackupJson("EUR")
        val message = svc.restoreFromText(json)
        assertTrue(message.startsWith("Backup restored (1 transactions)."))
        assertEquals("EUR", BackupCodec.fromJson(json)!!.currencyCode)
        assertEquals(1, repo.restored!!.transactions.size)
    }

    @Test
    fun `a backup from a newer app version is refused`() = runTest {
        val repo = FakeBackupRepository()
        val json = BackupCodec.toJson(repo.bundle.copy(backupVersion = BACKUP_FORMAT_VERSION + 1))
        assertEquals("This backup was made by a newer version of the app.", service(repo, testScheduler).restoreFromText(json))
        assertNull(repo.restored)
    }

    @Test
    fun `a failing restore reports it and logs`() = runTest {
        val repo = repositoryWithData().apply { restoreFails = true }
        val errors = mutableListOf<String>()
        val message = service(repo, testScheduler, errors).restoreFromText(BackupCodec.toJson(repo.bundle))
        assertEquals("Restore failed; your existing data was not changed.", message)
        assertEquals(listOf("Backup restore failed"), errors)
        assertNull(repo.restored)
    }

    @Test
    fun `a single month file is no longer imported`() = runTest {
        val repo = FakeBackupRepository()
        val legacy = "{\"monthYear\":\"2026-02\",\"wallets\":[],\"transactions\":[]}"
        assertEquals("That file is not a valid backup.", service(repo, testScheduler).restoreFromText(legacy))
        assertNull(repo.savedMonth)
        assertNull(repo.restored)
    }

    @Test
    fun `garbage is not a valid backup`() = runTest {
        val repo = FakeBackupRepository()
        assertEquals("That file is not a valid backup.", service(repo, testScheduler).restoreFromText("not json"))
        assertNull(repo.restored)
    }

    @Test
    fun `current data is saved before a restore replaces it`() = runTest {
        val repo = FakeBackupRepository().apply { bundle = bundle.copy(transactions = listOf(expense("old", "2026-01"))) }
        val saved = mutableListOf<String>()
        var restoredWhenSaved: Any? = "unset"
        val svc = service(repo, testScheduler) { json -> saved += json; restoredWhenSaved = repo.restored }
        val incoming = BackupCodec.toJson(BackupBundle(transactions = listOf(expense("new", "2026-02"))))

        val message = svc.restoreFromText(incoming)

        assertEquals(1, saved.size)
        assertNull(restoredWhenSaved)
        assertEquals(listOf("old"), BackupCodec.fromJson(saved.single())!!.transactions.map { it.id })
        assertEquals(listOf("new"), repo.restored!!.transactions.map { it.id })
        assertTrue(message.contains("previous data was kept"))
    }

    @Test
    fun `nothing is restored when the safety copy cannot be written`() = runTest {
        val repo = repositoryWithData()
        val errors = mutableListOf<String>()
        val svc = service(repo, testScheduler, errors) { throw java.io.IOException("disk full") }
        val message = svc.restoreFromText(BackupCodec.toJson(repo.bundle))
        assertEquals("Could not save a safety copy of your current data, so nothing was changed.", message)
        assertNull(repo.restored)
        assertEquals(1, errors.size)
    }

    @Test
    fun `an inconsistent backup is refused before anything is touched`() = runTest {
        val repo = FakeBackupRepository()
        val saved = mutableListOf<String>()
        val broken = BackupBundle(subcategories = listOf(Subcategory(id = "s", categoryId = "missing", name = "x", iconName = "i")))
        val message = service(repo, testScheduler) { saved += it }.restoreFromText(BackupCodec.toJson(broken))
        assertTrue(message.startsWith("This backup is inconsistent"))
        assertTrue(saved.isEmpty())
        assertNull(repo.restored)
    }

    @Test
    fun `transactions of a missing wallet are restored and reported`() = runTest {
        val repo = FakeBackupRepository()
        val bundle = BackupBundle(transactions = listOf(expense("a", "2026-01")))
        val message = service(repo, testScheduler).restoreFromText(BackupCodec.toJson(bundle))
        assertTrue(message.contains("1 transactions refer to a wallet that is not in the backup"))
        assertEquals(1, repo.restored!!.transactions.size)
    }

    @Test
    fun `csv can be limited to a month or cover everything`() = runTest {
        val repo = FakeBackupRepository().apply {
            bundle = bundle.copy(transactions = listOf(expense("a", "2026-01"), expense("b", "2026-02")))
        }
        val svc = service(repo, testScheduler)
        assertEquals(2, svc.createCsv("2026-01", "USD").trim().lines().size)
        assertEquals(3, svc.createCsv(null, "USD").trim().lines().size)
    }
}

class SessionsTest {

    @Test
    fun `month session starts on the given month and loads it`() = runTest {
        val repo = FakeMonthRepository()
        repo.dataFor("2026-03").value = MonthlyData("2026-03", categoryBudgets = mapOf("food" to 10.0))
        val session = MonthSession(repo, backgroundScope, initialMonth = "2026-03")
        assertEquals("2026-03", session.currentMonthYear.value)
        assertEquals("2026-03", session.monthlyData.value.monthYear)

        val loaded = session.monthlyData.first { it.categoryBudgets.isNotEmpty() }
        assertEquals(mapOf("food" to 10.0), loaded.categoryBudgets)
        assertEquals(listOf("2026-03"), repo.requestedMonths)
    }

    @Test
    fun `changing the month re-queries and shows that month`() = runTest {
        val repo = FakeMonthRepository()
        repo.dataFor("2026-03").value = MonthlyData("2026-03", categoryBudgets = mapOf("a" to 1.0))
        repo.dataFor("2026-04").value = MonthlyData("2026-04", categoryBudgets = mapOf("c" to 5.0))
        val session = MonthSession(repo, backgroundScope, initialMonth = "2026-03")
        session.monthlyData.first { it.monthYear == "2026-03" && it.categoryBudgets.isNotEmpty() }

        session.changeMonth("2026-04")
        val april = session.monthlyData.first { it.monthYear == "2026-04" && it.categoryBudgets.isNotEmpty() }
        assertEquals(mapOf("c" to 5.0), april.categoryBudgets)
        assertEquals("2026-04", session.currentMonthYear.value)
        assertEquals(listOf("2026-03", "2026-04"), repo.requestedMonths)
    }

    @Test
    fun `general subcategories are reconciled once at start`() = runTest {
        val repo = FakeMonthRepository()
        val sessionScope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        MonthSession(repo, sessionScope, initialMonth = "2026-03")
        advanceUntilIdle()
        assertEquals(1, repo.reconcileCalls)
        sessionScope.cancel()
    }

    @Test
    fun `savings session derives balances, reserved money and planned savings`() = runTest {
        val repo = FakeSavingsRepository()
        repo.pots.value = listOf(
            SavingPot(id = "a", name = "A", walletId = "w1", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 50.0),
            SavingPot(id = "b", name = "B", walletId = "w1", ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 25.0),
            SavingPot(id = "c", name = "C", walletId = "w2", archived = true, ruleType = PotRuleType.MONTHLY_FIXED, ruleValue = 99.0)
        )
        repo.entries.value = listOf(
            SavingEntry(potId = "a", amount = 100.0, monthYear = "2026-03"),
            SavingEntry(potId = "a", amount = -30.0, monthYear = "2026-03"),
            SavingEntry(potId = "b", amount = 20.0, monthYear = "2026-03"),
            SavingEntry(potId = "c", amount = 500.0, monthYear = "2026-03")
        )
        val session = SavingsSession(repo, backgroundScope)

        assertEquals(mapOf("a" to 70.0, "b" to 20.0, "c" to 500.0), session.potBalances.first { it.isNotEmpty() })
        assertEquals(90.0, session.walletReserved.first { it.isNotEmpty() }.getValue("w1"), 0.0)
        // Archived pots hold no reserve and plan nothing.
        assertEquals(0.0, session.walletReserved.first { it.isNotEmpty() }.getValue("w2"), 0.0)
        assertEquals(75.0, session.plannedSavings.first { it > 0.0 }, 0.0)
    }

}
