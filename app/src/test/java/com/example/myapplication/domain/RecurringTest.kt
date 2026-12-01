package com.example.myapplication.domain

import com.example.myapplication.data.model.OccurrenceStatus
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.recurring.DueOccurrence
import com.example.myapplication.data.recurring.pendingOccurrences
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeRecurringRepository
import com.example.myapplication.fakes.FakeTransactionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RecurringTest {

    private val today = LocalDate.of(2026, 3, 15)

    private fun rent(id: String = "r1", start: String = "2026-03") = RecurringRule(
        id = id, amount = 800.0, walletId = "w1", categoryId = "c1", concept = "Rent", dayOfMonth = 1, startMonth = start
    )

    private class Setup(eventScope: CoroutineScope, appScope: CoroutineScope) {
        val txs = FakeTransactionRepository()
        val repo = FakeRecurringRepository()
        val events = AppEvents()
        val log = EventLog(events, eventScope)
        val confirm = ConfirmRecurring(txs, repo, events, AppScope(appScope), ZoneOffset.UTC)
        val manage = ManageRecurring(repo, events, AppScope(appScope))
    }

    private fun due(rule: RecurringRule, handled: Set<String> = emptySet()): List<DueOccurrence> = pendingOccurrences(listOf(rule), handled, today)

    @Test
    fun `nothing is recorded just because a rule exists`() = runTest {
        val s = Setup(backgroundScope, this)
        s.repo.saveRecurringRule(rent())
        advanceUntilIdle()
        assertTrue(s.txs.transactions.isEmpty())
        assertTrue(s.repo.occurrences.value.isEmpty())
    }

    @Test
    fun `adding records the transaction, marks it added and Undo takes both back`() = runTest {
        val s = Setup(backgroundScope, this)
        val occurrence = due(rent()).single()
        s.confirm.add(occurrence)

        val tx = s.txs.transactions.getValue("rec-r1-2026-03")
        assertEquals(800.0, tx.amount, 0.0)
        assertEquals(OccurrenceStatus.ADDED, s.repo.occurrences.value.single().status)
        assertEquals(tx.id, s.repo.occurrences.value.single().transactionId)

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.txs.transactions.isEmpty())
        assertTrue(s.repo.occurrences.value.isEmpty())
    }

    @Test
    fun `adding twice keeps a single transaction`() = runTest {
        val s = Setup(backgroundScope, this)
        val occurrence = due(rent()).single()
        s.confirm.add(occurrence)
        s.confirm.add(occurrence)
        assertEquals(1, s.txs.transactions.size)
        assertEquals(1, s.repo.occurrences.value.size)
    }

    @Test
    fun `adjusting changes the amount and the date`() = runTest {
        val s = Setup(backgroundScope, this)
        s.confirm.add(due(rent()).single(), amountOverride = 815.5, dateOverride = LocalDate.of(2026, 3, 3))
        val tx = s.txs.transactions.values.single()
        assertEquals(815.5, tx.amount, 0.0)
        assertEquals(LocalDate.of(2026, 3, 3).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), tx.dateTimestamp)
    }

    @Test
    fun `skipping records nothing and Undo makes it due again`() = runTest {
        val s = Setup(backgroundScope, this)
        val occurrence = due(rent()).single()
        s.confirm.skip(occurrence)
        assertTrue(s.txs.transactions.isEmpty())
        assertEquals(OccurrenceStatus.SKIPPED, s.repo.occurrences.value.single().status)

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.repo.occurrences.value.isEmpty())
    }

    @Test
    fun `adding several is one batch with one Undo`() = runTest {
        val s = Setup(backgroundScope, this)
        val pending = due(rent(start = "2026-01"))
        assertEquals(3, pending.size)
        s.confirm.addAll(pending)
        assertEquals(3, s.txs.transactions.size)
        assertEquals(1, s.log.items.size)

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.txs.transactions.isEmpty())
        assertTrue(s.repo.occurrences.value.isEmpty())
    }

    @Test
    fun `adding an empty list does nothing`() = runTest {
        val s = Setup(backgroundScope, this)
        s.confirm.addAll(emptyList())
        s.confirm.skipAll(emptyList())
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `an invalid rule is not saved`() = runTest {
        val s = Setup(backgroundScope, this)
        assertFalse(s.manage.save(rent().copy(amount = 0.0)))
        assertFalse(s.manage.save(rent().copy(dayOfMonth = 32)))
        assertFalse(s.manage.save(rent().copy(type = TransactionType.TRANSFER, toWalletId = "w1")))
        assertFalse(s.manage.save(rent().copy(type = TransactionType.TRANSFER, toWalletId = null)))
        assertFalse(s.manage.save(rent().copy(type = TransactionType.LOAN_GIVEN)))
        assertTrue(s.repo.rules.value.isEmpty())
        assertTrue(s.manage.save(rent().copy(type = TransactionType.TRANSFER, toWalletId = "w2")))
    }

    @Test
    fun `resuming a rule ignores the months it was paused`() = runTest {
        val s = Setup(backgroundScope, this)
        val manage = ManageRecurring(s.repo, s.events, AppScope(this)) { today }
        val rule = rent(start = "2026-01")
        manage.save(rule)

        manage.setPaused(rule, true)
        assertEquals("2026-01", s.repo.rules.value.single().startMonth)

        manage.setPaused(s.repo.rules.value.single(), false)
        val resumed = s.repo.rules.value.single()
        assertFalse(resumed.paused)
        assertEquals("2026-03", resumed.startMonth)
        assertEquals(listOf("2026-03"), due(resumed).map { it.month.toString() })
    }

    @Test
    fun `a rule that starts in the future keeps its start when resumed`() = runTest {
        val s = Setup(backgroundScope, this)
        val manage = ManageRecurring(s.repo, s.events, AppScope(this)) { today }
        val rule = rent(start = "2026-06").copy(paused = true)
        manage.save(rule)
        manage.setPaused(rule, false)
        assertEquals("2026-06", s.repo.rules.value.single().startMonth)
    }

    @Test
    fun `pausing keeps the rule and deleting can be undone with its history`() = runTest {
        val s = Setup(backgroundScope, this)
        val rule = rent()
        s.manage.save(rule)
        s.manage.setPaused(rule, true)
        assertTrue(s.repo.rules.value.single().paused)

        s.confirm.skip(due(rule.copy(paused = false)).single())
        s.manage.delete(s.repo.rules.value.single())
        assertTrue(s.repo.rules.value.isEmpty())
        assertTrue(s.repo.occurrences.value.isEmpty())

        s.log.items.last().undo!!.invoke()
        advanceUntilIdle()
        assertNotNull(s.repo.rules.value.singleOrNull())
        assertEquals(1, s.repo.occurrences.value.size)
    }
}
