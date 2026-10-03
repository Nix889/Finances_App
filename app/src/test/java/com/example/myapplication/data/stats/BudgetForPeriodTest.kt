package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.YearMonth

class BudgetForPeriodTest {

    private val food = Category(id = "food", name = "Food", iconName = "x", colorHex = "#FF0000", type = TransactionType.EXPENSE)
    private val rent = Category(id = "rent", name = "Rent", iconName = "x", colorHex = "#00FF00", type = TransactionType.EXPENSE)
    private val salary = Category(id = "salary", name = "Salary", iconName = "x", colorHex = "#0000FF", type = TransactionType.INCOME)
    private val groceries = Subcategory(id = "groceries", categoryId = "food", name = "Groceries")
    private val general = Subcategory(id = "general", categoryId = "food", name = "General")

    private val jan = YearMonth.of(2026, 1)
    private val feb = YearMonth.of(2026, 2)
    private val mar = YearMonth.of(2026, 3)

    @Test
    fun `a category budget is summed over the months it exists in`() {
        val result = budgetForPeriod(
            listOf(jan, feb, mar), listOf(rent), emptyList(),
            listOf(CategoryBudget("rent", "2026-01", 800.0), CategoryBudget("rent", "2026-02", 800.0)),
            emptyList()
        )
        assertEquals(1600.0, result.getValue("rent"), 0.0)
    }

    @Test
    fun `months without any budget count as zero`() {
        val result = budgetForPeriod(listOf(jan, feb), listOf(rent), emptyList(), emptyList(), emptyList())
        assertEquals(0.0, result.getValue("rent"), 0.0)
    }

    @Test
    fun `subcategory budgets win over the category budget in that month`() {
        val result = budgetForPeriod(
            listOf(jan, feb), listOf(food), listOf(groceries, general),
            listOf(CategoryBudget("food", "2026-01", 999.0), CategoryBudget("food", "2026-02", 300.0)),
            listOf(SubcategoryBudget("groceries", "2026-01", 100.0), SubcategoryBudget("general", "2026-01", 50.0))
        )
        // January: subcategories 150 (the category's 999 is ignored); February: no sub budgets -> 300.
        assertEquals(450.0, result.getValue("food"), 0.0)
    }

    @Test
    fun `income categories are ignored`() {
        val result = budgetForPeriod(
            listOf(jan), listOf(salary, rent), emptyList(),
            listOf(CategoryBudget("salary", "2026-01", 5000.0)), emptyList()
        )
        assertFalse(result.containsKey("salary"))
    }

    @Test
    fun `a single month matches the monthly data rule`() {
        val categoryBudgets = listOf(CategoryBudget("food", "2026-01", 999.0), CategoryBudget("rent", "2026-01", 800.0))
        val subBudgets = listOf(SubcategoryBudget("groceries", "2026-01", 100.0), SubcategoryBudget("general", "2026-01", 50.0))
        val result = budgetForPeriod(listOf(jan), listOf(food, rent, salary), listOf(groceries, general), categoryBudgets, subBudgets)

        val data = MonthlyData(
            monthYear = "2026-01",
            categories = listOf(food, rent, salary),
            subcategories = listOf(groceries, general),
            categoryBudgets = categoryBudgets.associate { it.categoryId to it.budgetAmount },
            subcategoryBudgets = subBudgets.associate { it.subCategoryId to it.budgetAmount }
        )
        assertEquals(data.getCategoryTotalBudget("food"), result.getValue("food"), 0.0)
        assertEquals(data.getCategoryTotalBudget("rent"), result.getValue("rent"), 0.0)
        assertEquals(data.getTotalExpenseBudget(), result.values.sum(), 0.0)
    }

    @Test
    fun `budgets of months outside the period are not counted`() {
        val result = budgetForPeriod(
            listOf(feb), listOf(rent), emptyList(),
            listOf(CategoryBudget("rent", "2026-01", 800.0), CategoryBudget("rent", "2026-02", 700.0), CategoryBudget("rent", "2026-03", 600.0)),
            emptyList()
        )
        assertEquals(700.0, result.getValue("rent"), 0.0)
    }
}
