package com.example.myapplication.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.sqrt

@Composable
fun PatternLockScreen(
    correctPattern: String?, // String of digits e.g. "01258"
    onPatternSet: (String) -> Unit,
    onUnlocked: () -> Unit
) {
    var currentPattern by remember { mutableStateOf(listOf<Int>()) }
    var touchPosition by remember { mutableStateOf<Offset?>(null) }
    var message by remember { mutableStateOf(if (correctPattern == null) "Set your 9-dot pattern" else "Enter pattern to unlock") }
    var isError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        
        Spacer(modifier = Modifier.height(48.dp))

        Box(
            modifier = Modifier
                .size(300.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isError = false
                            currentPattern = listOf()
                            val dot = getDotAt(offset, size.width.toFloat())
                            if (dot != -1) currentPattern = listOf(dot)
                            touchPosition = offset
                        },
                        onDrag = { change, _ ->
                            touchPosition = change.position
                            val dot = getDotAt(change.position, size.width.toFloat())
                            if (dot != -1 && dot !in currentPattern) {
                                currentPattern = currentPattern + dot
                            }
                        },
                        onDragEnd = {
                            touchPosition = null
                            val patternString = currentPattern.joinToString("")
                            if (correctPattern == null) {
                                if (currentPattern.size < 4) {
                                    message = "Connect at least 4 dots"
                                    isError = true
                                } else {
                                    onPatternSet(patternString)
                                    onUnlocked()
                                }
                            } else {
                                if (patternString == correctPattern) {
                                    onUnlocked()
                                } else {
                                    message = "Wrong pattern, try again"
                                    isError = true
                                    currentPattern = listOf()
                                }
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dotRadius = 12.dp.toPx()
                val spacing = size.width / 3
                val margin = spacing / 2

                // Draw background dots
                for (i in 0..2) {
                    for (j in 0..2) {
                        drawCircle(
                            color = Color.Gray.copy(alpha = 0.3f),
                            radius = dotRadius,
                            center = Offset(margin + i * spacing, margin + j * spacing)
                        )
                    }
                }

                // Draw lines and active dots only if setting pattern (for security during unlock)
                val shouldShowPath = correctPattern == null
                val color = if (isError) Color.Red else Color(0xFF2196F3)

                if (shouldShowPath && currentPattern.isNotEmpty()) {
                    for (i in 0 until currentPattern.size - 1) {
                        val startDot = currentPattern[i]
                        val endDot = currentPattern[i + 1]
                        drawLine(
                            color = color,
                            start = getDotCenter(startDot, spacing, margin),
                            end = getDotCenter(endDot, spacing, margin),
                            strokeWidth = 8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    touchPosition?.let {
                        drawLine(
                            color = color,
                            start = getDotCenter(currentPattern.last(), spacing, margin),
                            end = it,
                            strokeWidth = 8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // Draw active dots (feedback)
                // We only show them during unlock if there's an error
                if (shouldShowPath || isError) {
                    currentPattern.forEach { dot ->
                        drawCircle(
                            color = color,
                            radius = dotRadius * 1.5f,
                            center = getDotCenter(dot, spacing, margin)
                        )
                    }
                }
            }
        }
        
        if (correctPattern == null) {
            Spacer(modifier = Modifier.height(24.dp))
            Text("Minimum 4 dots", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun getDotCenter(index: Int, spacing: Float, margin: Float): Offset {
    val i = index % 3
    val j = index / 3
    return Offset(margin + i * spacing, margin + j * spacing)
}

private fun getDotAt(offset: Offset, canvasSize: Float): Int {
    val spacing = canvasSize / 3
    val margin = spacing / 2
    val threshold = spacing / 3

    for (index in 0..8) {
        val center = getDotCenter(index, spacing, margin)
        val distance = sqrt((offset.x - center.x).pow(2) + (offset.y - center.y).pow(2))
        if (distance < threshold) return index
    }
    return -1
}
