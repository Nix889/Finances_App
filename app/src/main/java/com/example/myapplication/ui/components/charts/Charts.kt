package com.example.myapplication.ui.components.charts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.data.lineSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.LineCartesianLayer
import kotlin.math.abs

/** 1_200 -> "1.2K", 3_400_000 -> "3.4M"; for axis labels where space is tight. */
internal fun compactAmount(value: Double): String {
    val a = abs(value)
    val sign = if (value < 0) "-" else ""
    return when {
        a >= 1_000_000 -> "$sign${trim(a / 1_000_000)}M"
        a >= 1_000 -> "$sign${trim(a / 1_000)}K"
        else -> "$sign${a.toLong()}"
    }
}

private fun trim(v: Double): String = if (v >= 100 || v % 1.0 == 0.0) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)

/** Vico rejects empty axis labels, and during a quick period change the model and the labels can briefly disagree. */
private fun axisLabel(labels: List<String>, x: Double): String =
    labels.getOrNull(x.toInt())?.takeIf { it.isNotEmpty() } ?: " "

private val CHART_HEIGHT = 200.dp

/** One coloured square plus a label, for chart legends. */
@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Grouped columns per month: [first] and, when given, [second] side by side. [contentDescription]
 * summarises the data for screen readers. In privacy mode the value axis is hidden.
 */
@Composable
fun MonthlyColumnChart(
    labels: List<String>,
    first: List<Double>,
    second: List<Double>?,
    firstColor: Color,
    secondColor: Color,
    contentDescription: String,
    isPrivacyMode: Boolean,
    modifier: Modifier = Modifier
) {
    if (labels.isEmpty() || first.isEmpty()) return
    key(labels) {
        val producer = remember { CartesianChartModelProducer() }
        LaunchedEffect(first, second) {
            producer.runTransaction {
                columnSeries {
                    series(first)
                    if (second != null) series(second)
                }
            }
        }
        val firstColumn = rememberLineComponent(fill = fill(firstColor), thickness = if (second != null) 8.dp else 14.dp)
        val secondColumn = rememberLineComponent(fill = fill(secondColor), thickness = 8.dp)
        val columns = if (second != null) listOf(firstColumn, secondColumn) else listOf(firstColumn)
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberColumnCartesianLayer(columnProvider = ColumnCartesianLayer.ColumnProvider.series(columns)),
                startAxis = if (isPrivacyMode) null else VerticalAxis.rememberStart(
                    valueFormatter = CartesianValueFormatter { _, value, _ -> compactAmount(value) }
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    valueFormatter = CartesianValueFormatter { _, x, _ -> axisLabel(labels, x) },
                    itemPlacer = HorizontalAxis.ItemPlacer.aligned(spacing = { if (labels.size > 8) 2 else 1 })
                )
            ),
            modelProducer = producer,
            modifier = modifier.fillMaxWidth().height(CHART_HEIGHT).semantics { this.contentDescription = contentDescription }
        )
    }
}

/**
 * A line over months. Months whose value is null are skipped (the line joins the known points).
 * [valueLabel] formats the value axis (amounts, percent).
 */
@Composable
fun TrendLineChart(
    labels: List<String>,
    values: List<Double?>,
    color: Color,
    valueLabel: (Double) -> String,
    contentDescription: String,
    isPrivacyMode: Boolean,
    modifier: Modifier = Modifier
) {
    val points = values.mapIndexedNotNull { index, v -> v?.let { index to it } }
    if (labels.isEmpty() || points.size < 2) {
        Text(
            "Not enough data to draw a line yet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.semantics { this.contentDescription = contentDescription }
        )
        return
    }
    key(labels) {
        val producer = remember { CartesianChartModelProducer() }
        LaunchedEffect(values) {
            producer.runTransaction {
                lineSeries { series(points.map { it.first }, points.map { it.second }) }
            }
        }
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberLineCartesianLayer(
                    lineProvider = LineCartesianLayer.LineProvider.series(
                        LineCartesianLayer.rememberLine(fill = LineCartesianLayer.LineFill.single(fill(color)))
                    )
                ),
                startAxis = if (isPrivacyMode) null else VerticalAxis.rememberStart(
                    valueFormatter = CartesianValueFormatter { _, value, _ -> valueLabel(value) }
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    valueFormatter = CartesianValueFormatter { _, x, _ -> axisLabel(labels, x) },
                    itemPlacer = HorizontalAxis.ItemPlacer.aligned(spacing = { if (labels.size > 8) 2 else 1 })
                )
            ),
            modelProducer = producer,
            modifier = modifier.fillMaxWidth().height(CHART_HEIGHT).semantics { this.contentDescription = contentDescription }
        )
    }
}
