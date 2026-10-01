package com.example.myapplication.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType

enum class TypeFilter(val label: String) {
    EXPENSE("Expense"), INCOME("Income"), TRANSFER("Transfer"), LOANS("Loans");

    fun matches(type: TransactionType): Boolean = when (this) {
        EXPENSE -> type == TransactionType.EXPENSE
        INCOME -> type == TransactionType.INCOME
        TRANSFER -> type == TransactionType.TRANSFER
        LOANS -> type == TransactionType.LOAN_GIVEN || type == TransactionType.LOAN_TAKEN
    }
}

/** Active filters for the transaction list. Null means "any". */
data class TransactionFilters(
    val categoryId: String? = null,
    val subCategoryId: String? = null,
    val walletId: String? = null,
    val type: TypeFilter? = null
) {
    val activeCount: Int
        get() = listOfNotNull(categoryId, subCategoryId, walletId, type).size.let {
            // A subcategory only exists inside a category, so count the pair once.
            if (categoryId != null && subCategoryId != null) it - 1 else it
        }

    fun matches(tx: Transaction): Boolean =
        (categoryId == null || tx.categoryId == categoryId) &&
            (subCategoryId == null || tx.subCategoryId == subCategoryId) &&
            (walletId == null || tx.walletId == walletId) &&
            (type == null || type.matches(tx.type))
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransactionFilterSheet(
    filters: TransactionFilters,
    monthlyData: MonthlyData,
    onFiltersChange: (TransactionFilters) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Filters", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onFiltersChange(TransactionFilters()) }, enabled = filters.activeCount > 0) {
                    Text("Clear all")
                }
            }

            Text("Type", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TypeFilter.values().forEach { t ->
                    FilterChip(
                        selected = filters.type == t,
                        onClick = { onFiltersChange(filters.copy(type = if (filters.type == t) null else t)) },
                        label = { Text(t.label) }
                    )
                }
            }

            Text("Wallet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                monthlyData.wallets.forEach { w ->
                    FilterChip(
                        selected = filters.walletId == w.id,
                        onClick = { onFiltersChange(filters.copy(walletId = if (filters.walletId == w.id) null else w.id)) },
                        label = { Text(w.name) }
                    )
                }
            }

            Text("Category", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                monthlyData.categories.forEach { c ->
                    FilterChip(
                        selected = filters.categoryId == c.id,
                        onClick = {
                            onFiltersChange(
                                if (filters.categoryId == c.id) filters.copy(categoryId = null, subCategoryId = null)
                                else filters.copy(categoryId = c.id, subCategoryId = null)
                            )
                        },
                        label = { Text(c.name) }
                    )
                }
            }

            if (filters.categoryId != null) {
                val subs = monthlyData.subcategories.filter { it.categoryId == filters.categoryId }
                if (subs.isNotEmpty()) {
                    Text("Subcategory", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(subs) { sub ->
                            FilterChip(
                                selected = filters.subCategoryId == sub.id,
                                onClick = {
                                    onFiltersChange(filters.copy(subCategoryId = if (filters.subCategoryId == sub.id) null else sub.id))
                                },
                                label = { Text(sub.name) }
                            )
                        }
                    }
                }
            }

            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}
