package com.example.myapplication.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.ui.components.ConfirmDeleteDialog
import com.example.myapplication.ui.components.rememberBackupExporter
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.ui.viewmodel.SavingsViewModel

/**
 * Shown while rows of the old savings model still exist. Savings were redesigned around "pots"
 * inside savings wallets; the old goals/subcategories/allocations are discarded ("start fresh")
 * only after the user had the chance to export a backup.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsRedesignIntro(
    savingsViewModel: SavingsViewModel,
    backupViewModel: BackupViewModel,
    onOpenDrawer: () -> Unit
) {
    val settings = LocalAppSettings.current
    var backedUp by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val exportBackup = rememberBackupExporter(backupViewModel, settings.currencyCode) { ok -> if (ok) backedUp = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Savings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Menu") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Savings were redesigned", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Money you save now lives in savings wallets and is divided into pots: goal pots with a target and " +
                    "open pots that simply grow. A pot's amount comes from dated entries, so you always see where it came from, " +
                    "and the app warns you when you spend money that is reserved.",
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                "The old goals, savings subcategories, allocations and monthly targets can't be converted, so they will be removed. " +
                    "Your wallets and transactions stay untouched; past expenses in the \"Savings\" category remain as normal expenses.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = exportBackup, modifier = Modifier.fillMaxWidth()) {
                Text(if (backedUp) "Backup saved - export again" else "1. Export a backup first (recommended)")
            }
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) {
                Text("2. Start fresh with pots")
            }
        }
    }

    if (confirmReset) {
        ConfirmDeleteDialog(
            title = "Remove the old savings data?",
            message = if (backedUp) "Old goals, subcategories, allocations and monthly targets will be deleted. This cannot be undone."
            else "You have not exported a backup in this session. Old goals, subcategories, allocations and monthly targets will be deleted and this cannot be undone.",
            confirmLabel = "Start fresh",
            onConfirm = {
                confirmReset = false
                savingsViewModel.startFreshSavings()
            },
            onDismiss = { confirmReset = false }
        )
    }
}
