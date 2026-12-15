package com.topentris.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeTest {
    @Test fun gainsAreBoundedAndMaintainPower() {
        assertEquals(0f, fadeGain(-1f), 0f)
        assertEquals(1f, fadeGain(1.02f), 0f)
        for (ms in listOf(SKIP_FADE_MS, AUTO_FADE_MS)) {
            for (i in 0..ms) {
                val p = i.toFloat() / ms
                val a = fadeGain(1f - p)
                val b = fadeGain(p)
                assertEquals(1f, a * a + b * b, .00001f)
            }
        }
    }
}
