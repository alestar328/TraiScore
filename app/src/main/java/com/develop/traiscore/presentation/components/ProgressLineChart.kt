package com.develop.traiscore.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Un valor por tramo; null = sin datos (la línea se corta) */
data class ProgressSeries(val values: List<Float?>, val color: Color)

private val LEFT_MARGIN = 40.dp
private val RIGHT_MARGIN = 14.dp

/**
 * Gráfica de líneas con un hueco por tramo de tiempo. Al tocarla se selecciona
 * el tramo con datos más cercano.
 *
 * @param fillBetween rellena la franja entre las dos primeras series
 */
@Composable
fun ProgressLineChart(
    series: List<ProgressSeries>,
    startLabel: String,
    endLabel: String,
    selectedIndex: Int?,
    onIndexSelected: (Int) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    fillBetween: Boolean = false,
    surfaceColor: Color = Color.DarkGray
) {
    val values = series.flatMap { it.values.filterNotNull() }
    val slotCount = series.maxOfOrNull { it.values.size } ?: 0
    if (values.isEmpty()) return

    val ticks = remember(values) { axisTicks(values.min(), values.max()) }
    val labelPaint = remember { android.graphics.Paint().apply { isAntiAlias = true } }
    val currentOnIndexSelected by rememberUpdatedState(onIndexSelected)

    Canvas(
        modifier
            .background(surfaceColor, RoundedCornerShape(8.dp))
            .semantics { contentDescription = description }
            .pointerInput(series) {
                detectTapGestures { tap ->
                    val left = LEFT_MARGIN.toPx()
                    val right = size.width - RIGHT_MARGIN.toPx()
                    (0 until slotCount)
                        .filter { i -> series.any { it.values.getOrNull(i) != null } }
                        .minByOrNull { abs(slotX(it, slotCount, left, right) - tap.x) }
                        ?.let { currentOnIndexSelected(it) }
                }
            }
    ) {
        val left = LEFT_MARGIN.toPx()
        val right = size.width - RIGHT_MARGIN.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 26.dp.toPx()
        val low = ticks.first()
        val high = ticks.last()

        fun point(index: Int, value: Float) = Offset(
            slotX(index, slotCount, left, right),
            bottom - (value - low) / (high - low) * (bottom - top)
        )

        val canvas = drawContext.canvas.nativeCanvas
        labelPaint.color = Color.White.copy(alpha = 0.75f).toArgb()
        labelPaint.textSize = 10.sp.toPx()

        // Líneas de referencia y sus valores
        labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
        ticks.forEach { tick ->
            val y = point(0, tick).y
            drawLine(
                Color.White.copy(alpha = 0.15f),
                Offset(left - 4.dp.toPx(), y),
                Offset(size.width - 8.dp.toPx(), y),
                strokeWidth = 1.dp.toPx()
            )
            canvas.drawText(
                formatChartValue(tick),
                left - 8.dp.toPx(),
                y + labelPaint.textSize / 3f,
                labelPaint
            )
        }

        // Fechas: la más antigua a la izquierda y la más reciente a la derecha
        val dateY = size.height - 8.dp.toPx()
        labelPaint.textAlign = android.graphics.Paint.Align.LEFT
        canvas.drawText(startLabel, left, dateY, labelPaint)
        labelPaint.textAlign = android.graphics.Paint.Align.RIGHT
        canvas.drawText(endLabel, size.width - 8.dp.toPx(), dateY, labelPaint)

        selectedIndex?.let { index ->
            val x = slotX(index, slotCount, left, right)
            drawLine(
                Color.White.copy(alpha = 0.5f),
                Offset(x, top),
                Offset(x, bottom),
                strokeWidth = 1.dp.toPx()
            )
        }

        if (fillBetween && series.size >= 2) {
            val (upper, lower) = series
            consecutiveRuns(slotCount) { upper.values[it] != null && lower.values[it] != null }
                .forEach { run ->
                    val band = Path()
                    run.forEachIndexed { i, index ->
                        val p = point(index, upper.values[index]!!)
                        if (i == 0) band.moveTo(p.x, p.y) else band.lineTo(p.x, p.y)
                    }
                    run.reversed().forEach { index ->
                        val p = point(index, lower.values[index]!!)
                        band.lineTo(p.x, p.y)
                    }
                    band.close()
                    drawPath(band, upper.color.copy(alpha = 0.12f))
                }
        }

        series.forEach { line ->
            consecutiveRuns(slotCount) { line.values[it] != null }.forEach { run ->
                val path = Path()
                run.forEachIndexed { i, index ->
                    val p = point(index, line.values[index]!!)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(
                    path,
                    line.color,
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        // Puntos por encima de las líneas: un tramo aislado también se ve
        series.forEach { line ->
            line.values.forEachIndexed { index, value ->
                if (value != null) {
                    val center = point(index, value)
                    val radius = if (index == selectedIndex) 6.dp.toPx() else 4.dp.toPx()
                    drawCircle(surfaceColor, radius + 2.dp.toPx(), center)
                    drawCircle(line.color, radius, center)
                }
            }
        }
    }
}

private fun slotX(index: Int, count: Int, left: Float, right: Float): Float =
    if (count <= 1) (left + right) / 2f else left + (right - left) * index / (count - 1)

/** Agrupa los tramos consecutivos con datos */
private fun consecutiveRuns(count: Int, hasValue: (Int) -> Boolean): List<List<Int>> {
    val runs = mutableListOf<MutableList<Int>>()
    for (index in 0 until count) {
        if (!hasValue(index)) continue
        val last = runs.lastOrNull()
        if (last != null && last.last() == index - 1) last.add(index)
        else runs.add(mutableListOf(index))
    }
    return runs
}

/**
 * Valores redondos para el eje. El rango mínimo es un 10 % del máximo, para que una
 * diferencia pequeña no parezca un gran cambio.
 */
internal fun axisTicks(min: Float, max: Float): List<Float> {
    val span = maxOf(max - min, max * 0.1f, 1f)
    val padding = (span - (max - min)) / 2f
    val rawStep = span / 2f
    val magnitude = 10f.pow(floor(log10(rawStep)))
    val step = listOf(1f, 2f, 5f, 10f).first { it * magnitude >= rawStep * 0.999f } * magnitude
    val first = floor((min - padding).coerceAtLeast(0f) / step).toInt()
    val last = maxOf(ceil((max + padding) / step).toInt(), first + 1)
    return (first..last).map { it * step }
}
