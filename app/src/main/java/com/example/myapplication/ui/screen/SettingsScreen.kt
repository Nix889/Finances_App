package com.example.myapplication.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.settings.KeypadAlignment
import com.example.myapplication.data.settings.KeypadSize
import com.example.myapplication.data.settings.RailSide
import com.example.myapplication.ui.components.NumericKeypad
import com.example.myapplication.ui.viewmodel.SettingsViewModel

/** One scrolling settings screen, grouped into sections. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenDrawer: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()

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
        }
    }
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
