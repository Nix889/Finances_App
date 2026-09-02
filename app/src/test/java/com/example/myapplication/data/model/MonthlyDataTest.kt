package com.example.myapplication.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyDataTest {

    private fun tx(
        amount: Double,
        type: TransactionType,
        walletId: String = "w1",
        categoryId: String = "c1"
    ) = Transaction(
        amount = amount,
        note = "",
        dateTimestamp = 0L,
        categoryId = categoryId,
        walletId = walletId,
        type = type,
        monthYear = "2026-01"
    )

    private fun monthlyDataWith(initial: Double, transactions: List<Transaction>) = MonthlyData(
        monthYear = "2026-01",
        walletConfigs = listOf(WalletMonthlyConfig("w1", "2026-01", initial)),
        transactions = transactions
    )

    @Test
    fun `income increases balance, expense decreases it`() {
        val data = monthlyDataWith(
            initial = 100.0,
            transactions = listOf(
                tx(50.0, TransactionType.INCOME),
                tx(20.0, TransactionType.EXPENSE)
            )
        )
        assertEquals(130.0, data.getWalletBalance("w1"), 0.0)
    }

    @Test
    fun `transfer out of a wallet decreases it, transfer into it increases it`() {
        // w1 -> w2 transfer: source wallet's transaction has walletId=w1, categoryId=w2 (destination)
        val outgoing = tx(30.0, TransactionType.TRANSFER, walletId = "w1", categoryId = "w2")
        val data = MonthlyData(
            monthYear = "2026-01",
            walletConfigs = listOf(
                WalletMonthlyConfig("w1", "2026-01", 100.0),
                WalletMonthlyConfig("w2", "2026-01", 50.0)
            ),
            transactions = listOf(outgoing)
        )
        assertEquals(70.0, data.getWalletBalance("w1"), 0.0)
        assertEquals(80.0, data.getWalletBalance("w2"), 0.0)
    }

    @Test
    fun `self-transfer nets to zero instead of creating or destroying money`() {
        val selfTransfer = tx(40.0, TransactionType.TRANSFER, walletId = "w1", categoryId = "w1")
        val data = monthlyDataWith(initial = 100.0, transactions = listOf(selfTransfer))
        assertEquals(100.0, data.getWalletBalance("w1"), 0.0)
    }

    @Test
    fun `loan taken increases balance, loan given decreases it`() {
        val data = monthlyDataWith(
            initial = 0.0,
            transactions = listOf(
                tx(200.0, TransactionType.LOAN_TAKEN),
                tx(75.0, TransactionType.LOAN_GIVEN)
            )
        )
        assertEquals(125.0, data.getWalletBalance("w1"), 0.0)
    }

    @Test
    fun `wallet with no config defaults to zero starting balance`() {
        val data = MonthlyData(monthYear = "2026-01")
        assertEquals(0.0, data.getWalletBalance("unknown-wallet"), 0.0)
    }
}
