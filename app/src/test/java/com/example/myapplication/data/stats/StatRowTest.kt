package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test

class StatRowTest {

    private fun tx(
        amount: Double,
        type: TransactionType = TransactionType.EXPENSE,
        month: String = "2026-01",
        category: String = "food",
        sub: String? = null,
        wallet: String = "w1"
    ) = Transaction(
        amount = amount, note = "", dateTimestamp = 0L, categoryId = category, walletId = wallet,
        type = type, monthYear = month, subCategoryId = sub
    )

    @Test
    fun `rows are summed per month, type, category, subcategory and wallet`() {
        val rows = listOf(
            tx(10.10), tx(20.20),
            tx(5.0, sub = "groceries"),
            tx(7.0, month = "2026-02"),
            tx(100.0, type = TransactionType.INCOME, category = "salary"),
            tx(3.0, wallet = "w2")
        ).toStatRows()

        assertEquals(5, rows.size)
        val food = rows.single { it.monthYear == "2026-01" && it.categoryId == "food" && it.subCategoryId == null && it.walletId == "w1" && it.type == TransactionType.EXPENSE }
        assertEquals(30.3, food.total, 0.0)
        assertEquals(2, food.count)
        assertEquals(5.0, rows.single { it.subCategoryId == "groceries" }.total, 0.0)
        assertEquals(7.0, rows.single { it.monthYear == "2026-02" }.total, 0.0)
        assertEquals(100.0, rows.single { it.type == TransactionType.INCOME }.total, 0.0)
        assertEquals(3.0, rows.single { it.walletId == "w2" }.total, 0.0)
    }

    @Test
    fun `empty list gives no rows`() {
        assertEquals(emptyList<StatRow>(), emptyList<Transaction>().toStatRows())
    }
}
