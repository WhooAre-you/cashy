package com.cashy.app.domain

import kotlin.math.round

object FeeCalculator {
    /**
     * Calculates dynamic fee rounded to the nearest 5 EGP, with a configurable minimum (default 5 EGP).
     * Example: 1000 * 2% = 20 -> 20; 12 -> 10; 13 -> 15; 12.5 -> 15; 2 -> 5 (min).
     */
    fun calculateNearest5Fee(
        amount: Double,
        ratePercent: Double,
        minFee: Double = 5.0
    ): Double {
        if (amount <= 0.0 || ratePercent <= 0.0) return 0.0
        val raw = amount * (ratePercent / 100.0)
        val rounded = round(raw / 5.0) * 5.0
        return maxOf(minFee, rounded)
    }
}
