package com.develop.traiscore.domain.model

import com.develop.traiscore.data.local.entity.WorkoutEntry

/** 1RM estimado y la serie real de la que sale */
data class OneRmEstimate(val value: Float, val entry: WorkoutEntry)

object OneRepMax {

    /** Por encima de estas repeticiones (incluido el RIR) la estimación no es fiable */
    const val MAX_TOTAL_REPS = 12

    /**
     * Media de Epley y Brzycki. El RIR se suma a las repeticiones: 8 reps con RIR 2
     * equivalen a 10 al fallo. Devuelve null si la serie no sirve para estimar el 1RM.
     */
    fun estimate(weight: Float, reps: Int, rir: Int?): Float? {
        if (weight <= 0f || reps <= 0) return null
        val totalReps = reps + (rir ?: 0).coerceAtLeast(0)
        if (totalReps > MAX_TOTAL_REPS) return null
        if (totalReps == 1) return weight

        val epley = weight * (1 + totalReps / 30f)
        val brzycki = weight * 36f / (37f - totalReps)
        return (epley + brzycki) / 2f
    }

    /**
     * Mejor 1RM estimado. Null si ninguna serie sirve, o si el resultado queda por debajo
     * de un peso ya levantado (en una serie larga, que no entra en la estimación).
     */
    fun best(entries: List<WorkoutEntry>): OneRmEstimate? {
        val best = entries
            .mapNotNull { entry ->
                estimate(entry.weight, entry.reps, entry.rir)?.let { OneRmEstimate(it, entry) }
            }
            .maxByOrNull { it.value }
            ?: return null
        return best.takeIf { it.value >= entries.maxOf { entry -> entry.weight } }
    }
}
