package com.topentris.ui

import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test

class VoidScoreTest {
    @Test fun separatesMusicPacksAndFormats() {
        assertEquals("Order", voidScoreId("techno/Order.mp3"))
        assertEquals("ultrakill--Order.mp3", voidScoreId("ultrakill/Order.mp3"))
        assertEquals("music--Order.ogg", voidScoreId("music/Order.ogg"))
        assertEquals("music--Order.flac", voidScoreId("music/Order.flac"))
        assertEquals("metal--Order.mp3", voidScoreId("prikol/MetalOst/Order.mp3"))
    }

    @Test fun fourRowsSettleAfterFlashWithoutExtendingInputLock() {
        val rows = (16..19).map { ClearedRow(it, List(COLS) { Piece.I }) }
        val dust = VoidDust(LineClearAnimation(rows, false), rows)
        assertEquals(4, dust.clear.sourceDistance(19))
        dust.elapsed = 160_000_000L
        assertEquals(1f, dust.remaining(), 0f)
        dust.elapsed = LINE_CLEAR_DURATION_NS
        assertTrue(dust.remaining() in .7f..0.8f)
        dust.elapsed = 250_000_000L
        assertEquals(.5f, dust.remaining(), .001f)
        dust.elapsed = 340_000_000L
        assertEquals(0f, dust.remaining(), 0f)
    }

    @Test fun seekAndInterpolation() {
        val lane = Lane(listOf(Cue(100, 1f, "hold"), Cue(200, 0f, "smooth"), Cue(300, 1f, "linear")))
        assertEquals(1f, lane.sample(199), 0f)
        assertEquals(.15625f, lane.sample(225), .0001f)
        assertEquals(1f, lane.sample(1000), 0f)
        assertEquals(0f, lane.sample(99), 0f)
        assertEquals(1f, lane.pulse(100, 125f), 0f)
        assertEquals(0f, lane.pulse(99, 125f), 0f)
    }

    @Test fun collapseThenBurstAndAmbientFallback() {
        val lanes = "kick snare hat bass melody energy scene camera rotation zoom density light rim blocks"
            .split(" ").associateWith { Lane(listOf(Cue(2000, 1f, "hold"))) }
        val score = VoidScore(2, 5000, lanes + ("drop" to Lane(listOf(Cue(2000, 2f, "hold")))))
        fun frame(t: Int) = voidFrame(score, t, 0f, true, 0f)
        assertEquals(.5f, frame(1200).data[18], .001f)
        assertEquals(1f, frame(2000).blocks, 0f)
        assertTrue(frame(2210).data[16] > .8f)
        assertEquals(0f, frame(3600).data[16], 0f)
        assertNull(voidFrame(score, 2000, 0f, false, 0f).score)
        assertEquals(.6f, voidFrame(null, 0, 1f, true, .6f).data[8], 0f)
    }
}
