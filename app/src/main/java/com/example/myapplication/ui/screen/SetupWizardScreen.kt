package com.example.myapplication.ui.screen

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.util.colorFromHex
import com.example.myapplication.util.parseAmountOrNull
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.ui.viewmodel.WalletsViewModel
import com.example.myapplication.util.CategoryIcons

private const val TOTAL_STEPS = 2

@Composable
fun SetupWizardScreen(
    viewModel: WalletsViewModel,
    onSetupComplete: () -> Unit
) {
    // Note: currentStep survives process death; initialWallets/selectedCategories don't
    // (Wallet/Category aren't Saveable types) - acceptable for this short, one-time,
    // two-step flow, unlike the much more frequently used TransactionEntryScreen.
    var currentStep by rememberSaveable { mutableStateOf(1) }
    var isFinishing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    val initialWallets = remember { mutableStateListOf<Pair<Wallet, Double>>() }
    val selectedCategories = remember { mutableStateListOf<Category>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Step Indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(TOTAL_STEPS) { index ->
                val step = index + 1
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            if (currentStep >= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = step.toString(),
                        color = if (currentStep >= step) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                if (index < TOTAL_STEPS - 1) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.dp)
                            .background(if (currentStep > step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Box(modifier = Modifier.weight(1f)) {
            when (currentStep) {
                1 -> WalletsStep(wallets = initialWallets)
                2 -> CategoriesStep(selected = selectedCategories)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (currentStep > 1) {
                TextButton(onClick = { currentStep-- }) {
                    Text("Back")
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            Button(
                onClick = {
                    if (currentStep < TOTAL_STEPS) {
                        currentStep++
                    } else {
                        if (!isFinishing) {
                            isFinishing = true
                            prefs.edit().putBoolean("is_setup_complete", true).apply()

                            // Single atomic call - wallets, categories, and every wallet's
                            // starting balance are written together in one DB transaction,
                            // instead of two separate fire-and-forget writes that could race
                            // (the earlier "seed, then update each wallet's config"
                            // sequence could have a config write land before seeding
                            // finished, silently resetting the balance the user just typed).
                            viewModel.seedInitialData(
                                wallets = initialWallets.map { it.first },
                                categories = selectedCategories.toList(),
                                initialBalances = initialWallets.associate { it.first.id to it.second }
                            )

                            onSetupComplete()
                        }
                    }
                },
                enabled = when (currentStep) {
                    1 -> initialWallets.isNotEmpty()
                    2 -> selectedCategories.isNotEmpty() && !isFinishing
                    else -> true
                },
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isFinishing) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    Text(if (currentStep == TOTAL_STEPS) "Finish Setup" else "Next")
                }
            }
        }
    }
}

@Composable
fun WalletsStep(wallets: MutableList<Pair<Wallet, Double>>) {
    var name by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    val colors = listOf("#F44336", "#4CAF50", "#2196F3", "#FFEB3B", "#9C27B0", "#FF9800", "#00BCD4", "#E91E63")
    // Blank means 0; anything else must be a valid amount (a lone "." disables Add).
    val parsedBalance = if (balance.isBlank()) 0.0 else parseAmountOrNull(balance, allowNegative = true)

    Column(modifier = Modifier.fillMaxSize()) {
        Text("Initial Wallets", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text("Add at least one wallet (e.g., Bank Account, Cash).", color = MaterialTheme.colorScheme.onSurfaceVariant)
        
        Spacer(modifier = Modifier.height(16.dp))
        
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Wallet Name") }, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = balance,
            onValueChange = { input ->
                val sanitized = input.replace(',', '.')
                if (sanitized.isEmpty() || sanitized.all { char -> char.isDigit() || char == '.' }) {
                    if (sanitized.count { it == '.' } <= 1) {
                        balance = sanitized
                    }
                }
            },
            label = { Text("Balance") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
        )
        
        Spacer(modifier = Modifier.height(16.dp))
        
        Button(
            onClick = {
                if (name.isNotBlank()) {
                    val b = parsedBalance ?: 0.0
                    wallets.add(Wallet(name = name, colorHex = colors[wallets.size % colors.size], iconName = "AccountBalanceWallet") to b)
                    name = ""
                    balance = ""
                }
            },
            enabled = parsedBalance != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text("Add Wallet")
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(wallets) { (wallet, balance) ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(wallet.name, fontWeight = FontWeight.Bold)
                        Text(com.example.myapplication.util.formatCurrency(balance))
                    }
                }
            }
        }
    }
}

@Composable
fun CategoriesStep(selected: MutableList<Category>) {
    val pool = listOf(
        Category(name = "Food", iconName = "Restaurant", colorHex = "#F44336", type = TransactionType.EXPENSE),
        Category(name = "Salary", iconName = "Payments", colorHex = "#4CAF50", type = TransactionType.INCOME),
        Category(name = "Rent", iconName = "Home", colorHex = "#2196F3", type = TransactionType.EXPENSE),
        Category(name = "Transport", iconName = "DirectionsBus", colorHex = "#FFEB3B", type = TransactionType.EXPENSE),
        Category(name = "Shopping", iconName = "ShoppingBag", colorHex = "#E91E63", type = TransactionType.EXPENSE),
        Category(name = "Entertainment", iconName = "Movie", colorHex = "#9C27B0", type = TransactionType.EXPENSE),
        Category(name = "Health", iconName = "MedicalServices", colorHex = "#00BCD4", type = TransactionType.EXPENSE),
        Category(name = "Gift", iconName = "Redeem", colorHex = "#FF9800", type = TransactionType.INCOME)
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Text("Categories", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text("Choose the categories you want to track.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        
        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pool) { category ->
                val isSelected = selected.any { it.name == category.name }
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (isSelected) selected.removeIf { it.name == category.name } else selected.add(category)
                    },
                    colors = if (isSelected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()
                ) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(Modifier.size(32.dp), shape = CircleShape, color = colorFromHex(category.colorHex)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    CategoryIcons.getIconByName(category.iconName),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(category.name, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))
                        if (isSelected) Icon(Icons.Default.Check, contentDescription = null)
                    }
                }
            }
        }
    }
}


