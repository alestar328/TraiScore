package com.develop.traiscore.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.develop.traiscore.R
import com.develop.traiscore.data.local.entity.WorkoutEntry
import com.develop.traiscore.domain.model.PeriodProgress
import com.develop.traiscore.domain.model.ProgressChange
import com.develop.traiscore.domain.model.ProgressPoint
import com.develop.traiscore.domain.model.ProgressSummary
import com.develop.traiscore.presentation.theme.traiBlue
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlin.math.roundToInt

// Validados sobre el gris de las gráficas (#444444), también para daltonismo
private val MaxColor = Color(0xFF00A9B8)
private val MinColor = Color(0xFFD67F22)
private val SecondaryText = Color.White.copy(alpha = 0.75f)
private val DividerColor = Color.White.copy(alpha = 0.15f)

/** Progreso en 2 y 6 meses: resumen, fuerza estimada y franja de pesos. */
@Composable
fun PeriodProgressSection(
    progress: PeriodProgress?,
    weeksPerPoint: Int,
    modifier: Modifier = Modifier
) {
    if (progress == null) {
        MessageCard(stringResource(R.string.stats_no_period_data), modifier)
        return
    }

    val formatter = remember(weeksPerPoint) {
        DateTimeFormatter.ofPattern(if (weeksPerPoint == 1) "dd/MM" else "dd/MM/yy")
    }
    val startLabel = progress.start.format(formatter)
    val endLabel = progress.end.format(formatter)
    fun periodOf(point: ProgressPoint) =
        "${point.start.format(formatter)} – ${point.end.format(formatter)}"

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SummaryCard(progress.summary)

        Text(
            text = stringResource(
                if (weeksPerPoint == 1) R.string.stats_point_week else R.string.stats_point_two_weeks
            ) + " " + stringResource(R.string.stats_tap_point),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Fuerza estimada
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChartTitle(stringResource(R.string.stats_strength))
            val lastWithStrength = progress.slots.indexOfLast { it?.oneRm != null }
            if (lastWithStrength < 0) {
                MessageCard(stringResource(R.string.stats_no_strength))
            } else {
                var selected by remember(progress) { mutableStateOf(lastWithStrength) }
                ProgressLineChart(
                    series = remember(progress) {
                        listOf(ProgressSeries(progress.slots.map { it?.oneRm?.value }, MaxColor))
                    },
                    startLabel = startLabel,
                    endLabel = endLabel,
                    selectedIndex = selected,
                    onIndexSelected = { selected = it },
                    description = progress.slots.filterNotNull()
                        .mapNotNull { p -> p.oneRm?.let { "${periodOf(p)}: ${formatKg(it.value)}" } }
                        .joinToString("; "),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                )
                progress.slots.getOrNull(selected)?.let { point ->
                    point.oneRm?.let { oneRm ->
                        PointDetail(periodOf(point)) {
                            DetailRow(
                                MaxColor,
                                "1RM ${formatKg(oneRm.value)}",
                                formatSet(oneRm.entry)
                            )
                        }
                    }
                }
            }
        }

        // Franja de pesos
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val maxLabel = stringResource(R.string.stats_max)
            val minLabel = stringResource(R.string.stats_min)
            ChartTitle(stringResource(R.string.stats_weight_range))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendItem(MaxColor, maxLabel)
                LegendItem(MinColor, minLabel)
            }
            var selected by remember(progress) {
                mutableStateOf(progress.slots.indexOfLast { it != null })
            }
            ProgressLineChart(
                series = remember(progress) {
                    listOf(
                        ProgressSeries(progress.slots.map { it?.heaviest?.weight }, MaxColor),
                        ProgressSeries(progress.slots.map { it?.lightest?.weight }, MinColor)
                    )
                },
                startLabel = startLabel,
                endLabel = endLabel,
                selectedIndex = selected,
                onIndexSelected = { selected = it },
                description = progress.slots.filterNotNull().joinToString("; ") {
                    "${periodOf(it)}: $maxLabel ${formatKg(it.heaviest.weight)}, " +
                            "$minLabel ${formatKg(it.lightest.weight)}"
                },
                fillBetween = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )
            progress.slots.getOrNull(selected)?.let { point ->
                PointDetail(periodOf(point)) {
                    DetailRow(MaxColor, maxLabel, formatSet(point.heaviest))
                    DetailRow(MinColor, minLabel, formatSet(point.lightest))
                }
            }
        }
    }
}

