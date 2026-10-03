package com.example.myapplication.data.stats


/** Narrows the transactions of a period for drill-down; null / false means "any". */
data class PeriodFilter(
    val categoryId: String? = null,
    val subCategoryId: String? = null,
    /** Only transactions without a subcategory (the category's "General"). */
    val withoutSubcategory: Boolean = false,
    /** A `TransactionType` name, e.g. "EXPENSE". */
    val type: String? = null,
    val walletId: String? = null
) {
    val isEmpty: Boolean get() = this == PeriodFilter()
}

/** The category and subcategory budgets stored for the months of a period. */
data class PeriodBudgets(
    val categoryBudgets: List<com.example.myapplication.data.model.CategoryBudget> = emptyList(),
    val subcategoryBudgets: List<com.example.myapplication.data.model.SubcategoryBudget> = emptyList()
)
