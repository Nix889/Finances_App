package com.example.myapplication.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.SavingGoal
import com.example.myapplication.data.model.SavingPot
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavingsRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        repo.addWallet(Wallet("S", "Savings", "#000", "Wallet", 0L, 0.0, true), 1000.0, "2026-01")
    }

    @After
    fun tearDown() = db.close()

    private fun pot(id: String) = SavingPot(id = id, name = id, walletId = "S")
    private fun entry(id: String, potId: String, amount: Double, txId: String? = null) =
        SavingEntry(id = id, potId = potId, amount = amount, monthYear = "2026-01", transactionId = txId)

    @Test
    fun potBalanceIsTheSumOfItsEntries() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.addSavingEntries(listOf(entry("e1", "p1", 100.0), entry("e2", "p1", -30.0)))
        assertEquals(70.0, repo.getSavingPotBalance("p1"), 0.0)
    }

    @Test
    fun deletingAPotDeletesItsEntries() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.addSavingEntry(entry("e1", "p1", 100.0))
        repo.deleteSavingPot("p1")
        assertEquals(0, repo.getSavingEntries().first().size)
    }

    @Test
    fun entriesCanBeFoundAndRemovedByTransaction() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.addSavingEntry(entry("e1", "p1", 100.0, txId = "t1"))
        repo.addSavingEntry(entry("e2", "p1", 5.0))
        assertEquals(listOf("e1"), repo.getSavingEntriesForTransaction("t1").map { it.id })
        repo.deleteSavingEntriesForTransaction("t1")
        assertEquals(listOf("e2"), repo.getSavingEntries().first().map { it.id })
    }

    @Test
    fun startFreshClearsLegacySavingsAndGoalLinksButKeepsTransactions() = runBlocking {
        db.financeDao().insertSavingGoal(SavingGoal(id = "g1", name = "Old", targetAmount = 100.0))
        repo.insertTransaction(
            Transaction(
                id = "t1", amount = 10.0, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "c",
                walletId = "S", type = TransactionType.EXPENSE, savingPotId = "g1"
            )
        )
        assertEquals(true, repo.legacySavingRowCount().first() > 0)
        repo.startFreshSavings()
        assertEquals(0, repo.legacySavingRowCount().first())
        val tx = db.financeDao().getTransactionById("t1")!!
        assertNull(tx.savingPotId)
        assertEquals(10.0, tx.amount, 0.0)
    }

    @Test
    fun backupRoundTripKeepsPotsAndEntries() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.addSavingEntry(entry("e1", "p1", 100.0))
        val bundle = repo.readBackup("USD")
        repo.restoreBackup(bundle.copy(savingPots = emptyList(), savingEntries = emptyList()))
        assertEquals(0, repo.getSavingPots().first().size)
        repo.restoreBackup(bundle)
        assertEquals(listOf("p1"), repo.getSavingPots().first().map { it.id })
        assertEquals(100.0, repo.getSavingPotBalance("p1"), 0.0)
        assertEquals(true, repo.getSavingPotsForWallet("S").isNotEmpty())
    }

    @Test
    fun walletSavingsFlagCanBeToggled() = runBlocking {
        repo.setWalletSavings("S", false)
        assertEquals(false, db.financeDao().getWalletById("S")!!.isSavings)
        repo.setWalletSavings("S", true)
        assertEquals(true, db.financeDao().getWalletById("S")!!.isSavings)
    }

    private fun tx(id: String, amount: Double = 100.0) = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "c",
        walletId = "S", type = TransactionType.EXPENSE
    )

    @Test
    fun entriesLinkedToATransactionAreReplacedOnEdit() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.insertTransactionsWithEntries(listOf(tx("t1")), mapOf("t1" to listOf(entry("e1", "p1", -40.0, txId = "t1"))))
        assertEquals(-40.0, repo.getSavingPotBalance("p1"), 0.0)
        // edit: the transaction now takes 25 from the pot
        repo.insertTransactionsWithEntries(listOf(tx("t1", 90.0)), mapOf("t1" to listOf(entry("e2", "p1", -25.0, txId = "t1"))))
        assertEquals(-25.0, repo.getSavingPotBalance("p1"), 0.0)
        // edit again with no pot: entries disappear
        repo.insertTransactionsWithEntries(listOf(tx("t1", 90.0)), emptyMap())
        assertEquals(0.0, repo.getSavingPotBalance("p1"), 0.0)
    }

    @Test
    fun deletingATransactionRemovesItsEntries() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        repo.addSavingEntry(entry("manual", "p1", 200.0))
        repo.insertTransactionsWithEntries(listOf(tx("t1")), mapOf("t1" to listOf(entry("e1", "p1", -40.0, txId = "t1"))))
        repo.deleteTransaction("t1")
        assertEquals(200.0, repo.getSavingPotBalance("p1"), 0.0)
        assertEquals(listOf("manual"), repo.getSavingEntries().first().map { it.id })
    }

    @Test
    fun undoingADeleteRestoresTheTransactionAndItsEntries() = runBlocking {
        repo.saveSavingPot(pot("p1"))
        val original = tx("t1")
        val linked = listOf(entry("e1", "p1", -40.0, txId = "t1"))
        repo.insertTransactionsWithEntries(listOf(original), mapOf("t1" to linked))
        repo.deleteTransaction("t1")
        assertEquals(0.0, repo.getSavingPotBalance("p1"), 0.0)
        repo.insertTransactionsWithEntries(listOf(original), mapOf("t1" to linked))
        assertEquals(-40.0, repo.getSavingPotBalance("p1"), 0.0)
    }

    @Test
    fun deletingAWalletWithTransactionsRemovesTheirEntries() = runBlocking {
        repo.addWallet(Wallet("T", "Other", "#000", "Wallet", 0L, 0.0, false), 0.0, "2026-01")
        repo.saveSavingPot(pot("p1"))
        repo.insertTransactionsWithEntries(
            listOf(tx("t1").copy(walletId = "T")),
            mapOf("t1" to listOf(entry("e1", "p1", 55.0, txId = "t1")))
        )
        repo.deleteWallet("T", alsoDeleteTransactions = true)
        assertEquals(0.0, repo.getSavingPotBalance("p1"), 0.0)
    }
}
