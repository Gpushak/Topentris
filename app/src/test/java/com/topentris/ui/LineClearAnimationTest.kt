package com.topentris.ui

import com.topentris.game.COLS
import com.topentris.game.ClearedRow
import com.topentris.game.Piece
import org.junit.Assert.assertEquals
import org.junit.Test

class LineClearAnimationTest {
    @Test
    fun separatedRowsSettleAtDifferentDistancesIncludingTheSpawnBuffer() {
        val row = List(COLS) { Piece.J }
        val animation = LineClearAnimation(listOf(ClearedRow(16, row), ClearedRow(18, row)), prikolMode = false)

        assertEquals(0, animation.sourceDistance(19))
        assertEquals(1, animation.sourceDistance(18))
        assertEquals(2, animation.sourceDistance(17))
        assertEquals(2, animation.sourceDistance(0))
    }

    @Test
    fun theStackSettlesDuringTheLast55Milliseconds() {
        val row = ClearedRow(19, List(COLS) { Piece.I })
        val animation = LineClearAnimation(listOf(row), prikolMode = false)

        assertEquals(215_000_000L, LINE_CLEAR_DURATION_NS)
        assertEquals(1f, animation.remainingFall(0), 0f)
        assertEquals(1f, animation.remainingFall(160_000_000L), 0f)
        assertEquals(0.25f, animation.remainingFall(187_500_000L), 0.001f)
        assertEquals(0f, animation.remainingFall(LINE_CLEAR_DURATION_NS), 0f)
    }
}
