package com.topentris.audio

import com.topentris.game.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EffectsTest {
    @Test fun eachStyleUsesItsOwnSounds() {
        assertEquals("sfx", VisualStyle.SIMPLE.sfxDirectory)
        assertEquals("sfx/retro", VisualStyle.OLIVE_LCD.sfxDirectory)
        assertEquals("sfx/void", VisualStyle.DIGITAL_VOID.sfxDirectory)
    }

    @Test fun everyStyleContainsAllFiveCues() {
        for (style in VisualStyle.entries) {
            for (cue in listOf("land", "line", "tetris", "survival-warning", "survival-rise")) {
                val asset = File("src/main/assets/${style.sfxDirectory}/$cue.ogg")
                assertTrue(asset.path, asset.isFile && asset.length() > 0)
            }
        }
    }
}
