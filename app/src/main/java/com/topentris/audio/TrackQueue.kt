package com.topentris.audio

import java.util.Collections
import kotlin.random.Random

internal class TrackQueue(private val tracks: List<String>, private val random: Random = Random.Default, private val shuffle: Boolean = true) {
    private val upcoming = ArrayDeque(if (shuffle) tracks.shuffled(random) else tracks)
    private val history = ArrayDeque<String>()
    var positionMs = 0
    val size get() = tracks.size
    val current get() = upcoming.first()

    fun advance(rememberCurrent: Boolean = true) {
        positionMs = 0
        if (size < 2) return
        val previous = upcoming.removeFirst()
        if (rememberCurrent) history.addLast(previous)
        if (upcoming.isEmpty()) {
            val nextCycle = (if (shuffle) tracks.shuffled(random) else tracks).toMutableList()
            if (nextCycle.first() == previous) Collections.swap(nextCycle, 0, random.nextInt(1, size))
            upcoming.addAll(nextCycle)
        }
    }

    fun rewind(): Boolean {
        val previous = history.removeLastOrNull() ?: return false
        upcoming.addFirst(previous)
        positionMs = 0
        return true
    }
}
