package com.topentris.ui

import com.topentris.game.ROWS
import com.topentris.game.SURVIVAL_RISE_MS
import org.junit.Assert.assertEquals
import org.junit.Test

class SurvivalFlowTest {
    @Test fun sameSizeWaveEmptiesBeforeRefilling() {
        val flow = SurvivalFlow(4)
        assertEquals(1f, flow.advance(SURVIVAL_RISE_MS / 2, 4, true, true), .001f)
        assertEquals(0f, flow.advance(SURVIVAL_RISE_MS / 2, 4, false, true), .001f)
        assertEquals(2f, flow.advance(FLOW_FILL_MS / 2, 4, false, true), .001f)
        assertEquals(4f, flow.advance(FLOW_FILL_MS / 2, 4, false, true), .001f)
    }

    @Test fun cancellationStartsAtCurrentHeightAndUsesOnlyPlayingTime() {
        val flow = SurvivalFlow(0)
        assertEquals(3f, flow.advance(FLOW_FILL_MS / 2, 6, false, true), .001f)
        assertEquals(3f, flow.advance(0.0, 2, false, true), .001f)
        assertEquals(2.5f, flow.advance(FLOW_FILL_MS / 2, 2, false, true), .001f)
        assertEquals(2.5f, flow.advance(0.0, 2, false, true), .001f)
        assertEquals(2.5f, flow.advance(0.0, 0, false, true), .001f)
        assertEquals(0f, flow.advance(FLOW_FILL_MS, 0, false, true), .001f)
    }

    @Test fun restoredHeightIsBoundedAndDisabledMotionSnaps() {
        val flow = SurvivalFlow(ROWS + 1)
        assertEquals(ROWS.toFloat(), flow.initialHeight, 0f)
        assertEquals(3f, flow.advance(16.0, 3, true, false), 0f)
        assertEquals(3f, flow.advance(16.0, 3, false, true), 0f)
    }
}
