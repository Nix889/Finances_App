package com.example.myapplication.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.repository.CatalogRepository
import com.example.myapplication.domain.AppScope
import com.example.myapplication.domain.MonthSession
import com.example.myapplication.util.round
import kotlinx.coroutines.flow.StateFlow

/** Categories, subcategories and their monthly budgets. */
class CategoriesViewModel(
    private val month: MonthSession,
    private val catalog: CatalogRepository,
    private val appScope: AppScope
) : ViewModel() {

    val monthlyData: StateFlow<MonthlyData> = month.monthlyData

    fun addCategory(name: String, iconName: String, colorHex: String, type: TransactionType) {
        appScope.launch { catalog.addCategory(Category(name = name, iconName = iconName, colorHex = colorHex, type = type)) }
    }

    fun updateCategory(category: Category) {
        appScope.launch { catalog.updateCategory(category) }
    }

    fun deleteCategory(categoryId: String) {
        appScope.launch { catalog.deleteCategory(categoryId) }
    }

    fun updateCategoryBudget(categoryId: String, budget: Double) {
        val monthYear = month.currentMonthYear.value
        appScope.launch { catalog.updateCategoryBudget(categoryId, monthYear, budget.round()) }
    }

    fun addSubcategory(name: String, categoryId: String, iconName: String? = null) {
        appScope.launch { catalog.addSubcategory(Subcategory(name = name, categoryId = categoryId, iconName = iconName)) }
    }

    fun updateSubcategory(subcategory: Subcategory) {
        appScope.launch { catalog.updateSubcategory(subcategory) }
    }

    fun deleteSubcategory(subCategoryId: String) {
        appScope.launch { catalog.deleteSubcategory(subCategoryId) }
    }

    fun updateSubcategoryBudget(subCategoryId: String, budget: Double, percentage: Double? = null) {
        val monthYear = month.currentMonthYear.value
        appScope.launch { catalog.updateSubcategoryBudget(subCategoryId, monthYear, budget.round(), percentage) }
    }
}
