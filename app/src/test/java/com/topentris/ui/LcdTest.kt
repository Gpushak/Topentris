package com.topentris.ui

import com.topentris.data.insertedPlace
import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test

class LcdTest {
    @Test fun trailIsBoundedByPathAndFadesFromTheStart() {
        assertTrue(dropOffsets(0).isEmpty())
        assertEquals(listOf(1), dropOffsets(1))
        assertEquals(listOf(2, 4, 6, 8), dropOffsets(8))
        for (distance in 1..24) {
            val offsets = dropOffsets(distance)
            assertTrue(offsets.size <= 5)
            assertEquals(distance, offsets.last())
            assertTrue(offsets.zipWithNext().all { (a,b) -> a < b })
        }
    }

    @Test fun normalMotionResumesAfterAWaveForEveryPiece() {
        val rules = GameConfig.guideline()
        val save = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(elapsedMs = SURVIVAL_FIRST_WAVE_MS - 1.0),
        )
        val game = GameEngine(rules, restored = save)
        val trails = LcdTrails()
        val start = game.snapshot()
        val wave = game.frame(1.0)
        assertNotNull(wave.survivalRise)
        trails.step(start, wave, 0, emptyList())
        assertEquals(0, trails.count)
        for (piece in Piece.playable) {
            game.debugPiece(piece, 0, 3, 3)
            val before = game.snapshot()
            val moved = game.frame(16.0, FrameInput(shift = 1, shiftSteps = 1))
            trails.step(before, moved, 0, emptyList())
            assertEquals(piece.name, 1, trails.count)
            trails.advance(124f)
            assertEquals(piece.name, 1, trails.count)
            trails.advance(1f)
            assertEquals(0, trails.count)
        }
    }

    @Test fun consecutiveDropsAndNewPieceKeepIndependentEchoes() {
        val game = GameEngine(GameConfig.guideline())
        val trails = LcdTrails()
        fun drop() {
            val before = game.snapshot()
            val next = game.frame(16.0, FrameInput(hardDrop = true))
            trails.step(before, next, game.hardDropDistance, game.lastPlacement)
        }
        drop()
        assertEquals(5, trails.count)
        trails.advance(100f)
        drop()
        assertEquals(10, trails.count)
        trails.advance(140f)
        assertEquals(5, trails.count)
        trails.advance(100f)
        assertEquals(0, trails.count)
    }

    @Test fun twoFramesFromCenterThenSharedFall() {
        assertEquals(listOf(1,1,1,0,0,0,0,1,1,1), (0..9).map(::lcdColumnStep))
        for (count in 1..4) {
            val rows = List(count) { ClearedRow(19 - it, emptyList()) }
            val clear = LineClearAnimation(rows, false)
            for (i in 0..1) {
                val start = i * 80_000_000L
                assertEquals(i, lcdClearStep(start))
                assertEquals(i, lcdClearStep(start + 79_999_999L))
                assertEquals(20 - count, clear.visibleTop(start))
            }
            assertNull(clear.visibleTop(160_000_000L))
            assertEquals(count, clear.sourceDistance(19))
            assertEquals(1f, clear.remainingFall(160_000_000L), 0f)
            assertEquals(.25f, clear.remainingFall(187_500_000L), .001f)
            assertEquals(0f, clear.remainingFall(LINE_CLEAR_DURATION_NS), 0f)
        }
    }

    @Test fun saluteSamplesAtSixteenFramesPerSecond() {
        val salute = LcdSalute()
        salute.launch()
        repeat(30) { tick ->
            salute.advance(62f)
            assertEquals(6f + tick * .75f, salute.frame, 0f)
            salute.advance(.5f)
        }
        assertTrue(salute.frame >= 28)
    }

    @Test fun cityLightsMenuAndMeterHaveIndependentRates() {
        val music = LcdMusic()
        repeat(24) { tick ->
            music.sample(tick.toLong(), LcdPulse(time = tick.toFloat(), wave = tick / 24f))
            assertEquals(tick.toFloat(), music.meter.time, 0f)
            assertEquals((tick / 2 * 2).toFloat(), music.menu.time, 0f)
            assertEquals((tick / 3 * 3).toFloat(), music.city.time, 0f)
            assertEquals(tick / 24f, music.city.wave, 0f)
        }
    }

    @Test fun clearBuffersHoldAndRotationOnceWithoutDroppingTheNewPiece() {
        val input = LiveInput()
        val das = DasController()
        val cfg = ControlConfig()
        input.hold = true
        input.ccw = true
        input.hard = true
        input.drag = 4
        input.followDrop(3)
        repeat(7) { input.bufferClear(das, 16.0, cfg) }
        assertEquals(FrameInput(hold = true, rotateCcw = true), input.consume(das, 16.0, cfg))
        assertEquals(FrameInput(), input.consume(das, 16.0, cfg))
        input.cw = true
        input.bufferClear(das, 16.0, cfg)
        input.clear()
        assertEquals(FrameInput(), input.consume(das, 16.0, cfg))
    }

    @Test fun clearChargesHeldDirectionWithoutAccumulatingExtraMoves() {
        val input = LiveInput()
        val das = DasController()
        val cfg = ControlConfig(dasMs = 133, arrMs = 40)
        input.pressRight(true)
        input.consume(das, 16.0, cfg)
        input.consume(das, 100.0, cfg)
        repeat(7) { input.bufferClear(das, 16.0, cfg) }
        assertEquals(FrameInput(shift = 1, shiftSteps = 1), input.consume(das, 16.0, cfg))
        input.pressRight(false)
        input.bufferClear(das, 16.0, cfg)
        assertEquals(FrameInput(), input.consume(das, 16.0, cfg))
    }

    @Test fun unscoredMusicHasAmbientLightsButNoPeak() {
        val start = lcdPulse(null, 100, 0f)
        val later = lcdPulse(null, 100, 1f)
        assertNotEquals(start.power, later.power)
        assertTrue(start.wave < 0 && later.wave < 0)
    }

    @Test fun seekingUsesTrackPositionAndSuppressesClusteredPeaks() {
        val quiet = Lane(emptyList())
        val score = VoidScore(0, 30000, mapOf(
            "drop" to Lane(listOf(Cue(9000, 1f, "hold"), Cue(9500, 1f, "hold"), Cue(12000, 0f, "hold"), Cue(24000, 2f, "hold"))),
            "energy" to quiet, "bass" to quiet, "kick" to Lane(listOf(Cue(9000, 1f, "hold")))
        ))
        assertEquals(.4f, lcdPulse(score, 10000, 0f).wave, .001f)
        assertTrue(lcdPulse(score, 24010, 0f).wave >= 0)
        assertTrue(lcdPulse(score, 12001, 1f).wave < 0)
        assertTrue(lcdPulse(score, 11501, 2f).wave < 0)
        val attack = lcdPulse(score, 9000, 3f)
        assertEquals(0f, attack.wave, 0f)
        val before = lcdPulse(score, 8999, 4f)
        assertTrue(before.wave < 0 && before.power < attack.power)
    }

    @Test fun highlightOnlyTheNewEntryEvenWithEqualScores() {
        val old = listOf(11, 9, 7, 5, 3)
        fun rank(score: Int) = insertedPlace(old, (old + score).sortedDescending().take(5), score)
        assertEquals(1, rank(12))
        assertEquals(3, rank(9))
        assertEquals(5, rank(4))
        assertNull(rank(3))
        assertNull(rank(1))
    }
}
