package com.example.myapplication.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.util.formatCurrency

@Composable
fun MonthlyBudgetConfirmationDialog(
    currentMonthYear: String,
    totalPreviousExpenseBudget: Double,
    totalPreviousSavingsTarget: Double,
    onConfirmAndCopy: () -> Unit,
    onCustomize: () -> Unit,
    onDismiss: () -> Unit
) {
    val totalPreviousGlobal = totalPreviousExpenseBudget + totalPreviousSavingsTarget

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                "Welcome to $currentMonthYear!",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Would you like to set up your budget for $currentMonthYear using your settings from last month?",
                    style = MaterialTheme.typography.bodyMedium
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Previous Month Baseline Summary",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Expense Budget:", style = MaterialTheme.typography.bodySmall)
                            Text(formatCurrency(totalPreviousExpenseBudget), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Savings Targets:", style = MaterialTheme.typography.bodySmall)
                            Text(formatCurrency(totalPreviousSavingsTarget), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Total Global Budget:", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(formatCurrency(totalPreviousGlobal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmAndCopy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Confirm & Copy Previous Month")
            }
        },
        dismissButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = onCustomize,
                    modifier = Modifier.weight(1f).padding(end = 4.dp)
                ) {
                    Text("Customize")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                ) {
                    Text("Skip")
                }
            }
        }
    )
}
