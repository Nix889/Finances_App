package com.example.myapplication.ui.screen

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.ui.viewmodel.FinanceViewModel

@Composable
fun SetupWizardScreen(
    viewModel: FinanceViewModel,
    onSetupComplete: () -> Unit
) {
    var currentStep by remember { mutableStateOf(1) }
    var isFinishing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    var storageUri by remember { mutableStateOf(prefs.getString("storage_uri", null)) }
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
            repeat(3) { index ->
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
                if (index < 2) {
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
                1 -> StorageStep(uri = storageUri, onUriSelected = { storageUri = it })
                2 -> WalletsStep(wallets = initialWallets)
                3 -> CategoriesStep(selected = selectedCategories)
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
                    if (currentStep < 3) {
                        currentStep++
                    } else {
                        if (!isFinishing) {
                            isFinishing = true
                            // Finish Setup
                            prefs.edit()
                                .putString("storage_uri", storageUri)
                                .putBoolean("is_setup_complete", true)
                                .apply()
                            
                            // Seed data via VM in a single call to avoid multiple file creation race conditions
                            viewModel.seedInitialData(
                                wallets = initialWallets.map { it.first },
                                categories = selectedCategories.toList()
                            )
                            
                            // Initialize configs for the new wallets
                            initialWallets.forEach { (wallet, balance) ->
                                viewModel.updateWalletConfig(wallet.id, viewModel.currentMonthYear.value, balance)
                            }
                            
                            onSetupComplete()
                        }
                    }
                },
                enabled = when (currentStep) {
                    1 -> storageUri != null
                    2 -> initialWallets.isNotEmpty()
                    3 -> selectedCategories.isNotEmpty() && !isFinishing
                    else -> true
                },
                shape = RoundedCornerShape(16.dp)
            ) {
                if (isFinishing) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    Text(if (currentStep == 3) "Finish Setup" else "Next")
                }
            }
        }
    }
}

@Composable
fun StorageStep(uri: String?, onUriSelected: (String) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { selectedUri ->
        selectedUri?.let {
            context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            onUriSelected(it.toString())
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.fillMaxSize()) {
        Icon(Icons.Default.Storage, contentDescription = null, modifier = Modifier.size(80.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(24.dp))
        Text("Where should we store your data?", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        Text("Your financial data is saved as monthly JSON files. Select a folder to keep them portable and transparent.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(32.dp))
        
        Button(
            onClick = { launcher.launch(null) },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            colors = if (uri != null) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary) else ButtonDefaults.buttonColors()
        ) {
            Icon(Icons.Default.Folder, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (uri != null) "Folder Selected" else "Select Folder")
        }
    }
}

@Composable
fun WalletsStep(wallets: MutableList<Pair<Wallet, Double>>) {
    var name by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    val colors = listOf("#F44336", "#4CAF50", "#2196F3", "#FFEB3B", "#9C27B0", "#FF9800", "#00BCD4", "#E91E63")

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
                    val b = balance.toDoubleOrNull() ?: 0.0
                    wallets.add(Wallet(name = name, colorHex = colors[wallets.size % colors.size], iconName = "AccountBalanceWallet") to b)
                    name = ""
                    balance = ""
                }
            },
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
                        Text("$${balance}")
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
                        Surface(Modifier.size(32.dp), shape = CircleShape, color = Color(android.graphics.Color.parseColor(category.colorHex))) {}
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


