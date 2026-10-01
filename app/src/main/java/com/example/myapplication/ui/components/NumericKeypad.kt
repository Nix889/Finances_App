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
import androidx.compose.ui.unit.sp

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
    fun tick() = haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    fun append(char: String) {
        tick()
        onValueChange(currentValue + char)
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
        val buttonModifier = Modifier.weight(1f).height(46.dp)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(text = "7", onClick = { append("7") }, modifier = buttonModifier)
            KeypadButton(text = "8", onClick = { append("8") }, modifier = buttonModifier)
            KeypadButton(text = "9", onClick = { append("9") }, modifier = buttonModifier)
            KeypadButton(
                text = "+",
                onClick = { append("+") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(text = "4", onClick = { append("4") }, modifier = buttonModifier)
            KeypadButton(text = "5", onClick = { append("5") }, modifier = buttonModifier)
            KeypadButton(text = "6", onClick = { append("6") }, modifier = buttonModifier)
            KeypadButton(
                text = "-",
                onClick = { append("-") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(text = "1", onClick = { append("1") }, modifier = buttonModifier)
            KeypadButton(text = "2", onClick = { append("2") }, modifier = buttonModifier)
            KeypadButton(text = "3", onClick = { append("3") }, modifier = buttonModifier)
            KeypadButton(
                text = "×",
                onClick = { append("*") },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeypadButton(
                text = "C",
                onClick = { clear() },
                modifier = buttonModifier,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
            KeypadButton(text = "0", onClick = { append("0") }, modifier = buttonModifier)
            KeypadButton(text = ".", onClick = { append(".") }, modifier = buttonModifier)
            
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
                        modifier = Modifier.weight(3f).height(46.dp),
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
            Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}
