package com.example.myapplication.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.OccurrenceStatus
import com.example.myapplication.data.model.RecurringOccurrence
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** An added occurrence only counts while the transaction it recorded still exists. */
@RunWith(AndroidJUnit4::class)
class RecurringOccurrenceTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        repo.addWallet(Wallet("W", "Cash", "#000", "Wallet", 0L), 100.0)
    }

    @After
    fun tearDown() = db.close()

    private fun tx(id: String) = Transaction(
        id = id, amount = 5.0, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "c", walletId = "W", type = TransactionType.EXPENSE
    )

    @Test
    fun deletingTheRecordedTransactionMakesTheOccurrencePendingAgain() = runBlocking {
        repo.insertTransaction(tx("rec-r1-2026-01"))
        repo.saveOccurrence(RecurringOccurrence("r1", "2026-01", OccurrenceStatus.ADDED, "rec-r1-2026-01"))
        repo.saveOccurrence(RecurringOccurrence("r1", "2026-02", OccurrenceStatus.SKIPPED))
        assertEquals(2, repo.getRecurringOccurrences().first().size)

        repo.deleteTransaction("rec-r1-2026-01")

        assertEquals(listOf("2026-02"), repo.getRecurringOccurrences().first().map { it.monthYear })
    }

    @Test
    fun restoringTheTransactionBringsTheOccurrenceBack() = runBlocking {
        val recorded = tx("rec-r1-2026-01")
        repo.insertTransaction(recorded)
        repo.saveOccurrence(RecurringOccurrence("r1", "2026-01", OccurrenceStatus.ADDED, recorded.id))
        repo.deleteTransaction(recorded.id)
        repo.insertTransaction(recorded)
        assertEquals(1, repo.getRecurringOccurrences().first().size)
    }
}
