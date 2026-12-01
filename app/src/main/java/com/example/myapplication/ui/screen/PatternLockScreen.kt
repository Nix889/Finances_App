package com.example.myapplication.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.domain.MIN_PATTERN_DOTS
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The 9-dot pattern pad with its title. It only collects a pattern; what the pattern is for
 * (unlock, verify, create) is decided by the caller.
 *
 * @param onSubmit receives patterns of at least [MIN_PATTERN_DOTS] dots. Shorter strokes, such as an
 *   accidental touch, are ignored and never count as an attempt.
 * @param errorMessage replaces the title in the error colour.
 * @param footer extra actions below the pad.
 */
@Composable
fun PatternScreen(
    title: String,
    submitLabel: String,
    onSubmit: (String) -> Unit,
    errorMessage: String? = null,
    enabled: Boolean = true,
    footer: @Composable ColumnScope.() -> Unit = {}
) {
    var currentPattern by remember { mutableStateOf(listOf<Int>()) }
    var touchPosition by remember { mutableStateOf<Offset?>(null) }
    var tooShort by remember { mutableStateOf(false) }
    var canvasSizePx by remember { mutableFloatStateOf(0f) }
    // The gesture handler outlives recompositions, so it must call the latest callback.
    val latestOnSubmit by rememberUpdatedState(onSubmit)

    val message = errorMessage ?: if (tooShort) "Connect at least $MIN_PATTERN_DOTS dots" else title

    fun submitPattern() {
        val dots = currentPattern
        currentPattern = listOf()
        if (dots.size >= MIN_PATTERN_DOTS) {
            tooShort = false
            latestOnSubmit(dots.joinToString(""))
        } else {
            tooShort = dots.size > 1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { contentDescription = message }
        )

        Spacer(modifier = Modifier.height(32.dp))

        Box(
            modifier = Modifier
                .size(300.dp)
                .onSizeChanged { canvasSizePx = it.width.toFloat() }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { offset ->
                            tooShort = false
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
                        },
                        onDragCancel = {
                            touchPosition = null
                            currentPattern = listOf()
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

                val color = Color(0xFF2196F3)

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
            if (canvasSizePx > 0f && enabled) {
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
                                tooShort = false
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

        // Accessible submit/clear controls - also usable by anyone who prefers tapping
        // dots over dragging.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { currentPattern = listOf(); tooShort = false }, enabled = enabled) {
                Text("Clear")
            }
            Button(onClick = { submitPattern() }, enabled = enabled && currentPattern.size >= MIN_PATTERN_DOTS) {
                Text(submitLabel)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        footer()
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
