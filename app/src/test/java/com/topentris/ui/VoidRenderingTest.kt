package com.topentris.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import com.topentris.game.VoidQuality
import com.topentris.game.VoidTransparency
import com.topentris.game.Settings
import org.junit.Assert.*
import org.junit.Test

class VoidRenderingTest {
    @Test fun transparencyPreservesOriginalFieldAndSupportsBothExtremes() {
        fun field(percent: Int) = Color.Black.copy(alpha = VoidTransparency.alpha(percent))
        assertEquals(Color(0xD9000000), field(Settings().voidFieldTransparency))
        assertEquals(Color.Black, field(0))
        assertEquals(Color.Transparent, field(100))
        assertEquals(field(0), field(-1))
        assertEquals(field(100), field(101))
    }

    @Test fun profilesPreserveApproximateLightBeforeClipping() {
        for (profile in VoidQuality.entries) {
            val area = profile.stars * profile.sizeScale * profile.sizeScale
            val relativeLight = area * profile.glowGain / VoidQuality.MAXIMUM.stars
            assertEquals(profile.name, 1f, relativeLight, .08f)
        }
    }

    @Test fun panelSnapshotsStayStableAcrossLayoutChanges() {
        val world = VoidWorld()
        val panel = GlassBounds(Rect(0f, 0f, 80f, 50f), 10f)
        world.updatePanel(1, panel)
        val snapshot = world.panels()
        world.previewingField = true
        assertTrue(world.panels().isEmpty())
        world.previewingField = false
        assertSame(snapshot, world.panels())
        world.updatePanel(1, panel.copy())
        assertSame(snapshot, world.panels())
        world.updatePanel(1, panel.copy(radius = 15f))
        assertEquals(15f, world.panels().single().radius, 0f)
        world.updatePanel(1, null)
        assertTrue(world.panels().isEmpty())
        assertEquals(listOf(panel), snapshot)
    }

    @Test fun tileGradientFollowsMovementAndBeat() {
        val cache = TileGradient()
        fun get(y: Float = 0f, size: Float = 20f, color: Color = Color.Red, light: Color = Color.White) =
            cache.get(Offset(0f, y), size, color, light)
        val initial = get()
        assertSame(initial, get())
        val moved = get(y = 1f)
        assertNotSame(initial, moved)
        val pulse = get(y = 1f, light = Color.Yellow)
        assertNotSame(moved, pulse)
        assertSame(pulse, get(y = 1f, light = Color.Yellow))
        assertNotSame(get(), get(size = 22f))
        assertNotSame(get(), get(color = Color.Blue))
    }
}
