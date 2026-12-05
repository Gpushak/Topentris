package com.topentris.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchSaveTest {
    @Test
    fun aSavedMatchOpensOnTheSameBoard() {
        val engine = GameEngine(GameConfig.author(), nextInt = { 0 })
        engine.debugFill(0, 19, Piece.J)
        engine.debugPiece(Piece.T, rotation = 1, x = 4, y = 6)
        engine.pause()
        val saved = MatchSave.decode(engine.capture(ControlConfig(softDropMs = 99)).encode())
        assertNotNull(saved)
        val restored = GameEngine(saved!!.rules, nextInt = { 0 }, restored = saved)
        val snap = restored.snapshot()
        assertEquals(Piece.T, snap.activeType)
        assertEquals(Piece.J, snap.cellAt(0, 19))
        assertEquals(engine.snapshot().queue, snap.queue)
        assertEquals(engine.snapshot().score, snap.score)
        assertEquals(PlayState.PAUSED, snap.state)
        assertEquals(99, saved.controls.softDropMs)
    }

    @Test
    fun zenTempoAndItsElapsedFallTimeSurviveAResume() {
        val engine = GameEngine(GameConfig.author(), zenFallMs = 650)
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 0)
        engine.frame(600.0)

        val saved = MatchSave.decode(engine.capture().encode())!!
        val restored = GameEngine(saved.rules, restored = saved)
        assertEquals(650, saved.zenFallMs)
        assertEquals(0, restored.frame(49.0).active.minOf { it.y })
        assertEquals(1, restored.frame(1.0).active.minOf { it.y })
    }

    @Test
    fun savedPrikolModeSurvivesAndOldSavesOpenInNormalMode() {
        val save = GameEngine(GameConfig.author(), nextInt = { 0 }).capture().copy(prikolMode = true)
        assertTrue(MatchSave.decode(save.encode())!!.prikolMode)

        val legacy = save.encode().lines().toMutableList()
        legacy[3] = legacy[3].substringBeforeLast(',')
        assertFalse(MatchSave.decode(legacy.joinToString("\n"))!!.prikolMode)
    }
}
