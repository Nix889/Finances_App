package com.example.myapplication.data.backup

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class LegacyBudgetsTest {

    private val food = Category("food", "Food", "x", "#FF0000", TransactionType.EXPENSE)
    private val general = Subcategory("food-general", "food", "General", "Category")
    private val lunch = Subcategory("food-lunch", "food", "Lunch", "Category")

    private fun bundle(
        categoryBudgets: List<CategoryBudget> = emptyList(),
        subcategoryBudgets: List<SubcategoryBudget> = emptyList()
    ) = BackupBundle(
        backupVersion = 6,
        categories = listOf(food),
        subcategories = listOf(general, lunch),
        categoryBudgets = categoryBudgets,
        subcategoryBudgets = subcategoryBudgets
    )

    @Test
    fun `a category budget becomes the budget of General when no subcategory had one that month`() {
        val folded = bundle(categoryBudgets = listOf(CategoryBudget("food", "2026-03", 300.0))).withCategoryBudgetsFolded()
        assertEquals(emptyList<CategoryBudget>(), folded.categoryBudgets)
        assertEquals(listOf(SubcategoryBudget("food-general", "2026-03", 300.0, null)), folded.subcategoryBudgets)
    }

    @Test
    fun `a category budget is ignored in a month where a subcategory had a budget`() {
        val folded = bundle(
            categoryBudgets = listOf(CategoryBudget("food", "2026-03", 300.0), CategoryBudget("food", "2026-04", 500.0)),
            subcategoryBudgets = listOf(SubcategoryBudget("food-lunch", "2026-03", 120.0))
        ).withCategoryBudgetsFolded()
        assertEquals(
            setOf(("food-lunch" to "2026-03"), ("food-general" to "2026-04")),
            folded.subcategoryBudgets.map { it.subCategoryId to it.monthYear }.toSet()
        )
        assertEquals(120.0, folded.subcategoryBudgets.single { it.subCategoryId == "food-lunch" }.budgetAmount, 0.0)
    }

    @Test
    fun `percentages are dropped and their amount kept`() {
        val folded = bundle(subcategoryBudgets = listOf(SubcategoryBudget("food-lunch", "2026-03", 60.0, 50.0))).withCategoryBudgetsFolded()
        assertNull(folded.subcategoryBudgets.single().percentage)
        assertEquals(60.0, folded.subcategoryBudgets.single().budgetAmount, 0.0)
    }

    @Test
    fun `applying it twice changes nothing`() {
        val once = bundle(categoryBudgets = listOf(CategoryBudget("food", "2026-03", 300.0))).withCategoryBudgetsFolded()
        assertSame(once, once.withCategoryBudgetsFolded())
    }

    @Test
    fun `a file of an older format is folded when read, a current one is left alone`() {
        val old = bundle(categoryBudgets = listOf(CategoryBudget("food", "2026-03", 300.0)))
        assertEquals(1, BackupCodec.fromJson(BackupCodec.toJson(old))!!.subcategoryBudgets.size)
        assertEquals(0, BackupCodec.fromJson(BackupCodec.toJson(old))!!.categoryBudgets.size)
        val current = old.copy(backupVersion = BACKUP_FORMAT_VERSION)
        assertEquals(1, BackupCodec.fromJson(BackupCodec.toJson(current))!!.categoryBudgets.size)
    }
}
