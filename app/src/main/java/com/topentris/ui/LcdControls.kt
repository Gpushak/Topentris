package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.topentris.R
import kotlin.math.*

internal enum class Glyph(vararg val bits: Int) {
    LEFT(8, 16, 32, 127, 32, 16, 8),
    RIGHT(8, 4, 2, 127, 2, 4, 8),
    DOWN(8, 8, 8, 73, 42, 28, 8),
    DROP(34, 20, 8, 34, 20, 8, 0, 127),
    CCW(16, 32, 126, 33, 17, 2, 28),
    CW(4, 2, 63, 66, 68, 32, 28),
    HOLD(62, 34, 34, 62, 65, 65, 127),
    PAUSE(54, 54, 54, 54, 54, 54, 54),
    PLAY(64, 112, 124, 127, 124, 112, 64),
    NEXT(65, 97, 113, 121, 113, 97, 65),
    PREV(65, 67, 71, 79, 71, 67, 65),
    MUSIC(31, 17, 17, 17, 115, 119, 6),
    GEAR(8, 62, 119, 99, 119, 62, 8),
    TEE(127, 127, 28, 28, 28, 28, 28),
    INFO(8, 0, 24, 8, 8, 8, 28),
    CUP(62, 127, 107, 62, 28, 8, 62)
}

internal fun menuGlyph(label: String) = when (label) {
    "Продолжить" -> Glyph.NEXT
    "Новая игра" -> Glyph.TEE
    "Музыкальная библиотека" -> Glyph.MUSIC
    "Настройки" -> Glyph.GEAR
    "Рекорды" -> Glyph.CUP
    else -> null
}

internal fun keyGlyph(kind: GameKeyKind) = when (kind) {
    GameKeyKind.ROTATE_LEFT -> Glyph.CCW
    GameKeyKind.ROTATE_RIGHT -> Glyph.CW
    GameKeyKind.LEFT -> Glyph.LEFT
    GameKeyKind.RIGHT -> Glyph.RIGHT
    GameKeyKind.DOWN -> Glyph.DOWN
    GameKeyKind.DROP -> Glyph.DROP
    GameKeyKind.HOLD -> Glyph.HOLD
    GameKeyKind.PAUSE -> Glyph.PAUSE
}

internal fun DrawScope.pixelGlyph(glyph: Glyph, color: Color) {
    val unit = floor(size.minDimension / 8).coerceAtLeast(1f)
    val left = round((size.width - unit * 7) / 2)
    val top = round((size.height - unit * glyph.bits.size) / 2)
    glyph.bits.forEachIndexed { y, row ->
        for (x in 0..6) if (row and (64 shr x) != 0)
            drawRect(color, Offset(left + unit*x, top + unit*y), Size(unit, unit))
    }
}

@Composable
internal fun PixelIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) { pixelGlyph(glyph, color) }
}

@Composable
internal fun PlayerIcon(id: Int, label: String) {
    if (!LocalVisuals.current.lcd) {
        Icon(painterResource(id), label)
        return
    }
    val glyph = when (id) {
        R.drawable.ic_track_previous -> Glyph.PREV
        R.drawable.ic_track_next -> Glyph.NEXT
        R.drawable.ic_track_pause -> Glyph.PAUSE
        else -> Glyph.PLAY
    }
    PixelIcon(glyph, LocalContentColor.current, Modifier.semantics { contentDescription = label })
}

// Material retains touch, keyboard and accessibility behaviour, including continuous seeking.
internal fun DrawScope.digitalTrack(v: Visuals, ratio: Float, enabled: Boolean = true) {
    val start = Offset(10.dp.toPx(), center.y)
    val end = Offset(size.width - start.x, center.y)
    val thumb = start + (end - start) * ratio
    drawLine(v.edge, start, end, 2.dp.toPx())
    if (enabled) {
        drawLine(v.text, start, thumb, 2.dp.toPx())
        drawCircle(v.text.copy(alpha = .15f), 8.dp.toPx(), thumb)
        drawCircle(v.text, 5.dp.toPx(), thumb)
    }
}

@Composable
internal fun ThemedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val v = LocalVisuals.current
    val track = if (!v.lcd) modifier.drawWithContent {
        val range = valueRange.endInclusive - valueRange.start
        val ratio = if (range > 0) ((value - valueRange.start) / range).coerceIn(0f, 1f) else 0f
        if (v.digital) digitalTrack(v, ratio, enabled) else {
            val inset = 12.dp.toPx().coerceAtMost(center.x)
            val start = Offset(inset, center.y)
            val end = Offset(size.width - inset, center.y)
            val thumb = start + (end - start) * ratio
            drawLine(v.edge, start, end, 4.dp.toPx(), StrokeCap.Round)
            if (enabled) {
                drawLine(v.accent, start, thumb, 4.dp.toPx(), StrokeCap.Round)
                drawCircle(v.accent, 6.dp.toPx(), thumb)
            }
        }
    } else modifier.drawWithContent {
        val ratio = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f,1f)
        val count = (size.width / 7.dp.toPx()).toInt().coerceAtLeast(1)
        val step = size.width / count
        val h = (if (onValueChangeFinished == null) 11.dp else 6.dp).toPx()
        for (i in 0 until count) {
            drawRect(if (enabled && i < count * ratio) v.accent else v.edge,
                Offset(i * step, center.y - h/2), Size(step * .76f, h))
        }
        val w = 6.dp.toPx()
        if (enabled) drawRect(v.text, Offset((size.width-w)*ratio, center.y-h/2-w/2), Size(w,h+w))
    }
    Slider(value, onValueChange, track, enabled, valueRange, steps = steps,
        interactionSource = interactionSource, onValueChangeFinished = onValueChangeFinished)
}

@Composable
internal fun MiniMeter(playing: Boolean) {
    val music = LocalLcdMusic.current
    val v = LocalVisuals.current
    BoxWithConstraints(Modifier.fillMaxWidth(.28f)) {
        val count = if (maxWidth < 60.dp) 7 else 12
        Canvas(Modifier.fillMaxWidth().height(28.dp).padding(start = 6.dp)) {
            val pulse = if (playing) music?.meter else null
            val step = size.width / count
            for (i in 0 until count) {
                val level = if (pulse == null) 1 else 1 + (pulse.power * 5 *
                    (.65f + .35f * sin(i * 1.3f + pulse.time * 5))).roundToInt()
                for (j in 0 until level) drawRect(v.accent, Offset(i*step, size.height-(j+1)*size.height/6),
                    Size(step*.72f, size.height/9))
            }
        }
    }
}
