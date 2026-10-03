package com.example.myapplication.domain

import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeSavingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class PotActionsTest {

    private val now = 1_773_576_000_000L // 2026-03-15T12:00:00Z

    private fun pot(id: String = "p1", balance: Double = 0.0) = SavingPot(id = id, name = id, walletId = "w1")

    private class Setup(eventScope: CoroutineScope, appScope: CoroutineScope, now: Long) {
        val repo = FakeSavingsRepository()
        val events = AppEvents()
        val log = EventLog(events, eventScope)
        val actions = PotActions(repo, events, AppScope(appScope), now = { now }, zone = ZoneOffset.UTC)
    }

    @Test
    fun `save trims the name, rounds and clears the target of open pots`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.savePot(SavingPot(id = "a", name = "  Trip  ", kind = PotKind.GOAL, targetAmount = 100.005, walletId = "w1", ruleValue = 10.004))
        val goal = s.repo.pots.value.single()
        assertEquals("Trip", goal.name)
        assertEquals(100.01, goal.targetAmount!!, 0.0)
        assertEquals(10.0, goal.ruleValue, 0.0)

        s.actions.savePot(goal.copy(kind = PotKind.OPEN))
        assertNull(s.repo.pots.value.single().targetAmount)
    }

    @Test
    fun `allocate ignores zero and negative amounts`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.allocate("p1", 0.0)
        s.actions.allocate("p1", -5.0)
        s.actions.allocate("p1", 0.004)
        assertTrue(s.repo.entries.value.isEmpty())
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `allocate rounds, dates the entry now and undo removes it`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.allocate("p1", 12.345, note = "bonus")
        val entry = s.repo.entries.value.single()
        assertEquals(12.35, entry.amount, 0.0)
        assertEquals("2026-03", entry.monthYear)
        assertEquals(now, entry.timestamp)
        assertEquals(EntrySource.ALLOCATION, entry.source)
        assertEquals("bonus", entry.note)
        assertTrue(s.log.messages.single().startsWith("Reserved"))

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.repo.entries.value.isEmpty())
    }

    @Test
    fun `withdraw never takes more than the pot holds`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.repo.addSavingEntry(SavingEntry(potId = "p1", amount = 50.0, monthYear = "2026-03"))
        s.actions.withdraw("p1", 80.0)
        assertEquals(0.0, s.repo.getSavingPotBalance("p1"), 0.0)
        assertTrue(s.log.messages.single().startsWith("Released"))
        assertEquals(EntrySource.WITHDRAWAL, s.repo.entries.value.last().source)
    }

    @Test
    fun `withdraw from an empty pot does nothing`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.withdraw("p1", 10.0)
        assertTrue(s.repo.entries.value.isEmpty())
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `archive releases the balance and flags the pot`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.repo.saveSavingPot(pot())
        s.repo.addSavingEntry(SavingEntry(potId = "p1", amount = 30.0, monthYear = "2026-03"))
        s.actions.archive("p1")
        assertTrue(s.repo.pots.value.single().archived)
        assertEquals(0.0, s.repo.getSavingPotBalance("p1"), 0.0)
        assertEquals("Archived", s.repo.entries.value.last().note)
    }

    @Test
    fun `archive of an empty pot adds no entry and restore flips the flag back`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.repo.saveSavingPot(pot())
        s.actions.archive("p1")
        assertTrue(s.repo.entries.value.isEmpty())
        s.actions.restore("p1")
        assertFalse(s.repo.pots.value.single().archived)
    }

    @Test
    fun `archiving an unknown pot is ignored`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.archive("ghost")
        s.actions.restore("ghost")
        assertTrue(s.repo.pots.value.isEmpty())
    }

    @Test
    fun `delete removes the pot and its history`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.repo.saveSavingPot(pot())
        s.repo.addSavingEntry(SavingEntry(potId = "p1", amount = 1.0, monthYear = "2026-03"))
        s.actions.delete("p1")
        assertTrue(s.repo.pots.value.isEmpty())
        assertTrue(s.repo.entries.value.isEmpty())
    }

    @Test
    fun `suggestions apply as one batch with one undo and skip non-positive amounts`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.applySuggestions(mapOf("a" to 10.0, "b" to 20.0, "c" to 0.0, "d" to -3.0), note = "April plan")
        assertEquals(2, s.repo.entries.value.size)
        assertTrue(s.repo.entries.value.all { it.source == EntrySource.SUGGESTION && it.note == "April plan" })
        assertEquals(1, s.log.items.size)
        assertTrue(s.log.messages.single().endsWith("for 2 pot(s)"))

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.repo.entries.value.isEmpty())
    }

    @Test
    fun `suggestions with nothing valid do nothing`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.applySuggestions(mapOf("a" to 0.0), "x")
        assertTrue(s.repo.entries.value.isEmpty())
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `start fresh resets and tells the user`() = runTest {
        val s = Setup(backgroundScope, this, now)
        s.actions.startFresh()
        assertEquals(1, s.repo.startFreshCalls)
        assertEquals("Savings reset. Create your first pot.", s.log.messages.single())
    }
}
