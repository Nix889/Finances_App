package com.example.myapplication.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.MonthlyData
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.ui.viewmodel.FinanceViewModel
import com.example.myapplication.ui.components.EmptyState
import com.example.myapplication.ui.components.HeroCardCornerRadius
import com.example.myapplication.ui.components.IconCornerRadius
import com.example.myapplication.ui.components.SectionHeader
import com.example.myapplication.ui.components.StandardTransactionAmount
import java.util.Locale

import androidx.compose.material.icons.filled.Menu
import com.example.myapplication.LocalPrivacyMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: FinanceViewModel,
    onNavigateToWallets: () -> Unit,
    onNavigateToTransaction: () -> Unit,
    onNavigateToStatistics: () -> Unit,
    onOpenDrawer: () -> Unit
) {
    val monthlyData by viewModel.monthlyData.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Finance Dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, contentDescription = "Open Menu")
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToStatistics) {
                        Icon(Icons.Default.History, contentDescription = "Statistics")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToTransaction,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Transaction")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                TotalBalanceCard(monthlyData)
            }

            item {
                SectionHeader(
                    title = "My Wallets",
                    action = {
                        TextButton(onClick = onNavigateToWallets) {
                            Text("Manage")
                        }
                    }
                )
            }

            item {
                WalletRow(monthlyData)
            }

            item {
                SectionHeader(title = "Recent Transactions")
            }

            if (monthlyData.transactions.isEmpty()) {
                item {
                    EmptyState("No transactions yet")
                }
            } else {
                items(monthlyData.transactions.reversed().take(10)) { transaction ->
                    val category = monthlyData.categories.find { it.id == transaction.categoryId }
                    val wallet = monthlyData.wallets.find { it.id == transaction.walletId }
                    TransactionItem(transaction, category?.name ?: "Unknown", wallet?.name ?: "Unknown")
                }
            }
            
            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
}

@Composable
fun TotalBalanceCard(monthlyData: MonthlyData) {
    val totalBalance = monthlyData.wallets.sumOf { monthlyData.getWalletBalance(it.id) }
    val isPrivacyMode = LocalPrivacyMode.current
    
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp),
        shape = RoundedCornerShape(HeroCardCornerRadius),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Total Balance",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
            )
            Text(
                if (isPrivacyMode) "$ ••••" else "$${String.format(Locale.US, "%.2f", totalBalance)}",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

@Composable
fun WalletRow(monthlyData: MonthlyData) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (monthlyData.wallets.isEmpty()) {
            EmptyState("No wallets created", Modifier.weight(1f))
        } else {
            monthlyData.wallets.take(3).forEach { wallet ->
                WalletSmallCard(wallet, monthlyData.getWalletBalance(wallet.id), Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun WalletSmallCard(wallet: Wallet, balance: Double, modifier: Modifier = Modifier) {
    val isPrivacyMode = LocalPrivacyMode.current
    
    Card(
        modifier = modifier.height(100.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(android.graphics.Color.parseColor(wallet.colorHex)).copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                tint = Color(android.graphics.Color.parseColor(wallet.colorHex))
            )
            Column {
                Text(
                    wallet.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )
                Text(
                    if (isPrivacyMode) "$ •••" else "$${String.format(Locale.US, "%.0f", balance)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun TransactionItem(transaction: Transaction, categoryName: String, walletName: String) {
    val isPrivacyMode = LocalPrivacyMode.current
    
    ListItem(
        headlineContent = {
            Text(
                if (transaction.type == TransactionType.TRANSFER) "Transfer" else categoryName,
                fontWeight = FontWeight.SemiBold
            )
        },
        supportingContent = { Text("$walletName • ${transaction.note}") },
        trailingContent = {
            if (isPrivacyMode) {
                Text("••••", fontWeight = FontWeight.Bold)
            } else {
                StandardTransactionAmount(transaction)
            }
        },
        leadingContent = {
            Surface(
                shape = RoundedCornerShape(IconCornerRadius),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.History, contentDescription = null)
                }
            }
        }
    )
}

