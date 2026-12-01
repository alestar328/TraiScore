package com.develop.traiscore.domain.model

import com.develop.traiscore.core.TimeRange
import com.develop.traiscore.data.local.entity.WorkoutEntry
import com.develop.traiscore.presentation.components.axisTicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

class ExerciseStatsTest {

    private val now = Instant.parse("2026-01-15T12:00:00Z")

    private fun entry(at: Instant, weight: Float, rir: Int? = 2, reps: Int = 10) = WorkoutEntry(
        exerciseId = 1,
        title = "Press banca",
        weight = weight,
        series = 1,
        reps = reps,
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
                val chart = build(input, range)
                val values = chart.progress?.slots?.mapNotNull { it?.heaviest?.weight }
                    ?: chart.weight.map { it.second }
                assertTrue("Sin datos en $range", values.size > 1)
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

    private fun progress(entries: List<WorkoutEntry>, range: TimeRange) =
        build(entries, range).progress!!

    @Test
    fun periods_haveFixedLengthAndCoverWholeRange() {
        val entries = (0L..220L).map { entry(daysAgo(it), 60f) }

        // Hace 60 días era domingo 16/11/2025: se incluye su semana entera, desde el lunes 10
        val twoMonths = progress(entries, TimeRange.TWO_MONTHS)
        assertEquals(LocalDate.of(2025, 11, 10), twoMonths.start)
        assertEquals(10, twoMonths.slots.size)
        twoMonths.slots.dropLast(1).forEach {
            assertEquals(DayOfWeek.MONDAY, it!!.start.dayOfWeek)
            assertEquals(6L, ChronoUnit.DAYS.between(it.start, it.end))
        }

        val sixMonths = progress(entries, TimeRange.SIX_MONTHS)
        assertTrue("${sixMonths.slots.size} puntos", sixMonths.slots.size in 13..14)
        sixMonths.slots.dropLast(1).forEach {
            assertEquals(DayOfWeek.MONDAY, it!!.start.dayOfWeek)
            assertEquals(13L, ChronoUnit.DAYS.between(it.start, it.end))
        }
        assertEquals(2025, sixMonths.start.year)
        assertEquals(LocalDate.of(2026, 1, 15), sixMonths.slots.last()!!.end)
    }

    @Test
    fun periods_keepMinAndMaxFromEffectiveSets() {
        val chart = progress(
            listOf(entry(daysAgo(1), 80f), entry(daysAgo(2), 60f), entry(daysAgo(1), 70f)),
            TimeRange.TWO_MONTHS
        )
        val point = chart.slots.last()!!
        assertEquals(80f, point.heaviest.weight, 0f)
        assertEquals(60f, point.lightest.weight, 0f)
        assertEquals(2, chart.summary.sessions)
    }

    @Test
    fun periods_withoutTrainingAreGaps() {
        val chart = progress(
            listOf(entry(daysAgo(50), 60f), entry(daysAgo(1), 70f)),
            TimeRange.TWO_MONTHS
        )
        assertEquals(10, chart.slots.size)
        assertEquals(2, chart.slots.count { it != null })
    }

    @Test
    fun summary_comparesFirstTwoPointsWithLastTwo() {
        // Un registro por semana: 60, 64, 90 (día muy bueno), 70, 74
        val entries = listOf(60f, 64f, 90f, 70f, 74f).mapIndexed { i, weight ->
            entry(daysAgo(28L - i * 7), weight)
        }
        val change = progress(entries, TimeRange.TWO_MONTHS).summary.maxWeight!!
        assertEquals(62f, change.from, 0.01f)
        assertEquals(72f, change.to, 0.01f)

        val few = progress(entries.takeLast(3), TimeRange.TWO_MONTHS).summary
        assertNull(few.maxWeight)
        assertNull(few.strength)
    }

    @Test
    fun oneRepMax_increasesWithRir() {
        val toFailure = OneRepMax.estimate(80f, 8, 0)!!
        val withReserve = OneRepMax.estimate(80f, 8, 2)!!
        assertTrue(withReserve > toFailure)
        assertEquals(OneRepMax.estimate(80f, 10, 0)!!, withReserve, 0.001f)
        assertEquals(100f, OneRepMax.estimate(100f, 1, 0)!!, 0f)
    }

    @Test
    fun oneRepMax_ignoresLongSetsOnlyForTheEstimate() {
        assertNotNull(OneRepMax.estimate(60f, 10, 2))
        assertNull(OneRepMax.estimate(60f, 10, 3))
        assertNull(OneRepMax.estimate(60f, 35, 0))
        assertNull(OneRepMax.estimate(0f, 8, 0))

        val longSets = (1L..4L).map { entry(daysAgo(it * 7), 40f, rir = 1, reps = 20) }
        val chart = progress(longSets, TimeRange.TWO_MONTHS)
        assertTrue(chart.slots.filterNotNull().all { it.oneRm == null })
        assertNull(chart.summary.strength)
        assertEquals(20, chart.summary.bestSet.reps)
        assertNotNull(chart.summary.maxWeight)
    }

    @Test
    fun oneRepMax_isNeverBelowAWeightAlreadyLifted() {
        val entries = listOf(
            entry(daysAgo(1), 100f, rir = 0, reps = 15),
            entry(daysAgo(1), 60f, rir = 0, reps = 5)
        )
        assertNull(OneRepMax.best(entries))
    }

    @Test
    fun axisTicks_containAllValues() {
        listOf(60f to 60f, 60f to 62.5f, 2.5f to 5f, 40f to 180f, 0f to 0f).forEach { (min, max) ->
            val ticks = axisTicks(min, max)
            assertTrue("$min-$max: $ticks", ticks.first() <= min && ticks.last() >= max)
            assertTrue("$min-$max: $ticks", ticks.size in 2..5)
        }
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
