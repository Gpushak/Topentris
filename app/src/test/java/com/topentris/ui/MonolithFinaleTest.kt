package com.topentris.ui

import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test

class MonolithFinaleTest {
    @Test
    fun splitFollowsTheRaisedCellsAndLiftsTheActivePieceOnlyAsFarAsItFits() {
        val engine = GameEngine(GameConfig.author(), survival = true)
        engine.debugPiece(Piece.O, 0, 0, 1)
        engine.debugFill(4, 4, Piece.S)
        engine.debugFill(3, 4, Piece.Z)
        val motion = MonolithFinaleMotion(FinaleBoard(engine.snapshot(), GameEngine.FatalRise(2)))
        assertTrue(motion.split)
        assertEquals(0f, motion.lift(0f), 0f)
        assertEquals(1f, motion.lift(.48f), .001f)
        assertEquals(2f, motion.lift(1f), 0f)
        // Column 4 changes sides as the tile moves from row 4 to row 2.
        val right = motion.tiles.single { it.piece == Piece.S }
        val left = motion.tiles.single { it.piece == Piece.Z }
        assertEquals(2.5f, right.raised, 0f)
        assertEquals(1, right.side)
        assertEquals(-1, left.side)
        assertTrue(right.vx < 0f && left.vx > 0f)
        val active = motion.tiles.filter { it.piece == Piece.O }
        assertEquals(setOf(.5f, 1.5f), active.map { it.raised }.toSet())
        assertTrue(motion.tiles.all { it.lifted(motion.lift(1f)) == it.raised })
    }

    @Test
    fun insertedWaveOnlyAppearsOnce() {
        val engine = GameEngine(GameConfig.author(), survival = true)
        for (x in 1 until COLS) engine.debugFill(x, ROWS - 1, Piece.GARBAGE)
        val board = FinaleBoard(engine.snapshot(), GameEngine.FatalRise(1, alreadyInserted = true))
        val garbage = MonolithFinaleMotion(board).tiles.filter { it.piece == Piece.GARBAGE }
        assertEquals(COLS - 1, garbage.size)
        assertTrue(garbage.all { it.y == ROWS + .5f && it.raised == ROWS - .5f })
    }

    @Test
    fun normalTopOutStartsDominoAtTheTopInEveryMode() {
        val rules = GameConfig.author()
        for (engine in listOf(GameEngine(rules), GameEngine(rules, survival = true),
            GameEngine(rules, zenFallMs = 500), GameEngine(rules, blitzSpeed = 2))) {
            for (y in 0 until ROWS) engine.debugFill(4, y)
            engine.debugFill(0, 0)
            engine.debugPiece(Piece.O, 0, 4, -2)
            val end = engine.frame(1.0, FrameInput(hardDrop = true))
            assertEquals(PlayState.GAME_OVER, end.state)
            val motion = MonolithFinaleMotion(FinaleBoard(end, engine.fatalRise))
            assertFalse(motion.split)
            assertEquals(ROWS + 1, motion.tiles.size)
            val column = motion.tiles.filter { it.x == 4.5f }
            assertTrue(column.zipWithNext().all { (a, b) -> a.flipAt < b.flipAt })
            assertTrue(column.first().flipAt < motion.tiles.single { it.x == .5f }.flipAt)
        }
    }
}
