package com.example.myapplication.data.stats

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.SubcategoryBudget
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.util.round
import java.time.YearMonth

/**
 * Budget of every expense category over [months] (categoryId -> total). Month by month the rule is the
 * one used everywhere else (`MonthlyData.getCategoryTotalBudget`): the sum of the category's
 * subcategory budgets when there is one, otherwise the category's own budget; months without any
 * budget contribute 0. The monthly figures are then added up.
 */
fun budgetForPeriod(
    months: List<YearMonth>,
    categories: List<Category>,
    subcategories: List<Subcategory>,
    categoryBudgets: List<CategoryBudget>,
    subcategoryBudgets: List<SubcategoryBudget>
): Map<String, Double> {
    val subsByCategory = subcategories.groupBy { it.categoryId }
    val catBudget = categoryBudgets.associate { (it.categoryId to it.monthYear) to it.budgetAmount }
    val subBudget = subcategoryBudgets.associate { (it.subCategoryId to it.monthYear) to it.budgetAmount }
    return categories.filter { it.type == TransactionType.EXPENSE }.associate { category ->
        val total = months.sumOf { month ->
            val key = month.toString()
            val sumSubs = subsByCategory[category.id].orEmpty().sumOf { subBudget[it.id to key] ?: 0.0 }
            if (sumSubs > 0) sumSubs.round() else (catBudget[category.id to key] ?: 0.0).round()
        }
        category.id to total.round()
    }
}
