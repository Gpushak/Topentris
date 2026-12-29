package com.topentris.ui

import com.topentris.game.COLS
import com.topentris.game.Cell
import com.topentris.game.ClearedRow
import com.topentris.game.FrameInput
import com.topentris.game.GameConfig
import com.topentris.game.GameEngine
import com.topentris.game.Piece
import com.topentris.game.ROWS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MonolithEffectsTest {
    private fun clear(count: Int) = GameEngine(GameConfig.guideline()).run {
        for (y in ROWS - count until ROWS) for (x in 0 until COLS) if (x != 4) debugFill(x, y)
        debugPiece(Piece.I, rotation = 1, x = 2, y = 4)
        frame(0.0, FrameInput(hardDrop = true))
    }

    @Test fun chipsLaunchWhenTheCutReachesTheMiddleOfTheirCell() {
        for (col in 0 until COLS) {
            val progress = cutTimeMs(col) / (CLEAR_DURATION_NS / 1_000_000f)
            assertEquals(abs(col + .5f - COLS / 2f), cutReach(progress) * COLS / 2f, .001f)
        }
        val burst = MonolithBurst(clear(4).clearedRowContents)
        assertTrue(burst.duration > LINE_CLEAR_DURATION_NS / 1_000_000f)
        assertTrue(burst.duration < 750f)
        val hidden = ClearedRow(-1, List(COLS) { Piece.I })
        assertEquals(0f, MonolithBurst(listOf(hidden)).duration, 0f)
    }

    @Test fun awardsShowTheEngineTotalIncludingHardDropForAllFourClears() {
        for (lines in 1..4) {
            val snap = clear(lines)
            val gain = MonolithGain(snap, true)
            assertEquals("+${formatScore(snap.score)}", gain.text)
            assertEquals(listOf(null, "2 ЛИНИИ", "3 ЛИНИИ", "ТЕТРИС!")[lines - 1], gain.title)
            val start = gain.centerRow
            gain.age = 125f
            assertTrue(gain.zoom > 1f)
            gain.age = 500f
            assertTrue(gain.centerRow < start)
            assertEquals(1f, gain.zoom, .001f)
            assertEquals(1f, gain.alpha, .001f)
            gain.age = gain.duration
            assertEquals(0f, gain.alpha, .001f)
        }
    }

    @Test fun popupRespectsTheStackAndBothFieldEdges() {
        val snap = clear(4)
        for (row in listOf(0, 8, 19)) {
            val cells = snap.cells.toMutableList().apply { this[row * COLS] = Piece.T }
            val gain = MonolithGain(snap.copy(cells = cells), true)
            if (row == 8) assertTrue(gain.centerRow < 7f)
            for (ms in 0..1250 step 25) {
                gain.age = ms.toFloat()
                assertTrue(gain.centerRow in 4.8f..18f)
            }
        }
        val high = MonolithGain(snap.copy(ghost = listOf(Cell(4, 6), Cell(4, 7))), true)
        high.age = 1000f
        assertTrue(high.centerRow > 9f)
    }

    @Test fun rapidClearFadesTheOldAwardWithoutMovingItAbruptly() {
        val gain = MonolithGain(clear(2), true)
        gain.age = 300f
        val row = gain.centerRow
        gain.retire()
        assertEquals(row, gain.centerRow, 0f)
        assertEquals(1f, gain.alpha, .001f)
        gain.age += LINE_CLEAR_DURATION_NS / 1_000_000f
        assertTrue(gain.age >= gain.expiresAt)
        assertEquals(0f, gain.alpha, .001f)
    }

    @Test fun disabledMotionKeepsScoreAndRowsStillWithoutChangingTheInputWindow() {
        val snap = clear(1)
        val gain = MonolithGain(snap, false)
        val start = gain.centerRow
        gain.age = 900f
        assertEquals(start, gain.centerRow, 0f)
        assertEquals(1f, gain.zoom, 0f)
        assertEquals(1f, gain.alpha, 0f)
        val clear = LineClearAnimation(snap.clearedRowContents, false, animate = false)
        assertEquals(1f, clear.remainingFall(CLEAR_DURATION_NS - 1), 0f)
        assertNull(clear.visibleTop(CLEAR_DURATION_NS))
        assertEquals(0f, clear.remainingFall(CLEAR_DURATION_NS), 0f)
        assertEquals(215_000_000L, LINE_CLEAR_DURATION_NS)
    }
}
