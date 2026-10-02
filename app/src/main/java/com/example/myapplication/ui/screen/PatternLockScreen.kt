package com.example.myapplication.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.myapplication.util.PatternSecurity
import kotlin.math.pow
import kotlin.math.sqrt

private const val MIN_DOTS = 4
private const val ATTEMPTS_BEFORE_LOCKOUT = 5

@Composable
fun PatternLockScreen(
    correctHash: String?,
    correctSalt: String?,
    onPatternSet: (hash: String, salt: String) -> Unit,
    onUnlocked: () -> Unit,
    failedAttempts: Int,
    isLockedOut: Boolean,
    lockoutSecondsRemaining: Int,
    onFailedAttempt: () -> Unit,
    onSuccessfulUnlock: () -> Unit,
    biometricAvailable: Boolean,
    onRequestBiometric: () -> Unit,
    onResetApp: () -> Unit,
    /** Replaces the default prompt ("Enter pattern to unlock" / "Set your 9-dot pattern"). */
    titleOverride: String? = null
) {
    val isSettingUpNewPattern = correctHash == null
    var currentPattern by remember { mutableStateOf(listOf<Int>()) }
    var touchPosition by remember { mutableStateOf<Offset?>(null) }
    var isError by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var canvasSizePx by remember { mutableStateOf(0f) }

    val message = when {
        isLockedOut -> "Too many attempts. Try again in ${lockoutSecondsRemaining}s"
        isError && !isSettingUpNewPattern -> "Wrong pattern, try again"
        titleOverride != null -> titleOverride
        isSettingUpNewPattern -> "Set your 9-dot pattern"
        else -> "Enter pattern to unlock"
    }

    fun submitPattern() {
        val patternString = currentPattern.joinToString("")
        if (isSettingUpNewPattern) {
            if (currentPattern.size < MIN_DOTS) {
                isError = true
            } else {
                val salt = PatternSecurity.generateSalt()
                val hash = PatternSecurity.hash(patternString, salt)
                onPatternSet(hash, salt)
                onUnlocked()
            }
        } else if (!isLockedOut) {
            val correct = correctHash != null && correctSalt != null &&
                PatternSecurity.verify(patternString, correctSalt, correctHash)
            if (correct) {
                onSuccessfulUnlock()
                onUnlocked()
            } else {
                isError = true
                onFailedAttempt()
            }
        }
        currentPattern = listOf()
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (isError || isLockedOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { contentDescription = message }
        )

        Spacer(modifier = Modifier.height(48.dp))

        Box(
            modifier = Modifier
                .size(300.dp)
                .onSizeChanged { canvasSizePx = it.width.toFloat() }
                .pointerInput(isLockedOut) {
                    if (isLockedOut) return@pointerInput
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
                            submitPattern()
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dotRadius = 12.dp.toPx()
                val spacing = size.width / 3
                val margin = spacing / 2

                for (i in 0..2) {
                    for (j in 0..2) {
                        drawCircle(
                            color = Color.Gray.copy(alpha = 0.3f),
                            radius = dotRadius,
                            center = Offset(margin + i * spacing, margin + j * spacing)
                        )
                    }
                }

                val color = if (isError) Color.Red else Color(0xFF2196F3)

                if (currentPattern.isNotEmpty()) {
                    for (i in 0 until currentPattern.size - 1) {
                        drawLine(
                            color = color,
                            start = getDotCenter(currentPattern[i], spacing, margin),
                            end = getDotCenter(currentPattern[i + 1], spacing, margin),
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
                    currentPattern.forEach { dot ->
                        drawCircle(color = color, radius = dotRadius * 1.5f, center = getDotCenter(dot, spacing, margin))
                    }
                }
            }

            // Accessible alternative to the drag gesture: each dot is independently
            // focusable/tappable with a screen-reader label, since a Canvas drag gesture
            // has no semantics of its own and would otherwise be unusable with TalkBack.
            if (canvasSizePx > 0f && !isLockedOut) {
                val density = LocalDensity.current
                val spacingDp = with(density) { (canvasSizePx / 3).toDp() }
                val marginDp = spacingDp / 2
                for (index in 0..8) {
                    val row = index / 3
                    val col = index % 3
                    Box(
                        modifier = Modifier
                            .offset(x = marginDp + spacingDp * col - 24.dp, y = marginDp + spacingDp * row - 24.dp)
                            .size(48.dp)
                            .clickable {
                                isError = false
                                if (index !in currentPattern) currentPattern = currentPattern + index
                            }
                            .semantics {
                                contentDescription = if (index in currentPattern) {
                                    "Dot ${index + 1}, selected"
                                } else {
                                    "Dot ${index + 1}"
                                }
                            }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isSettingUpNewPattern) {
            Text("Minimum 4 dots", style = MaterialTheme.typography.bodySmall)
        }

        // Accessible submit/clear controls - also usable by anyone who prefers tapping
        // dots over dragging.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { currentPattern = listOf(); isError = false }, enabled = !isLockedOut) {
                Text("Clear")
            }
            Button(onClick = { submitPattern() }, enabled = !isLockedOut && currentPattern.size >= MIN_DOTS) {
                Text(if (isSettingUpNewPattern) "Set Pattern" else "Unlock")
            }
        }

        if (!isSettingUpNewPattern) {
            Spacer(modifier = Modifier.height(24.dp))
            if (biometricAvailable && !isLockedOut) {
                OutlinedButton(onClick = onRequestBiometric) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Use biometrics instead")
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            TextButton(onClick = { showResetConfirm = true }) {
                Text("Forgot pattern?")
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset app data?") },
            text = {
                Text(
                    "There is no way to recover a forgotten pattern. The only option is to " +
                        "permanently erase all wallets, transactions, and settings on this device " +
                        "and start over. This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = { showResetConfirm = false; onResetApp() }) {
                    Text("Erase everything", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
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
