package com.topentris.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurvivalTest {
    private val rules = GameConfig.author()

    @Test
    fun aRowPushesTheStackUpAndLeavesExactlyOneGap() {
        val engine = GameEngine(rules, nextInt = { minOf(3, it - 1) }, survival = true)
        engine.debugFill(0, ROWS - 1, Piece.J)

        engine.frame(SURVIVAL_FIRST_WAVE_MS - 1.0, FrameInput(hardDrop = true))
        assertEquals(0, engine.snapshot().cells.count { it == Piece.GARBAGE })

        val snapshot = engine.frame(1.0)
        assertEquals(SurvivalRise(30_000.0, 1), snapshot.survivalRise)
        assertEquals(Piece.J, snapshot.cellAt(0, ROWS - 2))
        assertEquals(COLS - 1, (0 until COLS).count { snapshot.cellAt(it, ROWS - 1) == Piece.GARBAGE })
        assertNull(snapshot.cellAt(3, ROWS - 1))
    }

    @Test
    fun pausingAndRestoringKeepTheTimerAndGrayCells() {
        val starting = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(elapsedMs = SURVIVAL_FIRST_WAVE_MS - 10.0),
        )
        val engine = GameEngine(rules, nextInt = { 0 }, restored = starting)
        engine.pause()
        engine.frame(5000.0)
        val paused = MatchSave.decode(engine.capture().encode())!!
        assertEquals(GameMode.SURVIVAL, paused.mode)
        assertEquals(starting.survival, paused.survival)

        val continued = GameEngine(rules, nextInt = { 0 }, restored = paused)
        continued.resume()
        continued.frame(10.0)
        val saved = MatchSave.decode(continued.capture().encode())!!
        val board = GameEngine(rules, restored = saved).snapshot()
        assertEquals(COLS - 1, board.cells.count { it == Piece.GARBAGE })
        assertEquals(30_000.0, saved.survival!!.elapsedMs, 0.0)
        assertEquals(60_000.0, saved.survival.waveAtMs, 0.0)
    }

    @Test
    fun fillingTheGapClearsTheRow() {
        val starting = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(elapsedMs = SURVIVAL_FIRST_WAVE_MS - 1.0),
        )
        val engine = GameEngine(rules, nextInt = { minOf(3, it - 1) }, restored = starting)
        engine.frame(1.0)
        engine.debugPiece(Piece.I, rotation = 1, x = 1, y = 10)
        val cleared = engine.frame(0.0, FrameInput(hardDrop = true))
        assertEquals(1, cleared.lines)
        assertEquals(0, cleared.cells.count { it == Piece.GARBAGE })
    }

    @Test
    fun theRiseEndsTheGameWhenTheStackReachesTheTop() {
        val starting = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(elapsedMs = SURVIVAL_FIRST_WAVE_MS - 1.0),
        )
        val engine = GameEngine(rules, restored = starting)
        engine.debugFill(0, 0)
        assertEquals(PlayState.GAME_OVER, engine.frame(1.0).state)
    }

    @Test
    fun speedRemainsHalfASecondWhenTheLevelRises() {
        val starting = GameEngine(rules, survival = true).capture().copy(level = 12)
        val engine = GameEngine(rules, restored = starting)
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 5)

        assertEquals(5, engine.frame(499.0).active.minOf { it.y })
        assertEquals(6, engine.frame(1.0).active.minOf { it.y })
    }

    @Test
    fun waveIntervalsAndLimitsFollowActiveTime() {
        assertEquals(60_000.0, nextSurvivalWaveAt(30_000.0), 0.0)
        assertEquals(87_500.0, nextSurvivalWaveAt(60_000.0), 0.0)
        assertEquals(122_500.0, nextSurvivalWaveAt(97_500.0), 0.0)
        assertEquals(480_000.0, nextSurvivalWaveAt(469_000.0), 0.0)
        assertEquals(490_000.0, nextSurvivalWaveAt(480_000.0), 0.0)
        assertEquals(610_000.0, nextSurvivalWaveAt(600_000.0), 0.0)
        assertEquals(1, survivalMaxRows(179_999.0))
        assertEquals(2, survivalMaxRows(180_000.0))
        assertEquals(3, survivalMaxRows(360_000.0))
        assertEquals(10, survivalMaxRows(1_620_000.0))
    }

    @Test
    fun everyRowInAWaveHasTheSameSingleGap() {
        for (rows in listOf(3, 10)) {
            val deadline = (rows - 1) * SURVIVAL_ROW_LIMIT_STEP_MS.toDouble()
            val save = GameEngine(rules, survival = true).capture().copy(
                survival = SurvivalProgress(elapsedMs = deadline - 1, waveAtMs = deadline, waveRows = rows),
            )
            val engine = GameEngine(rules, nextInt = { minOf(3, it - 1) }, restored = save)
            val result = engine.frame(1.0)
            for (row in (ROWS - rows) until ROWS) {
                val gaps = (0 until COLS).filter { result.cellAt(it, row) == null }
                assertEquals(listOf(3), gaps)
                assertEquals(COLS - 1, (0 until COLS).count { result.cellAt(it, row) == Piece.GARBAGE })
            }
        }
    }

    @Test
    fun clearingTwoLinesAtTheDeadlineCancelsTheWave() {
        val start = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(elapsedMs = SURVIVAL_FIRST_WAVE_MS - 1.0),
        )
        val engine = GameEngine(rules, nextInt = { 0 }, restored = start)
        for (row in 18..19) {
            for (column in 0 until COLS) if (column != 3) engine.debugFill(column, row)
        }
        engine.debugPiece(Piece.I, rotation = 1, x = 1, y = 10)
        val result = engine.frame(1.0, FrameInput(hardDrop = true))
        assertEquals(2, result.lines)
        assertEquals(0, result.cells.count { it == Piece.GARBAGE })
        assertNull(result.survivalRise)
        assertEquals(0, result.survival!!.cancelledRows)
        assertEquals(60_000.0, result.survival.waveAtMs, 0.0)
    }

    @Test
    fun twoFlashesLeadUpToTheDeadlineAndTheThirdRequiresAnActualRise() {
        val noRise = SURVIVAL_FLASH_MS
        val base = SurvivalProgress()
        assertEquals(0f, survivalFlashStrength(base.copy(elapsedMs = 28_800.0), noRise, true))
        assertTrue(survivalFlashStrength(base.copy(elapsedMs = 29_030.0), noRise, true) > 0.9f)
        assertEquals(0f, survivalFlashStrength(base.copy(elapsedMs = 29_390.0), noRise, true))
        assertTrue(survivalFlashStrength(base.copy(elapsedMs = 29_610.0), noRise, true) > 0.9f)

        val next = base.copy(elapsedMs = 30_000.0, waveAtMs = 60_000.0)
        assertEquals(0f, survivalFlashStrength(next, noRise, true))
        assertTrue(survivalFlashStrength(next, 190.0, true) > 0.9f)
        assertEquals(0f, survivalFlashStrength(next, SURVIVAL_FLASH_MS, true))
        assertEquals(0.48f, survivalFlashStrength(next, 190.0, false))
    }

    @Test
    fun eachWarningSoundsOnlyWhenItsFlashBegins() {
        val beforeFirst = SurvivalProgress(elapsedMs = 28_839.0)
        val first = beforeFirst.copy(elapsedMs = 28_840.0)
        val beforeSecond = first.copy(elapsedMs = 29_419.0)
        val second = first.copy(elapsedMs = 29_420.0)

        assertTrue(first.warningFlashStartedSince(beforeFirst))
        assertFalse(first.warningFlashStartedSince(first))
        assertFalse(beforeSecond.warningFlashStartedSince(first))
        assertTrue(second.warningFlashStartedSince(beforeSecond))
        assertFalse(second.copy(elapsedMs = 29_421.0).warningFlashStartedSince(second))
        assertFalse(second.copy(elapsedMs = 30_000.0).warningFlashStartedSince(beforeSecond))
        assertFalse(second.copy(waveAtMs = 60_000.0).warningFlashStartedSince(beforeSecond))
        assertFalse(second.copy(cancelledRows = 1).warningFlashStartedSince(beforeSecond))
    }

    @Test
    fun cancellingThePendingRowsExtinguishesAFlashAlreadyInProgress() {
        val base = SurvivalProgress(elapsedMs = 29_030.0)
        val save = GameEngine(rules, survival = true).capture().copy(survival = base)
        val engine = GameEngine(rules, restored = save)
        for (row in 18..19) {
            for (column in 0 until COLS) if (column != 3) engine.debugFill(column, row)
        }
        engine.debugPiece(Piece.I, rotation = 1, x = 1, y = 10)
        assertTrue(survivalFlashStrength(base, SURVIVAL_FLASH_MS, true) > 0.9f)
        val afterClear = engine.frame(0.0, FrameInput(hardDrop = true))
        assertEquals(0, afterClear.survival!!.pendingRows)
        assertEquals(0f, survivalFlashStrength(afterClear.survival, SURVIVAL_FLASH_MS, true))
        assertNull(engine.frame(970.0).survivalRise)
    }

    @Test
    fun earnedCancellationsAccumulateExpireAndSurviveSaving() {
        val progress = SurvivalProgress(540_000.0, 545_000.0, waveRows = 4)
            .reward(lines = 2, spin = true)
            .reward(lines = 2, spin = false)
        assertEquals(1, progress.pendingRows)
        val saved = GameEngine(rules, survival = true).capture().copy(survival = progress)
        assertEquals(progress, MatchSave.decode(saved.encode())!!.survival)
        val following = progress.reward(lines = 4, spin = false).planNextWave { it - 1 }
        assertEquals(4, following.waveRows)
        assertEquals(0, following.cancelledRows)
    }

    @Test
    fun aLegacyGameKeepsTheBoardAndScoreButStartsAnUnrankedClock() {
        val previous = GameEngine(GameConfig.nes())
        previous.debugFill(1, ROWS - 1, Piece.GARBAGE)
        val base = previous.capture().copy(score = 420, lines = 12)
        val legacy = base.encode().lines().toMutableList()
        legacy[3] += ",,17000.0"

        val migrated = MatchSave.decode(legacy.joinToString("\n"))!!
        assertEquals(base.grid, migrated.grid)
        assertEquals(420, migrated.score)
        assertEquals(GameConfig.author(), migrated.rules)
        assertEquals(2, migrated.level)
        assertEquals(0.0, migrated.survival!!.elapsedMs, 0.0)
        assertFalse(migrated.survival.ranked)
        assertFalse(MatchSave.decode(migrated.encode())!!.survival!!.ranked)
    }
}
