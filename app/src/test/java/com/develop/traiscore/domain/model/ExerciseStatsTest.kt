package com.develop.traiscore.domain.model

import com.develop.traiscore.core.TimeRange
import com.develop.traiscore.data.local.entity.WorkoutEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

class ExerciseStatsTest {

    private val now = Instant.parse("2026-01-15T12:00:00Z")

    private fun entry(at: Instant, weight: Float, rir: Int? = 2) = WorkoutEntry(
        exerciseId = 1,
        title = "Press banca",
        weight = weight,
        series = 1,
        reps = 10,
        rir = rir,
        timestamp = Date.from(at)
    )

    private fun daysAgo(days: Long) = now.minus(days, ChronoUnit.DAYS)

    private fun build(entries: List<WorkoutEntry>, range: TimeRange) =
        ExerciseChartBuilder.build(entries, range, now, ZoneOffset.UTC, Locale.ENGLISH)

    @Test
    fun allRanges_goFromOldestToNewest() {
        // El peso crece con la fecha: si el orden es correcto, la serie es creciente
        TimeRange.entries.forEach { range ->
            val entries = (1L until range.days).map { entry(daysAgo(it), weight = 1000f - it) }
            listOf(entries, entries.reversed(), entries.shuffled()).forEach { input ->
                val values = build(input, range).weight.map { it.second }
                assertEquals("Orden incorrecto en $range", values.sorted(), values)
            }
        }
    }

    @Test
    fun month_keepsOldestRecordsWhenThereAreManySets() {
        // 10 días x 5 series = 50 registros; antes solo se veían los últimos 4 días
        val entries = (0L until 10L).flatMap { session ->
            (0L until 5L).map { set ->
                entry(daysAgo(28 - session * 3).plus(set, ChronoUnit.MINUTES), 50f + session)
            }
        }
        val chart = build(entries, TimeRange.ONE_MONTH)
        assertEquals(ExerciseChartBuilder.MAX_POINTS, chart.weight.size)
        assertEquals("18/12", chart.weight.first().first)
        assertEquals("14/01", chart.weight.last().first)
        assertEquals(50, chart.entriesInRange.size)
    }

    @Test
    fun sixMonths_coversWholePeriodAcrossYears() {
        val entries = (1L..170L step 3).map { entry(daysAgo(it), 60f) }
        val labels = build(entries, TimeRange.SIX_MONTHS).weight.map { it.first }
        assertEquals(ExerciseChartBuilder.MAX_POINTS, labels.size)
        assertTrue("Empieza en ${labels.first()}", labels.first().endsWith("07/25"))
        assertTrue("Acaba en ${labels.last()}", labels.last().endsWith("01/26"))
    }

    @Test
    fun twoMonths_keepsOrderWithinTheDay() {
        val day = LocalDateTime.of(2026, 1, 10, 10, 0).toInstant(ZoneOffset.UTC)
        val entries = listOf(
            entry(day.plus(20, ChronoUnit.MINUTES), 80f),
            entry(day, 40f),
            entry(day.plus(10, ChronoUnit.MINUTES), 60f)
        )
        assertEquals(
            listOf(40f, 80f),
            build(entries, TimeRange.TWO_MONTHS).weight.map { it.second }
        )
    }

    @Test
    fun emptyOrOutOfRange_returnsEmptyChart() {
        assertEquals(ExerciseChartData(), build(emptyList(), TimeRange.ONE_MONTH))
        assertEquals(
            ExerciseChartData(),
            build(listOf(entry(daysAgo(40), 50f)), TimeRange.ONE_MONTH)
        )
    }

    @Test
    fun consistency_countsTrainingDaysNotSets() {
        val oneDay = (0L until 6L).map { entry(now.plus(it, ChronoUnit.MINUTES), 50f) }
        assertEquals(
            0f,
            ExerciseProgressCalculator.calculateProgressScore("Press banca", oneDay).consistencyScore,
            0f
        )
    }

    @Test
    fun efficiency_hasNoGapsBetweenRirBands() {
        fun score(vararg rirs: Int) = ExerciseProgressCalculator.calculateProgressScore(
            "Press banca",
            rirs.mapIndexed { i, rir -> entry(daysAgo(i.toLong()), 50f, rir) }
        ).progressScore

        // Un RIR medio de 3,5 no puede puntuar peor que uno de 4
        assertTrue(score(3, 4) >= score(4, 4))
    }
}
