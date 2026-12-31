package com.topentris.game

import org.junit.Assert.*
import org.junit.Test

class MatchStatsTest {
    private val rules = GameConfig.author()
    private val drop = FrameInput(hardDrop = true)

    @Test
    fun clocksResumeWithFractionalTimeAndStopAtGameOver() {
        for (engine in listOf(GameEngine(rules), GameEngine(rules, survival = true),
            GameEngine(rules, zenFallMs = 650), GameEngine(rules, blitzSpeed = 2))) {
            engine.frame(999.75)
            engine.pause()
            engine.frame(5000.0)
            val saved = MatchSave.decode(engine.capture().encode())!!
            assertEquals(999.75, saved.elapsedMs, 0.0)
            val resumed = GameEngine(saved.rules, restored = saved)
            resumed.frame(3000.0)
            resumed.resume()
            assertEquals(1000L, resumed.frame(.25).elapsedMs)
            resumed.debugFill(4, 0)
            resumed.debugPiece(Piece.O, 0, 4, -2)
            val end = resumed.frame(125.0, drop)
            assertEquals(PlayState.GAME_OVER, end.state)
            assertEquals(0, end.stats.pieces)
            assertEquals(1125L, end.elapsedMs)
            assertEquals(end.elapsedMs, resumed.frame(9000.0).elapsedMs)
            end.survival?.let { assertEquals(end.elapsedMs, it.elapsedMs.toLong()) }
        }
    }

    @Test
    fun trainingTimesEachAttempt() {
        val puzzle = TrainingStage(TrainingKind.entries.first()).puzzle()
        val engine = GameEngine(rules, training = puzzle)
        assertEquals(1000L, engine.frame(1000.0).elapsedMs)
        assertEquals(0L, GameEngine(rules, training = puzzle).snapshot().elapsedMs)
    }

    @Test
    fun countsPlacementsAndConsecutiveClearsAcrossSave() {
        fun four(engine: GameEngine) {
            for (row in 16..19) for (x in 0 until COLS) if (x != 2) engine.debugFill(x, row)
            engine.debugPiece(Piece.I, 1, 0, 16)
            engine.frame(10.0, drop)
        }
        val original = GameEngine(rules)
        original.frame(20.0, FrameInput(hold = true))
        assertEquals(0, original.snapshot().stats.pieces)
        four(original)
        val saved = MatchSave.decode(original.capture().encode())!!
        val resumed = GameEngine(rules, restored = saved)
        four(resumed)
        assertEquals(MatchStats(pieces = 2, tetrises = 2, bestStreak = 2), resumed.snapshot().stats)
        val after = resumed.frame(50.0, drop)
        assertEquals(MatchStats(pieces = 3, tetrises = 2, bestStreak = 2), after.stats)
        assertEquals(after.stats, resumed.frame(1.0).stats)
    }

    @Test
    fun spinWithoutAClearCountsOnce() {
        val engine = GameEngine(GameConfig.guideline())
        engine.debugFill(0, 17)
        engine.debugFill(2, 17)
        engine.debugFill(0, 19)
        engine.debugPiece(Piece.T, 3, 0, 17)
        engine.frame(0.0, FrameInput(rotateCw = true))
        assertEquals(MatchStats(pieces = 1, tSpins = 1), engine.frame(500.0).stats)
    }

    @Test
    fun versionOneKeepsTheBoardAndExistingSurvivalTime() {
        for (survival in listOf(false, true)) {
            val engine = GameEngine(rules, survival = survival)
            engine.frame(1700.0, drop)
            val original = engine.capture()
            val old = original.encode().lines().toMutableList()
            old[0] = "1"
            old.removeAt(10)
            val saved = MatchSave.decode(old.joinToString("\n"))!!
            assertEquals(original.grid, saved.grid)
            assertEquals(original.score, saved.score)
            assertEquals(if (survival) 1700.0 else 0.0, saved.elapsedMs, 0.0)
            assertEquals(MatchStats(partial = true), saved.stats)
            assertEquals(saved, MatchSave.decode(saved.encode()))
        }
    }
}
