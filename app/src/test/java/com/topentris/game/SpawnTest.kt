package com.topentris.game

import org.junit.Assert.*
import org.junit.Test

class SpawnTest {
    private val rules = GameConfig.author()

    private fun withHold(piece: Piece, fromQueue: Boolean = false): GameEngine {
        val save = GameEngine(rules).capture().copy(
            active = ActiveState(Piece.L, 0, 2, 8),
            hold = if (fromQueue) null else piece,
            queue = listOf(piece, Piece.J, Piece.T, Piece.S, Piece.O),
        )
        return GameEngine(rules, restored = save)
    }

    @Test
    fun everyPieceStartsAboveTheFieldAndEntersOneRowFromQueueOrHold() {
        for (type in Piece.playable) {
            val hidden = Rotation.cells(type, 0, Rotation.spawnX(type), Rotation.spawnY(type))
            assertEquals(-1, hidden.maxOf { it.y })
            for (fromQueue in listOf(true, false)) {
                val snap = withHold(type, fromQueue).frame(0.0, FrameInput(hold = true))
                assertEquals(type, snap.activeType)
                assertEquals(hidden.map { it.copy(y = it.y + 1) }, snap.active)
                assertEquals(0, snap.score)
                assertEquals(Piece.L, snap.hold)
            }
        }
    }

    @Test
    fun shiftingPastTheObstructionEntersWithoutWaitingForGravity() {
        val engine = withHold(Piece.O)
        engine.debugFill(4, 0, Piece.S)
        val blocked = engine.frame(400.0, FrameInput(hold = true))
        assertTrue(blocked.active.all { it.y < 0 })
        val moved = engine.frame(1.0, FrameInput(shift = 1, shiftSteps = 1))
        assertEquals(setOf(Cell(5, 0), Cell(6, 0)), moved.active.filter { it.y >= 0 }.toSet())
        assertEquals(Piece.S, moved.cellAt(4, 0))
        assertEquals(PlayState.PLAYING, engine.frame(500.0).state)
    }

    @Test
    fun turningTheBarCanAvoidAHiddenLock() {
        val engine = withHold(Piece.I)
        engine.debugFill(3, 0)
        val blocked = engine.frame(490.0, FrameInput(hold = true))
        assertTrue(blocked.active.all { it.y < 0 })
        val turned = engine.frame(20.0, FrameInput(rotateCw = true))
        assertEquals(PlayState.PLAYING, turned.state)
        assertTrue(turned.active.any { it.y >= 0 })
        assertTrue(turned.active.all { it.x == 5 })
    }

    @Test
    fun lockTimerSurvivesPauseAndRestoreAboveTheRim() {
        val engine = withHold(Piece.T)
        engine.debugFill(4, 0)
        val waiting = engine.frame(350.0, FrameInput(hold = true))
        engine.pause()
        engine.frame(5000.0)
        val saved = MatchSave.decode(engine.capture().encode())!!
        val restored = GameEngine(rules, restored = saved)
        assertEquals(waiting.active, restored.snapshot().active)
        restored.resume()
        assertEquals(PlayState.PLAYING, restored.frame(149.0).state)
        val end = restored.frame(1.0)
        assertEquals(PlayState.GAME_OVER, end.state)
        assertNull(end.activeType)
        assertEquals(waiting.cells, end.cells)
    }

    @Test
    fun occupiedHiddenSpawnNeverReplacesLockedBlocks() {
        for (fromQueue in listOf(false, true)) {
            val engine = withHold(Piece.O, fromQueue)
            engine.debugFill(4, -1, Piece.I)
            val before = engine.capture().grid
            val blocked = engine.frame(0.0, FrameInput(hold = true))
            assertEquals(PlayState.GAME_OVER, blocked.state)
            assertNull(blocked.activeType)
            assertTrue(blocked.active.isEmpty())
            assertEquals(before, engine.capture().grid)
        }
    }

    @Test
    fun partialLockAwayFromTheEntranceDoesNotEndTheGame() {
        val engine = withHold(Piece.O)
        engine.debugFill(0, 1)
        engine.frame(0.0, FrameInput(hold = true))
        val next = engine.frame(0.0, FrameInput(targetColumn = 0, hardDrop = true))
        assertEquals(PlayState.PLAYING, next.state)
        assertEquals(Piece.O, next.cellAt(0, 0))
        assertTrue(engine.capture().grid[7].startsWith("OO"))
    }
}
