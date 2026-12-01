package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.stats.Period
import com.example.myapplication.data.stats.PeriodFilter
import com.example.myapplication.data.stats.PeriodPreset
import com.example.myapplication.data.stats.label
import com.example.myapplication.ui.viewmodel.StatisticsTab
import com.example.myapplication.ui.viewmodel.StatisticsUiState
import com.example.myapplication.ui.viewmodel.StatisticsViewModel
import java.time.YearMonth

/**
 * Analysis-only statistics: period chips and a stepper on top, four tabs below. Everything shown comes
 * from one [com.example.myapplication.data.stats.StatisticsReport]; budgets are edited in Categories.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    viewModel: StatisticsViewModel,
    /** Tab to show first, when another screen sends the user to a specific one. */
    initialTab: StatisticsTab? = null,
    onOpenDrawer: () -> Unit = {},
    onNavigateToCategories: () -> Unit = {},
    onOpenPeriodTransactions: (Period, PeriodFilter) -> Unit = { _, _ -> }
) {
    val preset by viewModel.preset.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val monthlyData by viewModel.monthlyData.collectAsStateWithLifecycle()
    val anchorMonth by viewModel.currentMonthYear.collectAsStateWithLifecycle()
    val trendCategory by viewModel.trendCategory.collectAsStateWithLifecycle()

    LaunchedEffect(initialTab) { initialTab?.let(viewModel::selectTab) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Menu") }
                }
            )
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp)
            ) {
                items(PeriodPreset.entries.toList()) { option ->
                    FilterChip(
                        selected = option == preset,
                        onClick = { viewModel.selectPreset(option) },
                        label = { Text(option.label) }
                    )
                }
            }

            PeriodStepper(
                label = period.label(),
                onPrevious = { viewModel.step(-1) },
                onNext = { viewModel.step(1) },
                showToday = anchorMonth != YearMonth.now().toString(),
                onToday = viewModel::backToThisMonth
            )

            PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 8.dp) {
                StatisticsTab.entries.forEach { t ->
                    Tab(selected = t == tab, onClick = { viewModel.selectTab(t) }, text = { Text(t.label) })
                }
            }

            when (val s = state) {
                StatisticsUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is StatisticsUiState.Ready -> when (tab) {
                    StatisticsTab.OVERVIEW -> OverviewTab(
                        report = s.report,
                        walletNames = monthlyData.wallets.associate { it.id to it.name },
                        onOpenPeriodTransactions = onOpenPeriodTransactions
                    )
                    StatisticsTab.SPENDING -> SpendingTab(
                        report = s.report,
                        onOpenPeriodTransactions = onOpenPeriodTransactions
                    )
                    StatisticsTab.COMPARE -> CompareTab(
                        report = s.report,
                        onOpenPeriodTransactions = onOpenPeriodTransactions
                    )
                    StatisticsTab.BUDGETS -> BudgetsTab(
                        report = s.report,
                        onOpenPeriodTransactions = onOpenPeriodTransactions,
                        onNavigateToCategories = onNavigateToCategories
                    )
                    StatisticsTab.TRENDS -> TrendsTab(
                        report = s.report,
                        expenseCategories = monthlyData.categories.filter { it.type == TransactionType.EXPENSE },
                        selectedCategory = trendCategory,
                        onSelectCategory = viewModel::selectTrendCategory
                    )
                }
            }
        }
    }
}

@Composable
private fun PeriodStepper(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    showToday: Boolean,
    onToday: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onPrevious) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous") }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (showToday) TextButton(onClick = onToday) { Text("Back to this month") }
        }
        IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next") }
    }
}
