package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.topentris.audio.Effects

// Both continuous finales use the same foreground clock.
@Composable
internal fun FinaleCanvas(
    field: Rect, foreground: Boolean, finished: Boolean, duration: Float,
    riseCue: Float?, effects: Effects, finish: () -> Unit,
    paint: DrawScope.(Rect, Float) -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(foreground, finished) {
        if (!foreground || finished) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (elapsed < duration) {
            val now = withFrameNanos { it }
            val next = elapsed + (now - last).coerceAtMost(100_000_000L) / 1_000_000_000f
            if (riseCue != null && elapsed < riseCue && next >= riseCue) effects.playSurvivalRise()
            elapsed = next
            last = now
        }
        finish()
    }
    Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        paint(field.translate(-origin), if (finished) duration else elapsed)
    }
}
