package com.example.myapplication.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication.data.local.AppDatabase
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.RecurringRule
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Deleting a category must not leave rows that point at it or at its subcategories. */
@RunWith(AndroidJUnit4::class)
class CategoryDeleteTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: RoomFinanceRepository

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomFinanceRepository(db)
        repo.addWallet(Wallet("W", "Cash", "#000", "Wallet", 0L), 100.0)
        repo.addCategory(Category(id = "food", name = "Food", iconName = "Fastfood", colorHex = "#F00", type = TransactionType.EXPENSE))
        repo.addSubcategory(Subcategory(id = "groceries", categoryId = "food", name = "Groceries"))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun deletingACategoryClearsWhatPointsAtItsSubcategories() = runBlocking {
        repo.updateSubcategoryBudget("groceries", "2026-01", 50.0)
        repo.insertTransaction(
            Transaction(
                id = "t1", amount = 5.0, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "food",
                walletId = "W", type = TransactionType.EXPENSE, subCategoryId = "groceries"
            )
        )
        db.financeDao().insertRecurringRule(
            RecurringRule(id = "r1", amount = 9.0, walletId = "W", categoryId = "food", subCategoryId = "groceries", dayOfMonth = 1, startMonth = "2026-01")
        )

        repo.deleteCategory("food")

        assertTrue(db.financeDao().getSubcategoryBudgetsListByMonth("2026-01").isEmpty())
        assertNull(db.financeDao().getTransactionById("t1")!!.subCategoryId)
        val rule = db.financeDao().getRecurringRule("r1")!!
        assertEquals("", rule.categoryId)
        assertNull(rule.subCategoryId)
        assertTrue(repo.getMonthlyData("2026-01").first().subcategories.none { it.id == "groceries" })
    }

    @Test
    fun otherCategoriesAreUntouched() = runBlocking {
        repo.addCategory(Category(id = "fun", name = "Fun", iconName = "Movie", colorHex = "#00F", type = TransactionType.EXPENSE))
        repo.addSubcategory(Subcategory(id = "cinema", categoryId = "fun", name = "Cinema"))
        repo.updateSubcategoryBudget("cinema", "2026-01", 20.0)
        db.financeDao().insertRecurringRule(
            RecurringRule(id = "r2", amount = 9.0, walletId = "W", categoryId = "fun", subCategoryId = "cinema", dayOfMonth = 1, startMonth = "2026-01")
        )

        repo.deleteCategory("food")

        assertEquals(1, db.financeDao().getSubcategoryBudgetsListByMonth("2026-01").size)
        assertEquals("fun", db.financeDao().getRecurringRule("r2")!!.categoryId)
    }
}
