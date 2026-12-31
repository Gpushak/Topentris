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

// A score describes changes within one track. Keep the displayed panorama
// across decoder starts, including while a score is missing or still loading.
internal class LcdJourney {
    private var playId: Long? = null
    private var lastIndex: Int? = null
    private var current = LcdStop()
    private var continuing = true
    private var lastTick = 0L

    fun sample(id: Long, local: LcdStop?, nowMs: Long): LcdStop {
        val elapsed = (nowMs - lastTick).coerceIn(0L, 6900L).toInt()
        lastTick = nowMs
        if (id != playId) {
            lastIndex = if (playId == null) 0 else null
            continuing = true
            playId = id
        }
        if (local != null) {
            val steps = local.index - (lastIndex ?: local.index)
            lastIndex = local.index
            if (steps != 0) continuing = false
            if (!continuing) {
                // Index zero is reserved for the initial scene without a dissolve.
                val index = 1 + Math.floorMod(current.index + steps - 1, LcdCity.entries.size)
                // Seeking to the intro has no preceding transition on this track.
                current = LcdStop(index, if (local.index == 0) local.ageMs.coerceAtLeast(6900) else local.ageMs)
                return current
            }
        }
        // Finish an in-flight dissolve or bridge lift without restarting either.
        if (current.ageMs < 6900) current = current.copy(ageMs = current.ageMs + elapsed)
        return current
    }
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
