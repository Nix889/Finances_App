package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.LocalPrivacyMode
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.label
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.transactionDisplayLabel
import com.example.myapplication.ui.viewmodel.PeriodTransactionsViewModel
import java.time.Instant
import java.time.ZoneId

/**
 * The transactions behind a number on the Statistics screen: any period, narrowed by category,
 * subcategory, type or wallet, newest first and grouped by day. Tapping a row opens the usual editor.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PeriodTransactionsScreen(
    period: Period,
    filter: PeriodFilter,
    viewModel: PeriodTransactionsViewModel,
    onNavigateBack: () -> Unit,
    onEditTransaction: (String) -> Unit
) {
    val data by viewModel.monthlyData.collectAsStateWithLifecycle()
    val transactions by remember(period, filter) { viewModel.transactions(period, filter) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val privacy = LocalPrivacyMode.current
    val zone = ZoneId.systemDefault()
    val grouped = remember(transactions) {
        transactions.groupBy { Instant.ofEpochMilli(it.dateTimestamp).atZone(zone).toLocalDate() }
    }

    val filterText = listOfNotNull(
        filter.categoryId?.let { id -> data.categories.find { it.id == id }?.name ?: "Uncategorized" },
        filter.subCategoryId?.let { id -> data.subcategories.find { it.id == id }?.name },
        if (filter.withoutSubcategory) "General" else null,
        filter.type?.lowercase()?.replaceFirstChar { it.uppercase() },
        filter.walletId?.let { id -> data.wallets.find { it.id == id }?.name }
    ).joinToString(" · ")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(period.label(), fontWeight = FontWeight.Bold)
                        if (filterText.isNotEmpty()) Text(filterText, style = MaterialTheme.typography.labelMedium)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (transactions.isEmpty()) {
                item { EmptyState("No transactions match.") }
            }
            grouped.forEach { (day, dayTransactions) ->
                stickyHeader(key = "day-$day") { DayHeader(day, dayTransactions, privacy) }
                items(dayTransactions, key = { it.id }) { transaction ->
                    TransactionCard(
                        transaction = transaction,
                        categoryName = transactionDisplayLabel(transaction, data.categories, data.wallets, data.subcategories),
                        walletName = data.wallets.find { it.id == transaction.walletId }?.name ?: "Unknown",
                        categories = data.categories,
                        onClick = { onEditTransaction(transaction.id) }
                    )
                }
            }
        }
    }
}
