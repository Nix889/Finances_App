package com.example.myapplication.domain

import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.savings.PotEntryPlan
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeTransactionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class RecordTransactionsTest {

    private val ts = 1_773_576_000_000L // 2026-03-15T12:00:00Z

    private fun tx(id: String, amount: Double = 10.0) = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = ts, categoryId = "food", walletId = "w1",
        type = TransactionType.EXPENSE, concept = "Lunch"
    )

    private class Setup(eventScope: CoroutineScope, appScope: CoroutineScope) {
        val repo = FakeTransactionRepository()
        val events = AppEvents()
        val log = EventLog(events, eventScope)
        val useCase = RecordTransactions(repo, events, AppScope(appScope), ZoneOffset.UTC)
    }

    @Test
    fun `add rounds amounts and announces one or many`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.add(listOf(tx("a", 10.005)))
        assertEquals(10.01, s.repo.transactions.getValue("a").amount, 0.0)
        s.useCase.add(listOf(tx("b"), tx("c")))
        assertEquals(listOf("Transaction saved", "2 transactions saved"), s.log.messages)
    }

    @Test
    fun `pot entries are dated like the transaction and linked to it`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.add(listOf(tx("a")), mapOf("a" to listOf(PotEntryPlan("pot1", 25.0, EntrySource.GAIN))))
        val entry = s.repo.entries.single()
        assertEquals("pot1", entry.potId)
        assertEquals(25.0, entry.amount, 0.0)
        assertEquals(ts, entry.timestamp)
        assertEquals("2026-03", entry.monthYear)
        assertEquals("a", entry.transactionId)
        assertEquals("Lunch", entry.note)
        assertEquals(EntrySource.GAIN, entry.source)
    }

    @Test
    fun `undoing an add removes the transactions and their entries`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.add(listOf(tx("a")), mapOf("a" to listOf(PotEntryPlan("pot1", 5.0, EntrySource.ALLOCATION))))
        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.repo.transactions.isEmpty())
        assertTrue(s.repo.entries.isEmpty())
    }

    @Test
    fun `update offers undo only when the original is known and undo restores row and entries`() = runTest {
        val s = Setup(backgroundScope, this)
        val original = tx("a", 10.0)
        val originalEntry = SavingEntry(potId = "pot1", amount = 3.0, monthYear = "2026-03", transactionId = "a")
        s.repo.insertTransactionsWithEntries(listOf(original), mapOf("a" to listOf(originalEntry)))

        s.useCase.update(original.copy(amount = 99.0), potPlan = emptyList())
        assertTrue(s.log.items.isEmpty())

        s.useCase.update(original.copy(amount = 50.0), original, listOf(PotEntryPlan("pot2", 7.0, EntrySource.ALLOCATION)))
        assertEquals("Changes saved", s.log.messages.single())
        assertEquals(50.0, s.repo.transactions.getValue("a").amount, 0.0)
        assertEquals("pot2", s.repo.entries.single().potId)

        // The second update captured the entries stored at that time (none for the first, free-form edit).
        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertEquals(10.0, s.repo.transactions.getValue("a").amount, 0.0)
    }

    @Test
    fun `delete removes the row and undo brings back row and entries`() = runTest {
        val s = Setup(backgroundScope, this)
        val entry = SavingEntry(potId = "pot1", amount = 4.0, monthYear = "2026-03", transactionId = "a")
        s.repo.insertTransactionsWithEntries(listOf(tx("a")), mapOf("a" to listOf(entry)))

        s.useCase.delete("a")
        assertNull(s.repo.transactions["a"])
        assertTrue(s.repo.entries.isEmpty())
        assertEquals("Transaction deleted", s.log.messages.single())

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertNotNull(s.repo.transactions["a"])
        assertEquals(listOf(entry), s.repo.entries)
    }

    @Test
    fun `deleting an unknown id does nothing`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.delete("missing")
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `undo still works after the screen that made the change is gone`() = runTest {
        val s = Setup(backgroundScope, this)
        s.repo.insertTransaction(tx("a"))
        // A "screen" scope, cancelled like a ViewModel cleared when its destination closes.
        val screen = CoroutineScope(Job())
        screen.launch { s.useCase.delete("a") }.join()
        screen.cancel()

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertNotNull(s.repo.transactions["a"])
    }
}
