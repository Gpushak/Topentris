package com.topentris.ui

import com.topentris.game.Piece
import org.junit.Assert.assertEquals
import org.junit.Test

class MonolithTest {
    @Test fun eachPieceUsesItsStandaloneBevel() {
        for (piece in Piece.entries) {
            val src = monolithSource(piece.ordinal)
            assertEquals(piece.ordinal * 44 + 1, src.x)
            assertEquals(1, src.y)
        }
    }

    @Test fun neighbouringBlocksHaveTwoPercentGapsEvenAtPreviewSize() {
        for (cell in listOf(9.5f, 24f, 57.3f, 96f)) {
            val block = monolithBounds(3.7f, 12.5f, cell)
            val next = monolithBounds(3.7f + cell, 12.5f + cell, cell)
            assertEquals(cell * .02f, next.left - block.right, .0001f)
            assertEquals(cell * .02f, next.top - block.bottom, .0001f)
            assertEquals(3.7f + cell / 2, block.center.x, .0001f)
            assertEquals(12.5f + cell / 2, block.center.y, .0001f)
        }
    }
}
