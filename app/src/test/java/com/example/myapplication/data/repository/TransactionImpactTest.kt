package com.example.myapplication.data.repository

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionImpactTest {

    private fun tx(
        type: TransactionType,
        walletId: String = "A",
        categoryId: String = "cat",
        toWalletId: String? = null,
        month: String = "2026-03"
    ) = Transaction(
        amount = 10.0, note = "", dateTimestamp = 0L,
        categoryId = categoryId, toWalletId = toWalletId, walletId = walletId, type = type, monthYear = month
    )

    @Test
    fun `expense touches only its wallet`() {
        assertEquals(setOf("A"), tx(TransactionType.EXPENSE).affectedWalletIds())
    }

    @Test
    fun `transfer touches source and destination`() {
        assertEquals(setOf("A", "B"), tx(TransactionType.TRANSFER, toWalletId = "B").affectedWalletIds())
    }

    @Test
    fun `loan categoryId is not treated as a wallet`() {
        assertEquals(setOf("A"), tx(TransactionType.LOAN_GIVEN, categoryId = "").affectedWalletIds())
    }

    @Test
    fun `delete of a transfer refreshes the destination wallet`() {
        val old = tx(TransactionType.TRANSFER, toWalletId = "B")
        assertEquals(mapOf("A" to "2026-03", "B" to "2026-03"), recalculationStartMonths(listOf(old to null)))
    }

    @Test
    fun `changing a transfer destination refreshes old and new destination`() {
        val old = tx(TransactionType.TRANSFER, toWalletId = "B")
        val new = old.copy(toWalletId = "C")
        assertEquals(
            mapOf("A" to "2026-03", "B" to "2026-03", "C" to "2026-03"),
            recalculationStartMonths(listOf(old to new))
        )
    }

    @Test
    fun `start month is the earliest of old and new month`() {
        val old = tx(TransactionType.EXPENSE, month = "2026-05")
        val new = old.copy(monthYear = "2026-02")
        assertEquals(mapOf("A" to "2026-02"), recalculationStartMonths(listOf(old to new)))
    }

    @Test
    fun `several changes keep the earliest month per wallet`() {
        val a = tx(TransactionType.EXPENSE, month = "2026-04")
        val b = tx(TransactionType.EXPENSE, month = "2026-01")
        assertEquals(mapOf("A" to "2026-01"), recalculationStartMonths(listOf(null to a, null to b)))
    }
}
