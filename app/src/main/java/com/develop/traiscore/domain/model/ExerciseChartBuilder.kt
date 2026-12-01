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
    val entriesInRange: List<WorkoutEntry> = emptyList(),
    /** Solo en 2 y 6 meses, en lugar de las series de arriba */
    val progress: PeriodProgress? = null
)

object ExerciseChartBuilder {

    /** Máximo de puntos legibles en 2 semanas y 1 mes */
    const val MAX_POINTS = 20

    private class Point(val entry: WorkoutEntry, val rir: Float)

    fun build(
        entries: List<WorkoutEntry>,
        range: TimeRange,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): ExerciseChartData {
        val rangeStart = now.atZone(zone).minusDays(range.days.toLong())
        // En 2 y 6 meses se empieza en un tramo completo: si no, el primer punto
        // podría abarcar un solo día y falsear la comparación del resumen
        val from = range.weeksPerPoint
            ?.let { PeriodProgressBuilder.periodStart(rangeStart.toLocalDate(), it).atStartOfDay(zone) }
            ?: rangeStart
        val cutoff = from.toInstant().toEpochMilli()
        val sorted = entries
            .filter { it.timestamp.time >= cutoff }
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

            // Progreso por tramos de 1 o 2 semanas
            TimeRange.TWO_MONTHS, TimeRange.SIX_MONTHS -> return ExerciseChartData(
                entriesInRange = sorted,
                progress = PeriodProgressBuilder.build(
                    entries = sorted,
                    from = from.toLocalDate(),
                    today = now.atZone(zone).toLocalDate(),
                    weeksPerPoint = range.weeksPerPoint ?: 1,
                    zone = zone
                )
            )

            // Mejor registro de cada mes
            TimeRange.ONE_YEAR ->
                sorted.groupBy { YearMonth.from(dateOf(it)) }.values.map(::heaviest)
        }

        val pattern = if (range == TimeRange.ONE_YEAR) "MMM/yy" else "dd/MM"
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

    private fun averageRir(group: List<WorkoutEntry>): Float {
        val values = group.mapNotNull { it.rir }
        return if (values.isEmpty()) 0f else values.average().toFloat()
    }
}
