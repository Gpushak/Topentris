package com.topentris.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    @Test
    fun forcedLockConsumesTheFrameBeforeTheNextPieceCanMoveOrDrop() {
        val rules = GameConfig.guideline().copy(maxLockResets = 0)
        for (rotate in listOf(false, true)) {
            val engine = GameEngine(rules, nextInt = { 0 })
            engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 18)
            val next = engine.frame(1.0).queue.first()
            val snap = engine.frame(16.0, FrameInput(
                rotateCw = rotate, targetColumn = 0, hardDrop = true,
            ))
            assertEquals(1, snap.stats.pieces)
            assertEquals(4, snap.cells.count { it != null })
            assertEquals(setOf(Feedback.LOCK), snap.feedback - Feedback.ROTATE)
            assertEquals(next, snap.activeType)
            assertEquals(Rotation.spawnX(next), engine.capture().active!!.x)
        }
    }

    @Test
    fun aForcedLockStillProcessesTheDueSurvivalWave() {
        val rules = GameConfig.author().copy(maxLockResets = 0)
        val start = GameEngine(rules).capture().copy(survival = SurvivalProgress(elapsedMs = 29_999.0))
        val engine = GameEngine(rules, restored = start, nextInt = { 0 })
        engine.debugPiece(Piece.O, rotation = 0, x = 0, y = 18)
        engine.frame(0.0)
        val snap = engine.frame(1.0, FrameInput(shift = 1, shiftSteps = 1, hardDrop = true))
        assertEquals(1, snap.stats.pieces)
        assertEquals(1, snap.survivalRise?.rows)
        assertEquals(COLS - 1, snap.cells.count { it == Piece.GARBAGE })
    }

    @Test
    fun pieceStaysForTheLockDelayThenLocks() {
        val engine = GameEngine(GameConfig.guideline())
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 18)

        val early = engine.frame(499.0)
        assertEquals(0, early.cells.count { it != null })
        assertEquals(PlayState.PLAYING, early.state)

        val locked = engine.frame(1.0)
        assertEquals(4, locked.cells.count { it != null })
        assertTrue(locked.feedback.contains(Feedback.LOCK))
        assertEquals(0, locked.clearedLines)
    }

    @Test
    fun landingDoesNotSpendTimeThatPassedInTheAir() {
        val engine = GameEngine(GameConfig.guideline())
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 17)

        val landed = engine.frame(1000.0)
        assertEquals(0, landed.cells.count { it != null })

        val still = engine.frame(499.0)
        assertEquals(0, still.cells.count { it != null })

        val locked = engine.frame(1.0)
        assertEquals(4, locked.cells.count { it != null })
    }

    @Test
    fun shiftResetsTheLockDelay() {
        val engine = GameEngine(GameConfig.guideline())
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 18)
        engine.frame(400.0)
        engine.frame(0.0, FrameInput(shift = -1, shiftSteps = 1))

        val held = engine.frame(499.0)
        assertEquals(0, held.cells.count { it != null })

        val locked = engine.frame(1.0)
        assertEquals(4, locked.cells.count { it != null })
    }

    @Test
    fun sixteenthGroundedMoveLocksImmediately() {
        val engine = GameEngine(GameConfig.guideline())
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 18)
        engine.frame(0.0)

        repeat(15) { index ->
            val direction = if (index % 2 == 0) -1 else 1
            val snap = engine.frame(0.0, FrameInput(shift = direction, shiftSteps = 1))
            assertEquals(0, snap.cells.count { it != null })
        }

        val direction = if (15 % 2 == 0) -1 else 1
        val locked = engine.frame(0.0, FrameInput(shift = direction, shiftSteps = 1))
        assertEquals(4, locked.cells.count { it != null })
        assertTrue(locked.feedback.contains(Feedback.LOCK))
    }
}
