package com.topentris.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MatchSaveTest {
    @Test
    fun periodicResumesKeepTheSameMatchAcrossModesAndPresets() {
        for (mode in GameMode.entries) {
            val presets = if (mode == GameMode.SURVIVAL) listOf(Preset.AUTHOR) else Preset.builtIns
            for (preset in presets) {
                val rules = GameConfig.of(preset)
                val input = Random(37)
                fun start(random: Random) = GameEngine(
                    rules, nextInt = random::nextInt,
                    zenFallMs = 450.takeIf { mode == GameMode.ZEN },
                    blitzSpeed = 5.takeIf { mode == GameMode.BLITZ },
                    survival = mode == GameMode.SURVIVAL,
                )
                val continuous = start(Random(91))
                val random = Random(91)
                var resumed = start(random)
                for (frame in 1..600) {
                    val action = FrameInput(
                        rotateCw = input.nextInt(7) == 0,
                        targetColumn = input.nextInt(COLS).takeIf { frame % 5 == 0 },
                        softDrop = frame % 4 != 0,
                        hardDrop = frame % 26 == 0,
                        hold = frame % 31 == 0,
                    )
                    val dt = input.nextDouble(10.0, 100.0)
                    val expected = continuous.frame(dt, action)
                    val actual = resumed.frame(dt, action)
                    val step = "$mode / $preset / $frame"
                    assertEquals(step, expected.cells, actual.cells)
                    assertEquals(step, expected.active, actual.active)
                    assertEquals(step, expected.stats, actual.stats)
                    assertEquals(step, expected.score, actual.score)
                    assertEquals(step, expected.state, actual.state)
                    if (expected.state == PlayState.GAME_OVER) break
                    if (frame % 43 == 0) {
                        resumed.pause()
                        resumed.frame(10_000.0, action)
                        val saved = requireNotNull(MatchSave.decode(resumed.capture().encode())) { step }
                        assertEquals(step, mode, saved.mode)
                        resumed = GameEngine(saved.rules, nextInt = random::nextInt, restored = saved)
                        resumed.resume()
                        assertEquals(step, continuous.capture(), resumed.capture())
                    }
                }
            }
        }
    }

    @Test
    fun damagedBoardsAndTimersCannotBeOfferedForResume() {
        val saved = GameEngine(GameConfig.author()).capture()
        val damaged = saved.grid.toMutableList().apply { this[9] = "?".padEnd(COLS, '.') }
        assertNull(MatchSave.decode(saved.copy(grid = damaged).encode()))
        assertNull(MatchSave.decode(saved.copy(active = saved.active!!.copy(x = COLS)).encode()))
        assertNull(MatchSave.decode(saved.copy(active = null).encode()))
        assertNull(MatchSave.decode(saved.copy(rules = saved.rules.copy(queueSize = Int.MAX_VALUE)).encode()))
        assertNull(MatchSave.decode(saved.copy(dropMs = Double.NaN).encode()))
        assertNull(MatchSave.decode(saved.copy(lockMs = Double.POSITIVE_INFINITY).encode()))
        assertNull(MatchSave.decode(saved.copy(softMs = -1.0).encode()))
    }

    @Test
    fun aSavedMatchOpensOnTheSameBoard() {
        val engine = GameEngine(GameConfig.author(), nextInt = { 0 })
        engine.debugFill(0, 19, Piece.J)
        engine.debugPiece(Piece.T, rotation = 1, x = 4, y = 6)
        engine.pause()
        val saved = MatchSave.decode(engine.capture(ControlConfig(softDropMs = 99)).encode())
        assertNotNull(saved)
        val restored = GameEngine(saved!!.rules, nextInt = { 0 }, restored = saved)
        val snap = restored.snapshot()
        assertEquals(Piece.T, snap.activeType)
        assertEquals(Piece.J, snap.cellAt(0, 19))
        assertEquals(engine.snapshot().queue, snap.queue)
        assertEquals(engine.snapshot().score, snap.score)
        assertEquals(PlayState.PAUSED, snap.state)
        assertEquals(99, saved.controls.softDropMs)
    }

    @Test
    fun resumingSevenPlusXKeepsTheRemainingExtrasAcrossABagBoundary() {
        val engine = GameEngine(GameConfig.author(), nextInt = { 0 })
        val saved = MatchSave.decode(engine.capture().encode())!!
        assertEquals(Generator.BAG_PLUS_X, saved.rules.generator)
        assertEquals(4, saved.bagExtras.size)
        val resumed = GameEngine(saved.rules, nextInt = { 0 }, restored = saved)

        repeat(5) {
            val drop = FrameInput(hardDrop = true)
            engine.frame(0.0, drop)
            resumed.frame(0.0, drop)
            assertEquals(engine.capture(), resumed.capture())
        }
        assertEquals(2, resumed.capture().bagExtras.size)
    }

    @Test
    fun resumingWithNoExtrasLeftRefillsAnOrdinaryBag() {
        val endOfOpening = GameEngine(GameConfig.author(), nextInt = { 0 }).capture()
            .copy(bag = emptyList(), bagExtras = emptyList())
        val saved = MatchSave.decode(endOfOpening.encode())!!
        val resumed = GameEngine(saved.rules, nextInt = { 0 }, restored = saved)

        resumed.frame(0.0, FrameInput(hardDrop = true))

        assertEquals(6, resumed.capture().bag.size)
        assertTrue(resumed.capture().bagExtras.isEmpty())
    }

    @Test
    fun savedAuthorMatchWithRerollKeepsItsGenerator() {
        val oldRules = GameConfig.author().copy(generator = Generator.REROLL)
        val original = GameEngine(oldRules, nextInt = { 0 }).capture()

        val saved = MatchSave.decode(original.encode())!!
        val resumed = GameEngine(saved.rules, nextInt = { 0 }, restored = saved)

        assertEquals(Generator.REROLL, resumed.config.generator)
        assertEquals(original, resumed.capture())
    }

    @Test
    fun blitzSpeedSurvivesAResumeAndStaysDistinctFromZenAndClassic() {
        val encoded = GameEngine(GameConfig.author(), blitzSpeed = 4).capture().encode()
        assertEquals(13, encoded.lines()[3].split(',').size)
        val saved = MatchSave.decode(encoded)!!
        assertEquals(GameMode.BLITZ, saved.mode)
        assertEquals(4, saved.blitzSpeed)
        assertNull(saved.zenFallMs)
        assertEquals(saved, GameEngine(saved.rules, restored = saved).capture())

        val zen = MatchSave.decode(GameEngine(GameConfig.author(), zenFallMs = 500).capture().encode())!!
        assertEquals(GameMode.ZEN, zen.mode)
        assertNull(zen.blitzSpeed)
        val classic = MatchSave.decode(GameEngine(GameConfig.author()).capture().encode())!!
        assertEquals(GameMode.FREE, classic.mode)
        assertNull(classic.blitzSpeed)
    }

    @Test
    fun zenTempoAndItsElapsedFallTimeSurviveAResume() {
        val engine = GameEngine(GameConfig.author(), zenFallMs = 650)
        engine.debugPiece(Piece.O, rotation = 0, x = 4, y = 0)
        engine.frame(600.0)

        val saved = MatchSave.decode(engine.capture().encode())!!
        val restored = GameEngine(saved.rules, restored = saved)
        assertEquals(650, saved.zenFallMs)
        assertEquals(0, restored.frame(49.0).active.minOf { it.y })
        assertEquals(1, restored.frame(1.0).active.minOf { it.y })
    }

    @Test
    fun savedPrikolModeSurvivesAndOldSavesOpenInNormalMode() {
        val save = GameEngine(GameConfig.author(), nextInt = { 0 }).capture().copy(prikolMode = true)
        assertTrue(MatchSave.decode(save.encode())!!.prikolMode)

        val legacy = save.encode().lines().toMutableList()
        legacy[3] = legacy[3].substringBeforeLast(',')
        assertFalse(MatchSave.decode(legacy.joinToString("\n"))!!.prikolMode)
    }
}
