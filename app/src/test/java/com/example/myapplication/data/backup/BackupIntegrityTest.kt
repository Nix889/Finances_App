package com.example.myapplication.data.backup

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.SavingEntry
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupIntegrityTest {

    private val wallet = Wallet(id = "w1", name = "Cash", colorHex = "#000000", iconName = "Wallet")
    private val category = Category(id = "c1", name = "Food", iconName = "Fastfood", colorHex = "#FF0000", type = TransactionType.EXPENSE)

    private fun tx(wallet: String, to: String? = null) = Transaction(
        amount = 1.0, note = "", dateTimestamp = 0L, categoryId = "c1", walletId = wallet,
        type = if (to == null) TransactionType.EXPENSE else TransactionType.TRANSFER, monthYear = "2026-01", toWalletId = to
    )

    @Test
    fun `a consistent backup has no problems`() {
        val bundle = BackupBundle(
            wallets = listOf(wallet), categories = listOf(category),
            subcategories = listOf(Subcategory(categoryId = "c1", name = "General")),
            transactions = listOf(tx("w1"))
        )
        val result = bundle.checkIntegrity()
        assertNull(result.blocking)
        assertEquals(0, result.orphanTransactions)
    }

    @Test
    fun `a subcategory without its category blocks the restore`() {
        val bundle = BackupBundle(subcategories = listOf(Subcategory(categoryId = "gone", name = "General")))
        assertNotNull(bundle.checkIntegrity().blocking)
    }

    @Test
    fun `a pot entry without its pot blocks the restore`() {
        val bundle = BackupBundle(savingEntries = listOf(SavingEntry(potId = "gone", amount = 1.0, timestamp = 0L, monthYear = "2026-01")))
        assertNotNull(bundle.checkIntegrity().blocking)
    }

    @Test
    fun `transactions of a missing wallet are counted but do not block`() {
        val bundle = BackupBundle(wallets = listOf(wallet), transactions = listOf(tx("w1"), tx("gone"), tx("w1", to = "gone2")))
        val result = bundle.checkIntegrity()
        assertNull(result.blocking)
        assertEquals(2, result.orphanTransactions)
    }
}
