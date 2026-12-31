package com.topentris.ui

import com.topentris.game.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class VoidFinaleTest {
    private val rules = GameConfig.author()

    @Test
    fun lockAboveTheRimUsesSpiralInEveryMode() {
        for (engine in listOf(
            GameEngine(rules),
            GameEngine(rules, zenFallMs = 500),
            GameEngine(rules, blitzSpeed = 2),
            GameEngine(rules, survival = true),
        )) {
            engine.debugPiece(Piece.O, 0, 4, 0)
            engine.debugFill(4, 2)
            val blocked = engine.frame(1.0, FrameInput(hardDrop = true))
            assertEquals(PlayState.PLAYING, blocked.state)
            assertTrue(blocked.active.all { it.y < 0 })
            val end = engine.frame(1.0, FrameInput(hardDrop = true))
            assertEquals(PlayState.GAME_OVER, end.state)
            assertNull(engine.fatalRise)
            val motion = VoidFinaleMotion(end, engine.fatalRise)
            assertFalse(motion.breach)
            assertEquals(5, motion.tiles.size)
            for (tile in motion.tiles) {
                assertEquals(0f, tile.position(tile.end).getDistance(), .001f)
            }
        }
    }

    @Test
    fun aWaveDoesNotFlattenTheActivePieceAgainstTheCeiling() {
        val engine = GameEngine(rules, survival = true)
        engine.debugPiece(Piece.O, 0, 0, 0)
        engine.debugFill(4, 1)
        val motion = VoidFinaleMotion(engine.snapshot(), GameEngine.FatalRise(2))
        val active = motion.tiles.filter { it.type == Piece.O }
        assertEquals(4, active.map { it.position(0f) }.distinct().size)
    }

    @Test
    fun restoredFatalWaveDoesNotChangeFinalScoreOrGrid() {
        val saved = GameEngine(rules, survival = true).capture().copy(
            survival = SurvivalProgress(179999.0, 180000.0, 2),
        )
        val engine = GameEngine(rules, restored = MatchSave.decode(saved.encode())!!)
        engine.debugFill(0, 1)
        val before = engine.snapshot()
        val end = engine.frame(1.0)
        assertEquals(PlayState.GAME_OVER, end.state)
        assertEquals(GameEngine.FatalRise(2), engine.fatalRise)
        val motion = VoidFinaleMotion(end, engine.fatalRise)
        assertTrue(motion.breach)
        assertEquals(18, motion.tiles.count { it.type == Piece.GARBAGE })
        assertEquals(1 + end.active.count { it.y >= 0 } + 18, motion.tiles.size)
        assertEquals(before.cells, end.cells)
        val later = engine.frame(motion.duration * 1000.0)
        assertEquals(end.survival, later.survival)
        assertEquals(before.score, later.score)
    }

    @Test
    fun aWaveAlreadyOnTheBoardIsDrawnOnlyOnce() {
        val engine = GameEngine(rules, survival = true)
        engine.debugPiece(Piece.O, 0, 0, 0)
        for (x in 1 until COLS) engine.debugFill(x, ROWS - 1, Piece.GARBAGE)
        val motion = VoidFinaleMotion(engine.snapshot(), GameEngine.FatalRise(1, alreadyInserted = true))
        val garbage = motion.tiles.filter { it.type == Piece.GARBAGE }
        assertEquals(COLS - 1, garbage.size)
        assertTrue(garbage.all { it.position(-motion.lead).y == ROWS + .5f })
    }

    @Test
    fun allTilesPassThroughTheHoleIncludingCornerAndGarbageCells() {
        for (peak in listOf(0, 4, 9)) {
            val engine = GameEngine(rules, survival = true)
            engine.debugFill(peak, 0)
            for (y in 2 until ROWS) for (x in 0 until COLS) if (x != 5) engine.debugFill(x, y)
            val motion = VoidFinaleMotion(engine.snapshot(), GameEngine.FatalRise(1))
            for (tile in motion.tiles) {
                val start = tile.position(-motion.lead)
                assertTrue(start.y >= .5f)
                val at = tile.position(tile.end)
                assertEquals(0f, at.y, .001f)
                assertTrue(abs(at.x - motion.mouth) < 1.4f)
                assertTrue(tile.position(motion.duration - motion.lead).y < -8f)
            }
        }
    }
}
