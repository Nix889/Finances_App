package com.example.myapplication.ui.screen

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class DayNetTest {

    private fun tx(type: TransactionType, amount: Double) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w", type = type
    )

    @Test
    fun `money in adds and money out subtracts`() {
        val day = listOf(
            tx(TransactionType.INCOME, 100.0),
            tx(TransactionType.EXPENSE, 30.0),
            tx(TransactionType.LOAN_GIVEN, 20.0),
            tx(TransactionType.LOAN_TAKEN, 5.0)
        )
        assertEquals(55.0, dayNet(day), 0.0)
    }

    @Test
    fun `transfers between own wallets do not count`() {
        assertEquals(0.0, dayNet(listOf(tx(TransactionType.TRANSFER, 500.0))), 0.0)
    }

    @Test
    fun `a balance adjustment counts with its own sign`() {
        assertEquals(15.0, dayNet(listOf(tx(TransactionType.ADJUSTMENT, 15.0))), 0.0)
        assertEquals(-15.0, dayNet(listOf(tx(TransactionType.ADJUSTMENT, -15.0))), 0.0)
    }
}