/** El cambio de fuerza es el dato principal; el resto, en segundo plano. */
@Composable
private fun SummaryCard(summary: ProgressSummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.DarkGray, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StrengthChange(summary.strength, Modifier.weight(1f))
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(DividerColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SummaryItem(
                    stringResource(R.string.stats_max),
                    summary.maxWeight?.let(::formatChange) ?: "—",
                    dotColor = MaxColor
                )
                SummaryItem(
                    stringResource(R.string.stats_min),
                    summary.minWeight?.let(::formatChange) ?: "—",
                    dotColor = MinColor
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(DividerColor)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryItem(
                stringResource(R.string.stats_best_set),
                "${formatKg(summary.bestSet.weight)} × ${summary.bestSet.reps}",
                Modifier.weight(1.4f)
            )
            SummaryItem(
                stringResource(R.string.stats_sessions),
                summary.sessions.toString(),
                Modifier.weight(1f)
            )
            SummaryItem(
                stringResource(R.string.stats_avg_rir),
                summary.averageRir?.let(::formatChartValue) ?: "—",
                Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StrengthChange(change: ProgressChange?, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(
            stringResource(R.string.stats_strength),
            style = MaterialTheme.typography.bodySmall,
            color = SecondaryText
        )
        if (change == null) {
            Text(
                stringResource(R.string.stats_need_data),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        } else {
            // El color de la app destaca una mejora; una bajada no se marca como error
            Text(
                formatPercent(change),
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                color = if (change.percent.roundToInt() > 0) traiBlue else Color.White
            )
            Text(
                formatChange(change),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
        }
    }
}

@Composable
private fun SummaryItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null
) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            dotColor?.let { Box(Modifier.size(8.dp).background(it, CircleShape)) }
            Text(label, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
        }
        Text(value, style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
private fun ChartTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground
    )
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun PointDetail(period: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.DarkGray, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(period, style = MaterialTheme.typography.bodySmall, color = SecondaryText)
        content()
    }
}

@Composable
private fun DetailRow(color: Color, label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = SecondaryText,
            modifier = Modifier.weight(1f)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Color.White)
    }
}

@Composable
private fun MessageCard(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White,
        modifier = modifier
            .fillMaxWidth()
            .background(Color.DarkGray, RoundedCornerShape(8.dp))
            .padding(16.dp)
    )
}

private fun formatKg(value: Float) = "${formatChartValue(value)} kg"

private fun formatChange(change: ProgressChange) =
    "${formatChartValue(change.from)} → ${formatKg(change.to)}"

private fun formatPercent(change: ProgressChange): String {
    val percent = change.percent.roundToInt()
    return if (percent > 0) "+$percent %" else "$percent %"
}

/** "75 kg × 6, RIR 2" */
private fun formatSet(entry: WorkoutEntry): String =
    "${formatKg(entry.weight)} × ${entry.reps}" + (entry.rir?.let { ", RIR $it" } ?: "")

@Preview(name = "Resumen", widthDp = 360, locale = "es")
@Preview(name = "Resumen, letra grande", widthDp = 360, locale = "es", fontScale = 1.3f)
@Preview(name = "Resumen, alemán", widthDp = 360, locale = "de")
@Composable
private fun SummaryCardPreview() {
    SummaryCard(
        ProgressSummary(
            strength = ProgressChange(92.5f, 101.8f),
            maxWeight = ProgressChange(77.5f, 82.5f),
            minWeight = ProgressChange(62.5f, 67.5f),
            bestSet = previewSet,
            sessions = 14,
            averageRir = 1.8f
        )
    )
}

@Preview(name = "Resumen con pocos datos", widthDp = 360, locale = "es")
@Composable
private fun SummaryCardFewDataPreview() {
    SummaryCard(ProgressSummary(null, null, null, previewSet, 2, null))
}

private val previewSet
    get() = WorkoutEntry(
        exerciseId = 1,
        title = "Press banca",
        weight = 82.5f,
        series = 1,
        reps = 6,
        rir = 2,
        timestamp = Date(0)
    )
