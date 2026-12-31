package com.topentris.ui

import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test

class LcdFinaleTest {
    @Test
    fun fractureLiftsExactlyOneWaveIncludingWhenAlreadyInserted() {
        val engine = GameEngine(GameConfig.author(), survival = true)
        engine.debugFill(4, 1)
        val before = FinaleBoard(engine.snapshot(), GameEngine.FatalRise(2))
        assertEquals(4.5f, before.mouth, 0f)
        assertEquals(listOf(0, 6, 12, 18, 24, 24), (4..9).map { before.liftPixels(it) })
        fun garbage(board: FinaleBoard) = buildList {
            board.forEachTile { x, y, type, _ -> if (type == Piece.GARBAGE) add(Cell(x, y)) }
        }
        val tiles = garbage(before)
        assertEquals(18, tiles.size)
        assertTrue(tiles.all { it.y in ROWS..ROWS + 1 })
        for (tile in tiles) engine.debugFill(tile.x, tile.y - 2, Piece.GARBAGE)
        val inserted = FinaleBoard(engine.snapshot(), GameEngine.FatalRise(2, alreadyInserted = true))
        assertEquals(tiles, garbage(inserted))
    }

    @Test
    fun overflowInSurvivalStillShutsDownWithoutLifting() {
        val engine = GameEngine(GameConfig.author(), survival = true)
        engine.debugFill(4, 0)
        engine.debugPiece(Piece.O, 0, 4, -2)
        val end = engine.frame(1.0, FrameInput(hardDrop = true))
        assertEquals(PlayState.GAME_OVER, end.state)
        val board = FinaleBoard(end, engine.fatalRise)
        assertEquals(0, board.rows)
        assertEquals(0, board.liftPixels(8))
    }

    @Test
    fun shutdownCompressesVerticallyBeforeExtinguishingTheLine() {
        val heights = (0..21).map(::lcdBandHeight)
        val widths = (0..21).map(::lcdBandWidth)
        assertTrue(heights.zipWithNext().all { (a, b) -> a >= b })
        assertTrue(widths.zipWithNext().all { (a, b) -> a >= b })
        assertEquals(240, heights[8])
        assertEquals(3, heights[15])
        assertEquals(120, widths[16])
        assertEquals(0, widths[21])
    }
}
