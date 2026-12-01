package com.develop.traiscore.domain.model

import com.develop.traiscore.core.TimeRange
import com.develop.traiscore.data.local.entity.WorkoutEntry
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Series (etiqueta de fecha, valor) siempre de más antiguo (izquierda) a más reciente (derecha). */
data class ExerciseChartData(
    val weight: List<Pair<String, Float>> = emptyList(),
    val reps: List<Pair<String, Float>> = emptyList(),
    val rir: List<Pair<String, Float>> = emptyList(),
    /** Todos los registros del rango, en orden cronológico */
    val entriesInRange: List<WorkoutEntry> = emptyList()
)

object ExerciseChartBuilder {

    /** Máximo de puntos legibles en 2 semanas, 1 mes y 6 meses */
    const val MAX_POINTS = 20

    private class Point(val entry: WorkoutEntry, val rir: Float)

    fun build(
        entries: List<WorkoutEntry>,
        range: TimeRange,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): ExerciseChartData {
        val cutoff = now.atZone(zone).minusDays(range.days.toLong()).toInstant().toEpochMilli()
        val sorted = entries
            .filter { it.timestamp.time > cutoff }
            .sortedBy { it.timestamp.time }
        if (sorted.isEmpty()) return ExerciseChartData()

        fun dateOf(entry: WorkoutEntry) =
            Instant.ofEpochMilli(entry.timestamp.time).atZone(zone).toLocalDate()

        // groupBy conserva el orden de aparición: al partir de una lista ordenada,
        // los grupos también quedan en orden cronológico
        val points: List<Point> = when (range) {
            // Registros individuales
            TimeRange.TWO_WEEKS, TimeRange.ONE_MONTH ->
                coverWholeRange(sorted.map { listOf(it) }).map(::heaviest)

            // Máximo y mínimo de cada día, en el orden en que se hicieron
            TimeRange.TWO_MONTHS ->
                sorted.groupBy(::dateOf).values.flatMap(::heaviestAndLightest)

            // Mejor registro de cada día
            TimeRange.SIX_MONTHS ->
                coverWholeRange(sorted.groupBy(::dateOf).values.toList()).map(::heaviest)

            // Mejor registro de cada mes
            TimeRange.ONE_YEAR ->
                sorted.groupBy { YearMonth.from(dateOf(it)) }.values.map(::heaviest)
        }

        val pattern = when (range) {
            TimeRange.ONE_YEAR -> "MMM/yy"
            TimeRange.SIX_MONTHS -> "dd/MM/yy"
            else -> "dd/MM"
        }
        val formatter = DateTimeFormatter.ofPattern(pattern, locale)
        val labels = points.map { dateOf(it.entry).format(formatter) }

        return ExerciseChartData(
            weight = labels.zip(points) { label, p -> label to p.entry.weight },
            reps = labels.zip(points) { label, p -> label to p.entry.reps.toFloat() },
            rir = labels.zip(points) { label, p -> label to p.rir },
            entriesInRange = sorted
        )
    }

    /**
     * Si hay demasiados grupos, une los contiguos hasta quedarse en [MAX_POINTS].
     * Así se representa todo el periodo, en vez de descartar lo más antiguo.
     */
    private fun coverWholeRange(groups: List<List<WorkoutEntry>>): List<List<WorkoutEntry>> {
        if (groups.size <= MAX_POINTS) return groups
        return groups.withIndex()
            .groupBy({ it.index * MAX_POINTS / groups.size }, { it.value })
            .values
            .map { it.flatten() }
    }

    private fun heaviest(group: List<WorkoutEntry>) =
        Point(group.maxBy { it.weight }, averageRir(group))

    private fun heaviestAndLightest(group: List<WorkoutEntry>): List<Point> {
        val max = group.maxBy { it.weight }
        val min = group.minBy { it.weight }
        val rir = averageRir(group)
        val selected = if (max.weight == min.weight) {
            listOf(max)
        } else {
            listOf(max, min).sortedBy { it.timestamp.time }
        }
        return selected.map { Point(it, rir) }
    }

    private fun averageRir(group: List<WorkoutEntry>): Float {
        val values = group.mapNotNull { it.rir }
        return if (values.isEmpty()) 0f else values.average().toFloat()
    }
}
