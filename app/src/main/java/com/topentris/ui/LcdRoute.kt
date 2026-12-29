package com.topentris.ui

import java.util.TreeSet

private const val MIN_STAY_MS = 30_000

internal enum class LcdCity { MOSCOW, VOLGOGRAD, PETERSBURG }

private fun smoothStep(t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    return p * p * (3 - 2 * p)
}

internal data class LcdStop(val index: Int = 0, val ageMs: Int = 0) {
    val city = LcdCity.entries[index % LcdCity.entries.size]
    val previous = LcdCity.entries[(index + LcdCity.entries.size - 1) % LcdCity.entries.size]
    val blend = if (index == 0) 1f else smoothStep(ageMs / 2100f)
    val bridgeDegrees = 62f * smoothStep((ageMs - 800) / 6100f)
}

internal class LcdRoute(val score: VoidScore) {
    // Reserve drops first. Only fill gaps at section boundaries, including near the track ends.
    private val stops = TreeSet<Int>().apply {
        add(0)
        for (lane in listOf("drop", "scene")) {
            for (cue in score[lane].keys) {
                val t = cue.ms
                if (t - floor(t) >= MIN_STAY_MS && (ceiling(t) ?: score.duration) - t >= MIN_STAY_MS) add(t)
            }
        }
    }.toIntArray()

    fun at(ms: Int): LcdStop {
        val time = ms.coerceAtLeast(0)
        val result = stops.binarySearch(time)
        val index = if (result >= 0) result else -result - 2
        return LcdStop(index, time - stops[index])
    }
}
