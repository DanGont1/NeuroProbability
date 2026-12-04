package com.neuroprobability

import kotlin.math.roundToInt

// Presentation-only calculations. No selection, rank or saved report is changed.
internal object PerformanceStats {
    // Compare the six-number mean score with the lowest/highest possible six-number means
    // in the saved analysis; no dependence on the displayed selection count or the result.
    fun scoreBounds(scores: List<Double>): Pair<Double, Double>? {
        if (scores.size != 49 || scores.any { !it.isFinite() }) return null
        val sorted = scores.sorted()
        return sorted.take(6).average() to sorted.takeLast(6).average()
    }
    fun index(score: Double, bounds: Pair<Double, Double>?): Int? {
        if (bounds == null || !score.isFinite()) return null
        val (low, high) = bounds
        if (high - low <= 1e-12) return null // no discriminatory signal
        return (100.0 * (score - low) / (high - low)).coerceIn(0.0, 100.0).roundToInt()
    }
    val categories = listOf("2 + SZ", "3 fără SZ", "3 + SZ", "4 fără SZ", "4 + SZ", "5 / 6", "3 · SZ necunoscută", "4 · SZ necunoscută")
    data class Tally(val total: Int, val counts: List<Int>, val unknownTwo: Int) {
        val successes get() = counts.sum()
        fun plus(other: Tally) = Tally(total + other.total, counts.zip(other.counts).map { (a,b) -> a+b }, unknownTwo + other.unknownTwo)
    }
    val empty get() = Tally(0, List(categories.size) { 0 }, 0)
    // szMatch == null means absent/unverified, not an incorrect digit.
    fun tally(hits: List<Int>, szMatch: List<Boolean?>): Tally {
        require(hits.size == szMatch.size && hits.all { it in 0..6 })
        val counts = IntArray(categories.size)
        var unknownTwo = 0
        for (i in hits.indices) {
            val sz = szMatch[i]
            val category = when (hits[i]) {
                2 -> if (sz == true) 0 else { if (sz == null) unknownTwo++; -1 }
                3 -> when (sz) { true -> 2; false -> 1; null -> 6 }
                4 -> when (sz) { true -> 4; false -> 3; null -> 7 }
                5, 6 -> 5
                else -> -1
            }
            if (category >= 0) counts[category]++
        }
        return Tally(hits.size, counts.toList(), unknownTwo)
    }
}
