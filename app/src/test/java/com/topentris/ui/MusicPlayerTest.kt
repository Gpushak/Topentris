package com.topentris.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MusicPlayerTest {
    @Test
    fun trackTitlesUseTheNamesFromAllSoundtracks() {
        assertEquals("Hawker's song", trackTitle("music/01-hawker-s-song.ogg"))
        assertEquals("The death of god's will", trackTitle("ultrakill/the-death-of-god-s-will.mp3"))
        assertEquals("Ultimate Overload", trackTitle("techno/Ultimate Overload.mp3"))
        assertEquals("Connor Engstrom - Heavy Russian Blocks", trackTitle("prikol/MetalOst/Connor Engstrom - Heavy Russian Blocks.mp3"))
    }
}
