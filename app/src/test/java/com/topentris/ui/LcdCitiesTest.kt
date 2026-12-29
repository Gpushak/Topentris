package com.topentris.ui

import org.junit.Assert.*
import org.junit.Test

class LcdCitiesTest {
    private fun route(duration: Int, drops: List<Int>, sections: List<Int>): LcdRoute {
        fun lane(times: List<Int>) = Lane(times.map { Cue(it, 1f, "hold") })
        return LcdRoute(VoidScore(0, duration, mapOf("drop" to lane(drops), "scene" to lane(sections))))
    }

    @Test fun dropPriorityAndSeekingMatchTheRetroPreview() {
        val route = route(212846, listOf(32090, 68780, 134490, 159650, 173580),
            listOf(0, 6490, 32090, 51200, 68780, 76800, 93670, 102400, 115200, 134490, 159650,
                173580, 192000, 209800))
        val starts = listOf(0, 32090, 68780, 102400, 134490, 173580)
        for (i in starts.indices.reversed()) {
            assertEquals(LcdStop(i, 0), route.at(starts[i]))
            if (i > 0) assertEquals(i - 1, route.at(starts[i] - 1).index)
        }
        assertEquals(LcdCity.PETERSBURG, route.at(212846).city)
        assertEquals(LcdCity.MOSCOW, route.at(110000).city)
        assertEquals(LcdCity.VOLGOGRAD, route.at(55000).city)
        assertEquals(LcdStop(), route.at(-1))
    }

    @Test fun minimumStayIncludesTheFirstAndLastScene() {
        val route = route(120000, listOf(29999, 30000, 59999, 90001), listOf(30000, 60000, 90000))
        assertEquals(LcdStop(3, 30000), route.at(120000))
        val short = route(59999, listOf(30000), listOf(31000))
        assertEquals(LcdStop(0, 59000), short.at(59000))
        assertEquals(LcdCity.MOSCOW, lcdPulse(null, 150000, 1f).stop.city)
    }

    @Test fun crossfadeAndBridgeAreAnchoredToPlayback() {
        assertEquals(1f, LcdStop().blend, 0f)
        assertEquals(0f, LcdStop(1, 0).blend, 0f)
        assertEquals(.5f, LcdStop(2, 1050).blend, .001f)
        assertEquals(1f, LcdStop(2, 2100).blend, 0f)
        assertEquals(0f, LcdStop(2, 800).bridgeDegrees, 0f)
        assertEquals(31f, LcdStop(2, 3850).bridgeDegrees, .01f)
        assertEquals(62f, LcdStop(2, 6900).bridgeDegrees, .01f)
        assertEquals(LcdCity.PETERSBURG, LcdStop(3, 0).previous)
    }

    @Test fun musicOnlyDrivesTheBlockHighlightsWhenThereAreBeatsOrBass() {
        val hit = Lane(listOf(Cue(500, 1f, "hold")))
        val silent = Lane(emptyList())
        val score = VoidScore(0, 2000, mapOf("drop" to silent, "energy" to silent,
            "bass" to silent, "kick" to hit, "snare" to hit, "hat" to hit, "melody" to hit))
        assertEquals(0f, lcdPulse(score, 499, 0f).blocks, 0f)
        assertEquals(1f, lcdPulse(score, 500, 0f).blocks, 0f)
        assertTrue(lcdPulse(score, 1500, 0f).blocks < .01f)
        assertEquals(0f, lcdPulse(null, 500, 0f).blocks, 0f)
    }
}
