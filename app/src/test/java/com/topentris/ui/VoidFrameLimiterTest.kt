package com.topentris.ui

import com.topentris.game.VoidQuality
import org.junit.Assert.*
import org.junit.Test

class VoidFrameLimiterTest {
    @Test fun respectsEveryCapAcrossRefreshRates() {
        for (hz in listOf(60, 90, 120, 144)) for (fps in 30..60) {
            val limiter = VoidFrameLimiter(fps)
            val frames = (0 until hz * 10).count { limiter.due(it * 1_000_000_000L / hz) }
            assertEquals("$hz Hz at $fps fps", fps * 10, frames)
        }
    }

    @Test fun skipsMissedFramesAfterPause() {
        val limiter = VoidFrameLimiter(30)
        assertTrue(limiter.due(0))
        assertTrue(limiter.due(10_000_000_000L))
        assertFalse(limiter.due(10_016_666_666L))
    }

    @Test fun newChoiceOverridesLegacySetting() {
        assertEquals(VoidQuality.BALANCED, VoidQuality.fromPreference(null, null))
        assertEquals(VoidQuality.BALANCED, VoidQuality.fromPreference(null, true))
        assertEquals(VoidQuality.MAXIMUM, VoidQuality.fromPreference(null, false))
        for (quality in VoidQuality.entries) {
            assertEquals(quality, VoidQuality.fromPreference(quality.name, false))
        }
    }
}
