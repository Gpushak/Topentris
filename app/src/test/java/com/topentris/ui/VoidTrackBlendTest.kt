package com.topentris.ui

import org.junit.Assert.*
import org.junit.Test

class VoidTrackBlendTest {
    private val blend = VoidTrackBlend()
    private fun score(seed: Int) = VoidScore(seed, 60_000,
        "kick bass hat snare scene drop density camera rotation zoom light energy melody rim blocks"
            .split(" ").associateWith { Lane(emptyList()) })

    private fun sample(now: Long, score: VoidScore?, ms: Int, id: Long, loading: Boolean = false): VoidStarLayers {
        val seconds = now * .001f
        val frame = voidFrame(score, ms, seconds, true, 0f)
        return blend.sample(frame, id, loading, now, seconds, true, 0f)
    }

    @Test fun loadingKeepsOldMotionThenBlendsIndependentTimelines() {
        val first = score(1)
        val next = score(2)
        assertNull(sample(1000, first, 50_000, 1).outgoing)
        val waiting = sample(1250, null, 0, 2, loading = true)
        assertEquals(50.25f, waiting.incoming[0], .001f)
        assertNull(waiting.outgoing)
        val start = sample(1300, next, 260, 2)
        assertEquals(0f, start.mix, 0f)
        assertEquals(1f, start.outgoing!![3], 0f)
        assertEquals(.15625f, sample(1650, next, 610, 2).mix, .0001f)
        val half = sample(2000, next, 960, 2)
        assertEquals(.5f, half.mix, .001f)
        assertEquals(51f, half.outgoing!![0], .001f)
        assertEquals(.96f, half.incoming[0], .001f)
        val end = sample(2700, next, 1660, 2)
        assertNull(end.outgoing)
        assertEquals(1f, end.mix, 0f)
        assertEquals(2f, end.incoming[3], 0f)
    }

    @Test fun repeatBlendsEvenWhenScoreIsReusedButSeekingStaysImmediate() {
        val score = score(7)
        sample(0, score, 500, 1)
        assertNull(sample(100, score, 59_900, 1).outgoing)
        val loop = sample(200, score, 0, 2)
        assertEquals(60f, loop.outgoing!![0], .001f)
        assertEquals(0f, loop.incoming[0], 0f)
    }

    @Test fun missingScoreFadesToAmbientAndAmbientTracksStayContinuous() {
        sample(0, score(3), 800, 1)
        assertNotNull(sample(50, null, 0, 2).outgoing)
        assertNull(sample(1450, null, 1400, 2).outgoing)
        assertNull(sample(2000, null, 0, 3).outgoing)
        val next = sample(3000, score(4), 0, 4)
        assertEquals(.66f, next.outgoing!![0], .001f)
    }

    @Test fun pauseAndResumePreserveEachLayersBrightness() {
        val music = score(7)
        sample(0, music, 3000, 1)
        val paused = voidFrame(null, 3000, .1f, false, 0f)
        val fade = blend.sample(paused, 1, false, 100, .1f, false, 0f)
        assertEquals(7f, fade.outgoing!![3], 0f)
        val resume = sample(4000, music, 3000, 1)
        assertEquals(paused.data[15], resume.outgoing!![15], 0f)
        assertEquals(7f, resume.incoming[3], 0f)
    }

    @Test fun rapidSkipsKeepBothVisibleLayersAndThenPickTheLatestTrack() {
        sample(0, score(1), 5000, 1)
        sample(100, score(2), 0, 2)
        val mid = sample(800, score(3), 0, 3)
        assertEquals(1f, mid.outgoing!![3], 0f)
        assertEquals(2f, mid.incoming[3], 0f)
        assertEquals(.5f, mid.mix, .001f)
        val last = sample(1500, score(4), 250, 4)
        assertEquals(2f, last.outgoing!![3], 0f)
        assertEquals(4f, last.incoming[3], 0f)
        assertEquals(0f, last.mix, 0f)
    }
}
