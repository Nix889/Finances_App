package com.example.myapplication.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyDataTest {

    private fun tx(
        amount: Double,
        type: TransactionType,
        walletId: String = "w1",
        categoryId: String = "c1",
        toWalletId: String? = null
    ) = Transaction(
        amount = amount,
        note = "",
        dateTimestamp = 0L,
        categoryId = categoryId,
        toWalletId = toWalletId,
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
        val outgoing = tx(30.0, TransactionType.TRANSFER, walletId = "w1", toWalletId = "w2")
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
        val selfTransfer = tx(40.0, TransactionType.TRANSFER, walletId = "w1", toWalletId = "w1")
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

    @Test
    fun `transactions with subcategory calculate wallet balance accurately`() {
        val subcategoryTx = Transaction(
            amount = 45.0,
            note = "Groceries",
            dateTimestamp = 0L,
            categoryId = "c1",
            subCategoryId = "sub1",
            walletId = "w1",
            type = TransactionType.EXPENSE,
            monthYear = "2026-01"
        )
        val data = monthlyDataWith(initial = 100.0, transactions = listOf(subcategoryTx))
        assertEquals(55.0, data.getWalletBalance("w1"), 0.0)
    }

    @Test
    fun `subcategory budgets sum up to category total budget and global budget`() {
        val cat1 = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF0000", type = TransactionType.EXPENSE)
        val cat2 = Category(id = "c2", name = "Rent", iconName = "Home", colorHex = "#00FF00", type = TransactionType.EXPENSE)
        val sub1 = Subcategory(id = "s1", categoryId = "c1", name = "General")
        val sub2 = Subcategory(id = "s2", categoryId = "c1", name = "Groceries")

        val data = MonthlyData(
            monthYear = "2026-01",
            categories = listOf(cat1, cat2),
            subcategories = listOf(sub1, sub2),
            subcategoryBudgets = mapOf("s1" to 100.0, "s2" to 200.0),
            categoryBudgets = mapOf("c2" to 800.0)
        )

        assertEquals(300.0, data.getCategoryTotalBudget("c1"), 0.0)
        assertEquals(800.0, data.getCategoryTotalBudget("c2"), 0.0)
        assertEquals(1100.0, data.getTotalExpenseBudget(), 0.0)
        // planned savings (fixed monthly pot rules) are added; goal targets no longer are
        assertEquals(1600.0, data.getGlobalMonthlyBudget(plannedSavings = 500.0), 0.0)
        assertEquals(1100.0, data.getGlobalMonthlyBudget(plannedSavings = 0.0), 0.0)
    }

    @Test
    fun `category budget is used when its subcategories have no budget`() {
        val cat = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF0000", type = TransactionType.EXPENSE)
        val sub = Subcategory(id = "s1", categoryId = "c1", name = "Groceries")
        val data = MonthlyData(
            monthYear = "2026-01",
            categories = listOf(cat),
            subcategories = listOf(sub),
            subcategoryBudgets = mapOf("s1" to 0.0),
            categoryBudgets = mapOf("c1" to 250.0)
        )
        assertEquals(250.0, data.getCategoryTotalBudget("c1"), 0.0)
        assertEquals(250.0, data.getTotalExpenseBudget(), 0.0)
    }

    @Test
    fun `total expense budget ignores income categories and unknown ids`() {
        val expense = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF0000", type = TransactionType.EXPENSE)
        val income = Category(id = "c2", name = "Salary", iconName = "Work", colorHex = "#00FF00", type = TransactionType.INCOME)
        val data = MonthlyData(
            monthYear = "2026-01",
            categories = listOf(expense, income),
            categoryBudgets = mapOf("c1" to 100.0, "c2" to 5000.0, "gone" to 999.0)
        )
        assertEquals(100.0, data.getTotalExpenseBudget(), 0.0)
        assertEquals(0.0, data.getCategoryTotalBudget("unknown"), 0.0)
    }
}
