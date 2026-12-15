package com.topentris.ui

import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test

class VoidFeedbackTest {
    @Test fun mergeRenewsLifetimeButDustCannotMerge() {
        val first = VoidGain(100)
        first.age = 800f
        assertTrue(first.canMerge)
        val second = VoidGain(200, first)
        second.age = 2999f
        assertTrue(second.canMerge)
        val third = VoidGain(400, second)
        assertEquals(700, third.total)
        assertEquals(3, third.count)
        assertEquals(0f, third.age, 0f)
        third.age = 3000f
        assertFalse(third.canMerge)
        assertFalse(third.expired)
        third.age = 4340f
        assertTrue(third.expired)
    }

    @Test fun scoreKeepsTwoRowsClearAndDisappearsNearTheCeiling() {
        val first = VoidGain(100)
        val series = VoidGain(200, first)
        assertEquals(17.5f, first.baseline(20f)!!, .001f)
        assertEquals(7.5f, first.baseline(10f)!!, .001f)
        assertNull(first.baseline(4f))
        assertNotNull(first.baseline(5f))
        assertNull(series.baseline(5f))
        assertEquals(2.65f, series.baseline(6f)!!, .001f)
        series.age = 2999f
        assertEquals(2f, series.baseline(6f)!!, .001f)
        assertNull(series.baseline(3f))
    }

    @Test fun clearingRowsCountOnlyWhileVisible() {
        val clear = LineClearAnimation(listOf(ClearedRow(4, List(COLS) { Piece.J })), false)
        assertEquals(4, clear.visibleTop(0L))
        assertNull(clear.visibleTop(160_000_000L))
    }

    @Test fun landingFollowsRotatedPieceAndExcludesNeighbours() {
        for (piece in Piece.playable) for (rotation in 0..3) {
            val game = GameEngine(GameConfig.guideline())
            game.debugFill(0, 19, piece)
            game.debugPiece(piece, rotation = rotation, x = 3, y = 2)
            val result = game.frame(0.0, FrameInput(hardDrop = true))
            assertTrue(Feedback.LOCK in result.feedback)
            assertTrue(result.score > 0)
            assertEquals(0, result.popupPoints)
            assertEquals(4, game.lastPlacement.distinct().size)
            assertFalse(Cell(0, 19) in game.lastPlacement)
            for (cell in game.lastPlacement) assertEquals(piece, result.cellAt(cell.x, cell.y))
            game.frame(0.0)
            assertTrue(game.lastPlacement.isEmpty())
        }
    }

    @Test fun landingPreservesCoordinatesBeforeRowsDisappear() {
        val game = GameEngine(GameConfig.guideline())
        for (y in listOf(17, 19)) for (x in 0 until COLS) if (x != 2) game.debugFill(x, y)
        game.debugPiece(Piece.I, rotation = 1, x = 0, y = 4)
        val result = game.frame(0.0, FrameInput(hardDrop = true))
        assertEquals(listOf(17, 19), result.clearedRows)
        assertEquals((16..19).map { Cell(2, it) }.toSet(), game.lastPlacement.toSet())
    }
}
