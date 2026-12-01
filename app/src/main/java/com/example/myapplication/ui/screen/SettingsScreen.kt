package com.example.myapplication.ui.screen

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.myapplication.data.settings.AUTO_LOCK_CHOICES_MINUTES
import com.example.myapplication.data.settings.PRIVACY_SMALL_AMOUNT_CHOICES
import com.example.myapplication.data.settings.KeypadAlignment
import com.example.myapplication.data.settings.KeypadSize
import com.example.myapplication.data.settings.RailSide
import com.example.myapplication.data.settings.ThemeMode
import com.example.myapplication.ui.components.NumericKeypad
import com.example.myapplication.ui.viewmodel.BackupViewModel
import com.example.myapplication.ui.viewmodel.SettingsViewModel
import com.example.myapplication.util.isBiometricUnlockAvailable
import com.example.myapplication.util.screenLockGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale

/** One scrolling settings screen, grouped into sections. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    backupViewModel: BackupViewModel,
    lockEnabled: Boolean,
    onSecurityAction: (SecurityAction) -> Unit,
    onOpenDrawer: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentMonth by backupViewModel.currentMonthYear.collectAsStateWithLifecycle()

    var showCurrencyPicker by remember { mutableStateOf(false) }
    var showCsvScope by remember { mutableStateOf(false) }
    var csvScopeAllMonths by remember { mutableStateOf(false) }
    var pendingRestoreText by remember { mutableStateOf<String?>(null) }
    var showPasteDialog by remember { mutableStateOf(false) }

    // ---- file pickers (system document UI; no storage permission needed) -------------------
    val exportBackup = com.example.myapplication.ui.components.rememberBackupExporter(backupViewModel, settings.currencyCode)
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        // Detached from the screen: the app may lock while the picker is open, which removes this screen.
        if (uri != null) backupViewModel.runDetached {
            val ok = runCatching {
                val csv = backupViewModel.createCsv(if (csvScopeAllMonths) null else currentMonth, settings.currencyCode)
                withContext(Dispatchers.IO) {
                    context.applicationContext.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(csv.toByteArray()) }
                }
            }.isSuccess
            backupViewModel.postMessage(if (ok) "CSV exported." else "Could not export the CSV.")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = runCatching {
                withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
            }.getOrNull()
            if (text == null) backupViewModel.postMessage("Could not read that file.") else pendingRestoreText = text
        }
    }

    val biometricHardware = remember {
        (context as? FragmentActivity)?.let { isBiometricUnlockAvailable(it) } ?: false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Default.Menu, contentDescription = "Menu") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---------------------------------------------------------------- Transaction entry
            SettingsSection("Transaction entry") {
                Text("Keypad size", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    KeypadSize.values().forEachIndexed { index, size ->
                        SegmentedButton(
                            selected = settings.keypadSize == size,
                            onClick = { viewModel.update { it.copy(keypadSize = size) } },
                            shape = SegmentedButtonDefaults.itemShape(index, KeypadSize.values().size)
                        ) { Text(size.label) }
                    }
                }

                // Live preview: uses the current settings, so size and haptics changes show immediately.
                var previewValue by remember { mutableStateOf("12.5") }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Preview: $previewValue", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        NumericKeypad(currentValue = previewValue, onValueChange = { previewValue = it })
                    }
                }

                Text("Keypad position (portrait)", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    KeypadAlignment.values().forEachIndexed { index, alignment ->
                        SegmentedButton(
                            selected = settings.keypadAlignment == alignment,
                            onClick = { viewModel.update { it.copy(keypadAlignment = alignment) } },
                            shape = SegmentedButtonDefaults.itemShape(index, KeypadAlignment.values().size)
                        ) { Text(alignment.label) }
                    }
                }

                Text("Amount & Confirm side (landscape / tablet)", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    RailSide.values().forEachIndexed { index, side ->
                        SegmentedButton(
                            selected = settings.railSide == side,
                            onClick = { viewModel.update { it.copy(railSide = side) } },
                            shape = SegmentedButtonDefaults.itemShape(index, RailSide.values().size)
                        ) { Text(side.label) }
                    }
                }

                SettingsSwitchRow(
                    title = "Haptic feedback",
                    subtitle = "Vibrate lightly on each keypad press",
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { checked -> viewModel.update { it.copy(hapticsEnabled = checked) } }
                )
            }

            // ------------------------------------------------------------- Security & privacy
            SettingsSection("Security & privacy") {
                SettingsSwitchRow(
                    title = "App lock",
                    subtitle = "Ask for a pattern to open the app",
                    checked = lockEnabled,
                    onCheckedChange = { checked ->
                        onSecurityAction(if (checked) SecurityAction.ENABLE_LOCK else SecurityAction.DISABLE_LOCK)
                    }
                )
                if (lockEnabled) {
                    Text("Lock the app after being in the background for", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AUTO_LOCK_CHOICES_MINUTES.forEach { minutes ->
                            FilterChip(
                                selected = settings.autoLockMinutes == minutes,
                                onClick = { viewModel.update { it.copy(autoLockMinutes = minutes) } },
                                label = { Text(if (minutes == 0) "Immediately" else "$minutes min") }
                            )
                        }
                    }
                    SettingsSwitchRow(
                        title = "Biometric unlock",
                        subtitle = if (biometricHardware) {
                            "Use fingerprint or face; the pattern is still asked every 3 days"
                        } else "Not available on this device",
                        checked = settings.biometricEnabled && biometricHardware,
                        onCheckedChange = { checked -> viewModel.update { it.copy(biometricEnabled = checked) } },
                        enabled = biometricHardware
                    )
                }
                SettingsSwitchRow(
                    title = "Start in Privacy mode",
                    subtitle = "Hides balances, income, loans and bigger expenses each time the app opens; budgets and small expenses stay visible (toggle anytime from the menu)",
                    checked = settings.privacyOnLaunch,
                    onCheckedChange = { checked -> viewModel.update { it.copy(privacyOnLaunch = checked) } }
                )
                Text("In Privacy mode, still show expenses up to", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIVACY_SMALL_AMOUNT_CHOICES.forEach { limit ->
                        FilterChip(
                            selected = settings.privacySmallAmount == limit,
                            onClick = { viewModel.update { it.copy(privacySmallAmount = limit) } },
                            label = { Text(if (limit == 0.0) "None" else com.example.myapplication.util.formatCurrency(limit)) }
                        )
                    }
                }
                if (lockEnabled) {
                    OutlinedButton(
                        onClick = { onSecurityAction(SecurityAction.CHANGE_PATTERN) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Change pattern") }
                    OutlinedButton(
                        onClick = { onSecurityAction(SecurityAction.CHANGE_PASSWORD) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Change recovery password") }
                }
            }

            // -------------------------------------------------------- Appearance & format
            SettingsSection("Appearance & format") {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.values().forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.update { it.copy(themeMode = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.values().size)
                        ) { Text(mode.label) }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingsSwitchRow(
                        title = "Dynamic colour",
                        subtitle = "Use your wallpaper's colours",
                        checked = settings.dynamicColor,
                        onCheckedChange = { checked -> viewModel.update { it.copy(dynamicColor = checked) } }
                    )
                }
                Text("Currency", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(onClick = { showCurrencyPicker = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(currencyLabel(settings.currencyCode))
                }
                Text(
                    "Only changes how amounts are displayed; stored values are not converted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // --------------------------------------------------------------------- Backups
            BackupSection(backupViewModel, onRestore = { pendingRestoreText = it })

            // ------------------------------------------------------------------------ Data
            SettingsSection("Data") {
                Text(
                    "Exported files contain all your data and are not encrypted - store them somewhere safe.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = exportBackup,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export backup (JSON)") }
                OutlinedButton(onClick = { showCsvScope = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Export transactions (CSV)")
                }
                OutlinedButton(
                    onClick = {
                        screenLockGuard.armForSystemPicker()
                        importLauncher.launch(arrayOf("*/*"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Import / restore from file")
                }
                TextButton(onClick = { showPasteDialog = true }) { Text("Advanced: paste raw JSON") }
                TextButton(onClick = { onSecurityAction(SecurityAction.ERASE_DATA) }) {
                    Text("Erase all data", color = MaterialTheme.colorScheme.error)
                }
            }

            // ----------------------------------------------------------------------- About
            SettingsSection("About") {
                val info = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
                val debuggable = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
                Text("Version ${info.versionName} (${if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode})")
                Text(
                    if (debuggable) "Debug build (slower than a release build)" else "Release build",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // ---- dialogs -----------------------------------------------------------------------------
    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            selected = settings.currencyCode,
            onSelect = { code ->
                viewModel.update { it.copy(currencyCode = code) }
                showCurrencyPicker = false
            },
            onDismiss = { showCurrencyPicker = false }
        )
    }

    if (showCsvScope) {
        AlertDialog(
            onDismissRequest = { showCsvScope = false },
            title = { Text("Export transactions") },
            text = { Text("Which transactions should the CSV contain?") },
            confirmButton = {
                TextButton(onClick = {
                    showCsvScope = false
                    csvScopeAllMonths = true
                    screenLockGuard.armForSystemPicker()
                    csvLauncher.launch("transactions-all.csv")
                }) { Text("All months") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCsvScope = false
                    csvScopeAllMonths = false
                    screenLockGuard.armForSystemPicker()
                    csvLauncher.launch("transactions-$currentMonth.csv")
                }) { Text("This month ($currentMonth)") }
            }
        )
    }

    pendingRestoreText?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingRestoreText = null },
            title = { Text("Restore this backup?") },
            text = { Text("This REPLACES all current data with the backup's. A copy of your current data is saved in the app's storage first.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestoreText = null
                    backupViewModel.runDetached { backupViewModel.postMessage(backupViewModel.restoreFromText(text)) }
                }) { Text("Restore", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingRestoreText = null }) { Text("Cancel") } }
        )
    }

    if (showPasteDialog) {
        var pasted by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("Paste raw JSON") },
            text = {
                Column {
                    Text("Paste a backup:")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val text = pasted
                    showPasteDialog = false
                    pendingRestoreText = text
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showPasteDialog = false }) { Text("Cancel") } }
        )
    }
}

private fun currencyLabel(code: String): String {
    val currency = runCatching { Currency.getInstance(code) }.getOrNull() ?: return code
    return "$code - ${currency.getDisplayName(Locale.getDefault())} (${currency.getSymbol(Locale.getDefault())})"
}

/** Searchable list of every currency the device knows about. */
@Composable
private fun CurrencyPickerDialog(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val all = remember {
        Currency.getAvailableCurrencies().sortedBy { it.currencyCode }
            .map { it.currencyCode to currencyLabel(it.currencyCode) }
    }
    val filtered = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter { it.second.contains(q, ignoreCase = true) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Currency") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search (e.g. EUR, peso)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(320.dp)) {
                    items(filtered, key = { it.first }) { (code, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(code) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = code == selected, onClick = { onSelect(code) })
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
