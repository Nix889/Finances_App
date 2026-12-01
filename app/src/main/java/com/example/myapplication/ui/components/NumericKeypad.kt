package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.settings.LocalAppSettings
import com.example.myapplication.util.AmountInput

@Composable
fun NumericKeypad(
    onValueChange: (String) -> Unit,
    currentValue: String,
    modifier: Modifier = Modifier,
    /** When set, an "=" key is shown that collapses the expression into its result. */
    onEquals: (() -> Unit)? = null,
    /** When set, a wide "Save & new" key is shown under the digits. */
    onSaveAndNew: (() -> Unit)? = null,
    saveAndNewEnabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    val settings = LocalAppSettings.current
    val keyHeight = settings.keypadSize.keyHeightDp.dp
    val keyFont = settings.keypadSize.fontSp.sp
    fun tick() {
        if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun append(char: String) {
        // Keys that would make the expression invalid do nothing.
        val next = AmountInput.append(currentValue, char.single()) ?: return
        tick()
        onValueChange(next)
    }

    fun backspace() {
        tick()
        if (currentValue.isNotEmpty()) {
            onValueChange(currentValue.dropLast(1))
        }
    }

    fun clear() {
        tick()
        onValueChange("")
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val buttonModifier = Modifier.weight(1f).height(keyHeight)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(fontSize = keyFont, text = "7", onClick = { append("7") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "8", onClick = { append("8") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "9", onClick = { append("9") }, modifier = buttonModifier)
            KeypadButton(
                fontSize = keyFont,
                text = "+",
                onClick = { append("+") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(fontSize = keyFont, text = "4", onClick = { append("4") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "5", onClick = { append("5") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "6", onClick = { append("6") }, modifier = buttonModifier)
            KeypadButton(
                fontSize = keyFont,
                text = "-",
                onClick = { append("-") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(fontSize = keyFont, text = "1", onClick = { append("1") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "2", onClick = { append("2") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = "3", onClick = { append("3") }, modifier = buttonModifier)
            KeypadButton(
                fontSize = keyFont,
                text = "×",
                onClick = { append("*") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(
                fontSize = keyFont,
                text = "C",
                onClick = { clear() },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
            KeypadButton(fontSize = keyFont, text = "0", onClick = { append("0") }, modifier = buttonModifier)
            KeypadButton(fontSize = keyFont, text = ".", onClick = { append(".") }, modifier = buttonModifier)
            
            Surface(
                onClick = { backspace() },
                modifier = buttonModifier,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(20.dp))
                }
            }
        }

        if (onEquals != null || onSaveAndNew != null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onEquals != null) {
                    KeypadButton(
                        fontSize = keyFont,
                        text = "=",
                        onClick = { tick(); onEquals() },
                        modifier = buttonModifier,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (onSaveAndNew != null) {
                    Button(
                        onClick = { tick(); onSaveAndNew() },
                        enabled = saveAndNewEnabled,
                        modifier = Modifier.weight(3f).height(keyHeight),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save & new", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Spacer(Modifier.weight(3f))
                }
            }
        }
    }
}

@Composable
fun KeypadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 20.sp,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        tonalElevation = 2.dp,
        shadowElevation = 1.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, fontSize = fontSize, fontWeight = FontWeight.Bold)
        }
    }
}
