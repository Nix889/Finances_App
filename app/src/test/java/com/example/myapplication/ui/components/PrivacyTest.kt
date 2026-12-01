package com.example.myapplication.ui.components

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyTest {

    private fun tx(type: TransactionType, amount: Double) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = "c", walletId = "w", type = type
    )

    @Test
    fun `a small expense stays visible, a bigger one is hidden`() {
        assertFalse(hiddenInPrivacyMode(tx(TransactionType.EXPENSE, 12.5), 50.0))
        assertFalse(hiddenInPrivacyMode(tx(TransactionType.EXPENSE, 50.0), 50.0))
        assertTrue(hiddenInPrivacyMode(tx(TransactionType.EXPENSE, 50.01), 50.0))
    }

    @Test
    fun `income, transfers, loans and adjustments are always hidden`() {
        listOf(
            TransactionType.INCOME, TransactionType.TRANSFER, TransactionType.LOAN_GIVEN,
            TransactionType.LOAN_TAKEN, TransactionType.ADJUSTMENT
        ).forEach { assertTrue(it.name, hiddenInPrivacyMode(tx(it, 1.0), 50.0)) }
    }

    @Test
    fun `a limit of zero hides every expense`() {
        assertTrue(hiddenInPrivacyMode(tx(TransactionType.EXPENSE, 0.5), 0.0))
    }
}
