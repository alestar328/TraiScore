package com.develop.traiscore.domain.model

import com.develop.traiscore.data.local.entity.WorkoutEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Un tramo con registros. Todas las series cuentan: en la app solo se guardan
 * series efectivas, así que la más ligera no es un calentamiento.
 */
data class ProgressPoint(
    val start: LocalDate,
    val end: LocalDate,
    val heaviest: WorkoutEntry,
    val lightest: WorkoutEntry,
    val oneRm: OneRmEstimate?
)

data class ProgressChange(val from: Float, val to: Float) {
    val percent: Float get() = if (from > 0f) (to - from) / from * 100f else 0f
}

/** Los cambios son null si no hay puntos suficientes para compararlos */
data class ProgressSummary(
    val strength: ProgressChange?,
    val maxWeight: ProgressChange?,
    val minWeight: ProgressChange?,
    val bestSet: WorkoutEntry,
    val sessions: Int,
    val averageRir: Float?
)

/** Tramos de igual duración, de más antiguo a más reciente; null = sin registros. */
data class PeriodProgress(
    val slots: List<ProgressPoint?>,
    val start: LocalDate,
    val end: LocalDate,
    val summary: ProgressSummary
)

object PeriodProgressBuilder {

    /** Mínimo de puntos para comparar los dos primeros con los dos últimos */
    const val MIN_POINTS_TO_COMPARE = 4

    /** Primer día del tramo al que pertenece la fecha */
    fun periodStart(date: LocalDate, weeksPerPoint: Int): LocalDate =
        periodStart(periodIndex(date, weeksPerPoint), weeksPerPoint)

    /**
     * @param entries registros del periodo, en orden cronológico
     * @param from primer día de un tramo (ver [periodStart])
     */
    fun build(
        entries: List<WorkoutEntry>,
        from: LocalDate,
        today: LocalDate,
        weeksPerPoint: Int,
        zone: ZoneId
    ): PeriodProgress? {
        fun dateOf(entry: WorkoutEntry) =
            Instant.ofEpochMilli(entry.timestamp.time).atZone(zone).toLocalDate()

        val valid = entries.filter { dateOf(it) in from..today }
        if (valid.isEmpty()) return null

        val byPeriod = valid.groupBy { periodIndex(dateOf(it), weeksPerPoint) }
        val slots = (periodIndex(from, weeksPerPoint)..periodIndex(today, weeksPerPoint))
            .map { index ->
                byPeriod[index]?.let { group ->
                    val start = periodStart(index, weeksPerPoint)
                    ProgressPoint(
                        start = start,
                        // Solo el tramo en curso puede estar incompleto
                        end = minOf(start.plusWeeks(weeksPerPoint.toLong()).minusDays(1), today),
                        heaviest = heaviest(group),
                        lightest = group.minBy { it.weight },
                        oneRm = OneRepMax.best(group)
                    )
                }
            }

        val points = slots.filterNotNull()
        val rirs = valid.mapNotNull { it.rir }
        return PeriodProgress(
            slots = slots,
            start = from,
            end = today,
            summary = ProgressSummary(
                strength = change(points.mapNotNull { it.oneRm?.value }),
                maxWeight = change(points.map { it.heaviest.weight }),
                minWeight = change(points.map { it.lightest.weight }),
                bestSet = OneRepMax.best(valid)?.entry ?: heaviest(valid),
                sessions = valid.distinctBy { dateOf(it) }.size,
                averageRir = if (rirs.isEmpty()) null else rirs.average().toFloat()
            )
        )
    }

    /** La serie con más peso; a igual peso, la de más repeticiones */
    fun heaviest(entries: List<WorkoutEntry>): WorkoutEntry =
        entries.maxWith(compareBy({ it.weight }, { it.reps }))

    private fun change(values: List<Float>): ProgressChange? {
        if (values.size < MIN_POINTS_TO_COMPARE) return null
        return ProgressChange(
            from = values.take(2).average().toFloat(),
            to = values.takeLast(2).average().toFloat()
        )
    }

    // Semanas naturales (de lunes a domingo), para que los tramos no cambien cada día.
    // El día 0 (01/01/1970) fue jueves: su semana empezó 3 días antes.
    private fun periodIndex(date: LocalDate, weeksPerPoint: Int): Long =
        Math.floorDiv(date.toEpochDay() + 3, 7L * weeksPerPoint)

    private fun periodStart(index: Long, weeksPerPoint: Int): LocalDate =
        LocalDate.ofEpochDay(index * 7L * weeksPerPoint - 3)
}
