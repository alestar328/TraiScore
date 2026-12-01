package com.develop.traiscore.core

enum class TimeRange(
    val displayName: String,
    val days: Int,
    /** Semanas por punto en la vista de progreso; null = gráficas de peso, reps y RIR */
    val weeksPerPoint: Int? = null
) {
    TWO_WEEKS("2 sem", 14),
    ONE_MONTH("1 mes", 30),
    TWO_MONTHS("2 meses", 60, weeksPerPoint = 1),
    SIX_MONTHS("6 meses", 180, weeksPerPoint = 2),
    ONE_YEAR("1 año", 365)
}