package com.example.myapplication.domain

import com.example.myapplication.data.balance.BalanceGap
import com.example.myapplication.data.balance.BalanceTimeline
import com.example.myapplication.data.balance.deltasFromTransactions
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.WalletMonthlyConfig
import com.example.myapplication.fakes.EventLog
import com.example.myapplication.fakes.FakeTransactionRepository
import com.example.myapplication.fakes.FakeWalletRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset

class ManageBalanceHistoryTest {

    private class Setup(eventScope: CoroutineScope, appScope: CoroutineScope) {
        val wallets = FakeWalletRepository()
        val transactions = FakeTransactionRepository()
        val events = AppEvents()
        val log = EventLog(events, eventScope)
        val useCase = ManageBalanceHistory(wallets, transactions, events, AppScope(appScope), ZoneOffset.UTC)
    }

    private val gap = BalanceGap("A", YearMonth.of(2025, 1), YearMonth.of(2025, 4), 170.0)

    @Test
    fun `set checkpoint rounds and passes it to the repository`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.setCheckpoint("A", "2025-01", 300.004)
        assertEquals(listOf(Triple("A", "2025-01", 300.0)), s.wallets.checkpointCalls)
    }

    @Test
    fun `removing a checkpoint reports success without a message`() = runTest {
        val s = Setup(backgroundScope, this)
        assertTrue(s.useCase.removeCheckpoint("A", "2025-01"))
        assertEquals(listOf("A" to "2025-01"), s.wallets.removedCheckpoints)
        assertTrue(s.log.items.isEmpty())
    }

    @Test
    fun `the last checkpoint cannot be removed and the user is told`() = runTest {
        val s = Setup(backgroundScope, this)
        s.wallets.removeResult = false
        assertFalse(s.useCase.removeCheckpoint("A", "2025-01"))
        assertEquals(1, s.log.messages.size)
        assertTrue(s.log.messages.single().contains("starting balance"))
    }

    @Test
    fun `settling inserts the adjustment and announces it`() = runTest {
        val s = Setup(backgroundScope, this)
        s.useCase.settleGap(gap)
        val adjustment = s.transactions.transactions.values.single()
        assertEquals(TransactionType.ADJUSTMENT, adjustment.type)
        assertEquals(170.0, adjustment.amount, 0.0)
        assertEquals("2025-03", adjustment.monthYear)
        assertTrue(s.log.messages.single().startsWith("Settled untracked difference"))
    }

    @Test
    fun `settling really closes the gap and undo opens it again`() = runTest {
        val s = Setup(backgroundScope, this)
        val checkpoints = listOf(WalletMonthlyConfig("A", "2025-01", 300.0), WalletMonthlyConfig("A", "2025-04", 550.0))
        fun gapsNow() = BalanceTimeline(checkpoints, deltasFromTransactions(s.transactions.transactions.values.toList())).gaps()
        val before = gapsNow().single()
        assertEquals(250.0, before.amount, 0.0)

        s.useCase.settleGap(before)
        assertTrue(gapsNow().isEmpty())

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertEquals(250.0, gapsNow().single().amount, 0.0)
    }

    @Test
    fun `undo still works after the history screen is gone`() = runTest {
        val s = Setup(backgroundScope, this)
        val screen = CoroutineScope(Job())
        screen.launch { s.useCase.settleGap(gap) }.join()
        screen.cancel()

        s.log.items.single().undo!!.invoke()
        advanceUntilIdle()
        assertTrue(s.transactions.transactions.isEmpty())
    }

    @Test
    fun `balance session exposes the gaps of the repository timeline`() = runTest {
        val repo = FakeWalletRepository()
        val session = BalanceSession(repo, backgroundScope)
        repo.timeline.value = BalanceTimeline(
            listOf(WalletMonthlyConfig("A", "2025-01", 100.0), WalletMonthlyConfig("A", "2025-03", 150.0)),
            emptyList()
        )
        val gaps = session.gaps.first { it.isNotEmpty() }
        assertEquals(50.0, gaps.single().amount, 0.0)
        assertNotNull(session.timeline.value)

        repo.timeline.value = BalanceTimeline(listOf(WalletMonthlyConfig("A", "2025-01", 100.0)), emptyList())
        assertTrue(session.gaps.first { it.isEmpty() }.isEmpty())
        assertNull(session.timeline.value.firstCheckpointMonth("B"))
    }
}
