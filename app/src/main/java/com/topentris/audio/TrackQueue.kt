package com.topentris.audio

import java.util.Collections
import kotlin.random.Random

internal class TrackQueue(tracks: List<String>, private val random: Random = Random.Default) {
    private val order = tracks.shuffled(random).toMutableList()
    private var index = 0
    var positionMs = 0
    val size get() = order.size
    val current get() = order[index]

    fun advance() {
        positionMs = 0
        if (size < 2) return
        val previous = current
        index++
        if (index == size) {
            index = 0
            order.shuffle(random)
            if (current == previous) Collections.swap(order, 0, random.nextInt(1, size))
        }
    }
}
