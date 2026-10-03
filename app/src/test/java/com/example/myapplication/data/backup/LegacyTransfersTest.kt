package com.example.myapplication.data.backup

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LegacyTransfersTest {

    private fun tx(type: TransactionType, categoryId: String, toWalletId: String? = null) = Transaction(
        id = "t", amount = 10.0, note = "", dateTimestamp = 0L, categoryId = categoryId,
        walletId = "A", type = type, toWalletId = toWalletId, monthYear = "2026-01"
    )

    @Test
    fun `old transfer moves its destination out of categoryId`() {
        val fixed = tx(TransactionType.TRANSFER, categoryId = "B").normalizeLegacyTransfer()
        assertEquals("B", fixed.toWalletId)
        assertEquals("", fixed.categoryId)
    }

    @Test
    fun `new transfer is left alone`() {
        val current = tx(TransactionType.TRANSFER, categoryId = "", toWalletId = "B")
        assertSame(current, current.normalizeLegacyTransfer())
    }

    @Test
    fun `normalising twice gives the same result`() {
        val once = tx(TransactionType.TRANSFER, categoryId = "B").normalizeLegacyTransfer()
        assertEquals(once, once.normalizeLegacyTransfer())
    }

    @Test
    fun `non-transfers keep their category and get no destination`() {
        val expense = tx(TransactionType.EXPENSE, categoryId = "food")
        assertSame(expense, expense.normalizeLegacyTransfer())
        assertNull(expense.normalizeLegacyTransfer().toWalletId)
    }

    @Test
    fun `transfer with nothing to move is unchanged`() {
        val broken = tx(TransactionType.TRANSFER, categoryId = "")
        assertSame(broken, broken.normalizeLegacyTransfer())
    }
}
