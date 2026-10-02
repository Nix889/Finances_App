package com.example.myapplication.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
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
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class RoomFinanceRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    private fun millis(y: Int, m: Int, d: Int) =
        LocalDate.of(y, m, d).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val creation = millis(2026, 1, 1)
    private val jan20 = millis(2026, 1, 20)

    private fun wallet(id: String) = Wallet(id, id, "#FF0000", "Wallet", creation, 0.0)

    private fun transfer(id: String, from: String, to: String, amount: Double, ts: Long = jan20) = Transaction(
        id = id, amount = amount, note = "", dateTimestamp = ts, categoryId = to, walletId = from,
        type = TransactionType.TRANSFER
    )

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        repo.addWallet(wallet("A"), 100.0, "2026-01")
        repo.addWallet(wallet("B"), 0.0, "2026-01")
        repo.addWallet(wallet("C"), 0.0, "2026-01")
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun febInitial(walletId: String): Double =
        db.financeDao().getConfigForWalletMonth(walletId, "2026-02")?.initialBalance ?: Double.NaN

    @Test
    fun transfer_carriesForwardToBothWallets() = runBlocking {
        repo.insertTransactions(listOf(transfer("t1", "A", "B", 40.0)))
        assertEquals(60.0, febInitial("A"), 0.001)
        assertEquals(40.0, febInitial("B"), 0.001)
    }

    @Test
    fun editingTransferDestination_refreshesOldAndNewDestination() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.insertTransaction(transfer("t1", "A", "C", 40.0))
        assertEquals(0.0, febInitial("B"), 0.001)
        assertEquals(40.0, febInitial("C"), 0.001)
        assertEquals(60.0, febInitial("A"), 0.001)
    }

    @Test
    fun deletingTransfer_refreshesDestination() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.deleteTransaction("t1")
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(0.0, febInitial("B"), 0.001)
    }

    @Test
    fun movingTransactionToLaterMonth_updatesChain() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.insertTransaction(transfer("t1", "A", "B", 40.0, ts = millis(2026, 3, 5)))
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(60.0, db.financeDao().getConfigForWalletMonth("A", "2026-04")!!.initialBalance, 0.001)
    }

    @Test
    fun deletingWalletWithTransfers_refreshesPartnerWallet() = runBlocking {
        repo.insertTransaction(transfer("t1", "A", "B", 40.0))
        repo.deleteWallet("B", alsoDeleteTransactions = true)
        assertEquals(100.0, febInitial("A"), 0.001)
    }

    @Test
    fun deleteTransactions_removesAllAndRecalculates() = runBlocking {
        repo.insertTransactions(listOf(transfer("t1", "A", "B", 10.0), transfer("t2", "A", "B", 20.0)))
        repo.deleteTransactions(listOf("t1", "t2"))
        assertEquals(100.0, febInitial("A"), 0.001)
        assertEquals(0.0, febInitial("B"), 0.001)
    }

    @Test
    fun editInLaterMonth_doesNotTouchEarlierMonths() = runBlocking {
        // Plant a sentinel in an old month; a change months later must not rewrite it.
        db.financeDao().insertWalletConfig(com.example.myapplication.data.model.WalletMonthlyConfig("A", "2026-03", 999.0))
        repo.insertTransaction(transfer("t1", "A", "B", 10.0, ts = millis(2026, 6, 10)))
        assertEquals(999.0, db.financeDao().getConfigForWalletMonth("A", "2026-03")!!.initialBalance, 0.0)
        assertEquals(90.0, db.financeDao().getConfigForWalletMonth("A", "2026-07")!!.initialBalance, 0.001)
    }

    @Test
    fun backdatedBeforeWalletCreation_isIdempotentAndKeepsAnchor() = runBlocking {
        val income = Transaction(
            id = "i1", amount = 30.0, note = "", dateTimestamp = millis(2025, 12, 15), categoryId = "c",
            walletId = "A", type = TransactionType.INCOME
        )
        repo.insertTransaction(income)
        repo.insertTransaction(income.copy(note = "edited"))
        repo.insertTransaction(income.copy(note = "edited again"))
        assertEquals(100.0, db.financeDao().getConfigForWalletMonth("A", "2026-01")!!.initialBalance, 0.0)
        // opening(Dec) = opening(Jan) - net(Dec) = 100 - 30
        assertEquals(70.0, db.financeDao().getConfigForWalletMonth("A", "2025-12")!!.initialBalance, 0.0)
    }

    @Test
    fun monthlyData_listsTransactionsNewestFirst_regardlessOfInsertOrder() = runBlocking {
        fun income(id: String, ts: Long) = Transaction(
            id = id, amount = 1.0, note = "", dateTimestamp = ts, categoryId = "c",
            walletId = "A", type = TransactionType.INCOME
        )
        // Inserted out of date order: a back-dated entry arrives last.
        repo.insertTransaction(income("mid", millis(2026, 1, 20)))
        repo.insertTransaction(income("newest", millis(2026, 1, 28)))
        repo.insertTransaction(income("backdated", millis(2026, 1, 5)))

        val ids = repo.getMonthlyData("2026-01").first().transactions.map { it.id }
        assertEquals(listOf("newest", "mid", "backdated"), ids)
    }
}
