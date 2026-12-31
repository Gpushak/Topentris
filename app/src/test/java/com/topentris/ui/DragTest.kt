package com.topentris.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DragTest {
    @Test
    fun upwardSwipeCanReachHoldAcrossSeveralPointerEvents() {
        val path = listOf(-3f, -10f, -19f, -24f)
        assertEquals(
            listOf(SwipeStart.WAIT, SwipeStart.UP, SwipeStart.UP, SwipeStart.HOLD),
            path.map { dy -> swipeStart(2f, dy, slop = 8f, holdEnabled = true) },
        )
        assertEquals(SwipeStart.DRAG, swipeStart(41f, -30f, 8f, true))
        assertEquals(SwipeStart.DRAG, swipeStart(0f, 30f, 8f, true))
        assertEquals(SwipeStart.DRAG, swipeStart(0f, -30f, 8f, false))
    }

    @Test
    fun horizontalSensitivityScalesBothDirectionsAndClampsAtWalls() {
        assertEquals(5, relativeDragColumn(4, 80f, 40f, 50))
        assertEquals(3, relativeDragColumn(4, -80f, 40f, 50))
        assertEquals(8, relativeDragColumn(4, 80f, 40f, 200))
        assertEquals(0, relativeDragColumn(4, -80f, 40f, 200))
        assertEquals(9, relativeDragColumn(8, 80f, 40f, 200))
    }

    @Test
    fun horizontalDragKeepsThePieceAndFollowsTheSwipe() {
        val cell = 40f
        assertEquals(4, relativeDragColumn(anchor = 4, travelPx = 0f, cellPx = cell))
        assertEquals(4, relativeDragColumn(anchor = 4, travelPx = 12f, cellPx = cell))
        assertEquals(6, relativeDragColumn(anchor = 4, travelPx = 80f, cellPx = cell))
        assertEquals(2, relativeDragColumn(anchor = 4, travelPx = -80f, cellPx = cell))
    }

    @Test
    fun dragStopsAtTheWall() {
        assertEquals(0, relativeDragColumn(anchor = 1, travelPx = -200f, cellPx = 40f))
        assertEquals(9, relativeDragColumn(anchor = 8, travelPx = 200f, cellPx = 40f))
    }

    @Test
    fun slowSwipeEarnsOneCellPerCellOfTravel() {
        assertEquals(0, softDropCells(downPx = 39f, cellPx = 40f))
        assertEquals(1, softDropCells(downPx = 40f, cellPx = 40f))
        assertEquals(2, softDropCells(downPx = 90f, cellPx = 40f))
    }

    @Test
    fun downwardSwipeDropsTheSidewaysWobble() {
        val aim = SidewaysIntent(windowPx = 18f)
        aim.sample(18f, 220f)
        assertEquals(0f, aim.travel, 0.01f)
        val shaky = SidewaysIntent(windowPx = 18f)
        repeat(20) { shaky.sample(3f, 14f) }
        assertEquals(0f, shaky.travel, 0.01f)
    }

    @Test
    fun sidewaysTuckWhileFallingStillMovesThePiece() {
        val aim = SidewaysIntent(windowPx = 18f)
        aim.sample(4f, 160f)
        aim.sample(40f, 6f)
        aim.sample(36f, 4f)
        assertEquals(76f, aim.travel, 0.01f)
        assertEquals(6, relativeDragColumn(anchor = 4, travelPx = aim.travel, cellPx = 40f))
    }

    @Test
    fun aSmallSidewaysArcDuringADropDoesNotMoveThePiece() {
        val cell = 40f
        assertEquals(0f, committedSideTravel(aimedPx = 40f, travelX = 40f, travelY = 220f, cellPx = cell), 0.01f)
        assertEquals(4, relativeDragColumn(4, committedSideTravel(40f, 40f, 220f, cell), cell))
        assertEquals(80f, committedSideTravel(aimedPx = 80f, travelX = 80f, travelY = 220f, cellPx = cell), 0.01f)
        assertEquals(80f, committedSideTravel(aimedPx = 80f, travelX = 80f, travelY = 10f, cellPx = cell), 0.01f)
    }

    @Test
    fun horizontalSwipeStillFollowsTheFinger() {
        val aim = SidewaysIntent(windowPx = 18f)
        aim.sample(30f, 4f)
        aim.sample(50f, 6f)
        assertEquals(80f, aim.travel, 0.01f)
        assertEquals(6, relativeDragColumn(anchor = 4, travelPx = aim.travel, cellPx = 40f))
    }

    @Test
    fun shortMotionStaysSoftButAQuickStraightSwipeDropsOnRelease() {
        assertEquals(false, DownwardFlick(40f, 0L).released(0f, 35f, 40L))
        assertEquals(true, DownwardFlick(40f, 0L).released(3f, 37f, 75L))
        val flick = DownwardFlick(40f, 0L)
        flick.sample(6f, 30f, 27L)
        flick.sample(9f, 76f, 63L)
        assertEquals(true, flick.released(9f, 84f, 83L))
    }

    @Test
    fun sensitivityAdjustsBothDistanceAndSpeed() {
        assertEquals(false, DownwardFlick(40f, 0L, 1).released(0f, 40f, 45L))
        assertEquals(true, DownwardFlick(40f, 0L, 5).released(0f, 40f, 45L))
        assertEquals(false, DownwardFlick(40f, 0L, 5).released(0f, 40f, 105L))
        assertEquals(true, DownwardFlick(40f, 0L, 10).released(0f, 40f, 105L))
        assertEquals(true, DownwardFlick(40f, 0L, 10).released(0f, 28f, 65L))
        assertEquals(true, DownwardFlick(40f, 0L, 1).released(0f, 60f, 70L))
    }

    @Test
    fun evenHighSensitivityRejectsSlowOrHorizontalStarts() {
        val slow = DownwardFlick(40f, 0L, 10)
        slow.sample(0f, 14f, 60L)
        assertEquals(false, slow.released(0f, 88f, 95L))
        val sideways = DownwardFlick(40f, 0L, 10)
        sideways.sample(14f, 3f, 20L)
        assertEquals(false, sideways.released(0f, 55f, 75L))
    }

    @Test
    fun speedSpikeAtTheEndOfASoftDropDoesNotLockThePiece() {
        val drag = DownwardFlick(40f, 0L)
        drag.sample(1f, 10f, 25L)
        drag.sample(2f, 20f, 65L)
        drag.sample(1f, 105f, 106L)
        assertEquals(false, drag.released(1f, 107f, 115L))
    }

    @Test
    fun steeringSidewaysCannotBecomeAFlickEvenWhenTheFingerReturnsToTheStartingColumn() {
        val drag = DownwardFlick(40f, 0L)
        drag.sample(42f, 25f, 30L)
        drag.sample(18f, 75f, 65L)
        assertEquals(false, drag.released(0f, 110f, 83L))
    }

    @Test
    fun pausingBeforeReleaseDoesNotLockThePiece() {
        val drag = DownwardFlick(40f, 0L)
        drag.sample(2f, 90f, 55L)
        assertEquals(false, drag.released(2f, 91f, 110L))
    }

    @Test
    fun tapOnTheLeftTurnsTheOtherWay() {
        assertEquals(false, tapIsClockwise(x = 10f, mid = 40f, split = true))
        assertEquals(true, tapIsClockwise(x = 40f, mid = 40f, split = true))
        assertEquals(true, tapIsClockwise(x = 10f, mid = 40f, split = false))
    }
}
