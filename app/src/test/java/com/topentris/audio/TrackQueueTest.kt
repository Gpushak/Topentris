package com.topentris.audio

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackQueueTest {
    @Test
    fun libraryOrderSurvivesWrapAndPrevious() {
        val queue = TrackQueue(listOf("C", "B", "A"), shuffle = false)
        assertEquals(listOf("C","B","A","C"), List(4) { queue.current.also { queue.advance() } })
        assertTrue(queue.rewind())
        assertEquals("C", queue.current)
        queue.advance()
        assertEquals("B", queue.current)
    }

    @Test
    fun rewindFollowsPlaybackHistoryAcrossShuffleAndKeepsForwardOrder() {
        val queue = TrackQueue(listOf("A", "B", "C"), Random(123))
        assertFalse(queue.rewind())
        val played = List(4) {
            queue.current.also { queue.advance() }
        }
        assertTrue(queue.rewind())
        assertEquals(played[3], queue.current)
        queue.positionMs = 42_000
        assertTrue(queue.rewind())
        assertEquals(played[2], queue.current)
        assertEquals(0, queue.positionMs)
        queue.advance()
        assertEquals(played[3], queue.current)
    }

    @Test
    fun rewindSkipsTracksThatFailedToPlay() {
        val queue = TrackQueue(listOf("A", "B", "C"), Random(123))
        val first = queue.current
        queue.advance()
        queue.advance(rememberCurrent = false)
        assertTrue(queue.rewind())
        assertEquals(first, queue.current)
    }

    @Test
    fun everyCyclePlaysAllTracksAndBoundariesDoNotRepeat() {
        for (size in listOf(1, 2, 19)) {
            val tracks = List(size) { it.toString() }
            val queue = TrackQueue(tracks, Random(123))
            var previous: String? = null
            repeat(50) {
                val cycle = List(size) {
                    val track = queue.current
                    if (size > 1) assertNotEquals(previous, track)
                    previous = track
                    queue.advance()
                    track
                }
                assertEquals(tracks.toSet(), cycle.toSet())
            }
        }
    }
}
