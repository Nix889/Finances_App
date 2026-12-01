package com.example.myapplication.data.backup

import com.example.myapplication.data.model.SubcategoryBudget

/**
 * Budgets live on subcategories only (backup format 7). A backup of an older format may carry category budgets: one
 * of a month in which none of the category's subcategories has a budget becomes the budget of its "General"
 * subcategory (what the old sum rule showed); the others were ignored. Percentages are dropped, their amount stays.
 * Applying it again changes nothing, because the category budgets are gone afterwards.
 */
fun BackupBundle.withCategoryBudgetsFolded(): BackupBundle {
    if (categoryBudgets.isEmpty() && subcategoryBudgets.none { it.percentage != null }) return this
    val generalOf = subcategories.filter { it.name == "General" }.associate { it.categoryId to it.id }
    val categoryOf = subcategories.associate { it.id to it.categoryId }
    val withBudget = subcategoryBudgets
        .filter { it.budgetAmount > 0.0 }
        .mapNotNull { budget -> categoryOf[budget.subCategoryId]?.let { it to budget.monthYear } }
        .toSet()
    val folded = categoryBudgets
        .filter { it.budgetAmount > 0.0 && (it.categoryId to it.monthYear) !in withBudget }
        .mapNotNull { budget ->
            generalOf[budget.categoryId]?.let { SubcategoryBudget(it, budget.monthYear, budget.budgetAmount, null) }
        }
    val kept = subcategoryBudgets.map { it.copy(percentage = null) }
    // A folded budget never replaces an existing one: it is only made where the category had none that month.
    val merged = (kept + folded).distinctBy { it.subCategoryId to it.monthYear }
    return copy(categoryBudgets = emptyList(), subcategoryBudgets = merged)
}
