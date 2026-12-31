package com.topentris.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.topentris.R
import kotlin.math.*

internal class LcdCities(
    val moscow: ImageBitmap,
    val volgograd: ImageBitmap,
    val petersburg: ImageBitmap,
    val flame: ImageBitmap,
    val bridge: ImageBitmap,
)

@Composable
internal fun rememberLcdCities(): LcdCities {
    val moscow = ImageBitmap.imageResource(R.drawable.lcd_moscow)
    val volgograd = ImageBitmap.imageResource(R.drawable.lcd_volgograd)
    val petersburg = ImageBitmap.imageResource(R.drawable.lcd_petersburg)
    val flame = ImageBitmap.imageResource(R.drawable.lcd_flame)
    val bridge = ImageBitmap.imageResource(R.drawable.lcd_bridge)
    return remember(moscow, volgograd, petersburg, flame, bridge) {
        LcdCities(moscow, volgograd, petersburg, flame, bridge)
    }
}

private val lamp = Color(0xFFB9D896)
private val white = Color(0xFFD5E4C9)
private val shade = Color(0xFF111A15)
private val frameSize = IntSize(216, 300)

private data class LcdWindow(val x: Int, val y: Int, val height: Int)

// The wide menu banner and the in-game panorama have independent artwork.
private val menuWindows = listOf(
    LcdWindow(12, 67, 4), LcdWindow(18, 67, 4), LcdWindow(24, 67, 4),
    LcdWindow(6, 135, 4), LcdWindow(30, 135, 4),
    LcdWindow(316, 47, 6), LcdWindow(322, 47, 6),
    LcdWindow(334, 85, 6), LcdWindow(350, 85, 6),
    LcdWindow(284, 97, 5), LcdWindow(306, 114, 6), LcdWindow(326, 127, 6),
)

private val moscowWindows = listOf(
    LcdWindow(11, 104, 7), LcdWindow(17, 104, 7), LcdWindow(23, 104, 7),
    LcdWindow(7, 196, 6), LcdWindow(27, 196, 6),
    LcdWindow(185, 120, 6), LcdWindow(193, 120, 6),
    LcdWindow(164, 167, 6), LcdWindow(172, 167, 6),
    LcdWindow(203, 158, 6), LcdWindow(211, 158, 6),
    LcdWindow(183, 189, 6), LcdWindow(193, 189, 6),
)

internal fun DrawScope.drawMoscowWindows(pulse: LcdPulse, menu: Boolean, alpha: Float = 1f) {
    val windows = if (menu) menuWindows else moscowWindows
    windows.forEachIndexed { i, w ->
        val pos = Offset(w.x.toFloat(), w.y.toFloat())
        val opening = Size(if (menu) 2f else 1f, w.height.toFloat())
        val threshold = .12f + (i * 7 % 12) * .037f
        val light = ((pulse.power - threshold) * 2.5f + .35f).coerceIn(0f, 1f)
        drawRect(shade, pos, opening, alpha * .32f)
        drawRect(lamp, pos, opening, alpha * light * .42f)
    }
}

private fun DrawScope.drawMoscow(image: ImageBitmap, pulse: LcdPulse, alpha: Float) {
    drawImage(image, dstSize = frameSize, alpha = alpha, filterQuality = FilterQuality.None)
    drawMoscowWindows(pulse, menu = false, alpha = alpha)
    lcdStar(17f, 28f, alpha * (.55f + .4f * pulse.kick), 2)
    lcdStar(65f, 109f, alpha * .55f * pulse.snare, 2)
}

private fun DrawScope.drawBridge(leaf: ImageBitmap, pulse: LcdPulse, degrees: Float, alpha: Float) {
    for (side in 0..1) {
        val sign = if (side == 0) 1f else -1f
        val hinge = if (side == 0) 31f else 185f
        translate(hinge, 162f) {
            scale(sign, 1f, Offset.Zero) {
                rotate(-degrees, Offset.Zero) {
                    drawImage(leaf, dstOffset = IntOffset(0, -4), alpha = alpha, filterQuality = FilterQuality.None)
                    for (x in 0..70 step 7) {
                        drawRect(white, Offset(x.toFloat(), -4f), Size(2f, 2f), pulse.bass * alpha)
                    }
                    lcdStar(76f, -4f, .92f * alpha, 2)
                }
            }
        }
        for (i in 0..23) {
            val x = hinge - sign * (8 + i % 3 * 8) + round(4 * sin(i * 23f + pulse.time * 1.4f))
            drawRect(lamp, Offset(x, 190f + i * 4), Size(2f + i % 5, 1f),
                alpha * (.13f + .33f * pulse.bass))
        }
    }
}

private fun DrawScope.drawLandmark(
    art: LcdCities, city: LcdCity, pulse: LcdPulse, alpha: Float, bridgeDegrees: Float,
) {
    if (city == LcdCity.MOSCOW) return drawMoscow(art.moscow, pulse, alpha)
    // Both images contain the quiet scene above the lit one. Only the
    // windows, reflections and lamps change between the two frames.
    val image = if (city == LcdCity.VOLGOGRAD) art.volgograd else art.petersburg
    // Compensate for source-over blending so the overall fade is independent of the beat.
    val lit = alpha * (pulse.power * 1.35f - .20f).coerceIn(0f, 1f)
    if (lit < alpha) drawImage(image, srcSize = frameSize, dstSize = frameSize,
        alpha = (alpha - lit) / (1f - lit), filterQuality = FilterQuality.None)
    if (lit > 0f) drawImage(image, srcOffset = IntOffset(0, 300), srcSize = frameSize, dstSize = frameSize,
        alpha = lit, filterQuality = FilterQuality.None)
    if (city == LcdCity.VOLGOGRAD) {
        // Keep the flame rooted in the centre of the bronze star as it rises.
        val height = art.flame.height + (5 * pulse.energy + sin(pulse.time * 2.5f)).roundToInt()
        val base = IntOffset(198 - art.flame.width / 2, 256 - height)
        drawImage(art.flame, dstOffset = base, dstSize = IntSize(art.flame.width, height),
            alpha = alpha, filterQuality = FilterQuality.None)
    } else drawBridge(art.bridge, pulse, bridgeDegrees, alpha)
}

internal fun DrawScope.drawLcdCity(
    art: LcdCities, pulse: LcdPulse, origin: Offset, board: Size, survival: Boolean,
    finale: Boolean = false,
) {
    val width = min(size.width, board.height * .84f)
    val height = min(board.height, width / .64f)
    val left = (size.width - width) / 2
    val top = origin.y + board.height - height
    val sx = width / 216
    val sy = height / 300
    val stop = pulse.stop
    clipRect(left, origin.y, left + width, top + height) {
        drawRect(Color(0xFF20251F))
        translate(left, top) {
            scale(sx, sy, Offset.Zero) {
                if (stop.blend < 1f) drawLandmark(art, stop.previous, pulse, 1f, 62f)
                drawLandmark(art, stop.city, pulse, stop.blend, stop.bridgeDegrees)
            }
        }
        if (!finale) drawRect(shade, origin, board, .59f)
        translate(left, top) {
            scale(sx, sy, Offset.Zero) {
                drawLcdSky(pulse)
            }
        }
    }
    if (!finale && !survival && origin.x >= 4 * sx) drawLcdMeters(origin, board, sx, pulse)
}

private fun DrawScope.lcdStar(x: Float, y: Float, alpha: Float, r: Int) {
    drawRect(lamp, Offset(x - r, y), Size(2f * r + 1, 1f), alpha * .68f)
    drawRect(lamp, Offset(x, y - r), Size(1f, 2f * r + 1), alpha * .68f)
    drawRect(white, Offset(x, y), Size(1f, 1f), alpha)
}

// Keep the sky above the roofs, sword and moving bridge during both halves of a dissolve.
private fun LcdCity.skyLimit(x: Float): Int = when (this) {
    LcdCity.MOSCOW -> when {
        x < 10 || x in 26f..36f -> 75
        x < 26 -> 21
        x in 53f..77f -> 101
        x in 177f..201f -> 80
        x >= 201 -> 118
        x >= 155 -> 129
        else -> 154
    }
    LcdCity.VOLGOGRAD -> if (x < 17) 10 else if (x < 77) 90 else 185
    LcdCity.PETERSBURG -> if (x < 23) 31 else if (x in 78f..138f) 148 else 84
}

private fun DrawScope.drawLcdSky(p: LcdPulse) {
    val stop = p.stop
    fun limit(x: Float): Int {
        val roof = stop.city.skyLimit(x)
        return if (stop.blend < 1f) min(roof, stop.previous.skyLimit(x)) else roof
    }
    val t = p.time
    val rise = if (p.wave < 0f) 0f else sin(PI.toFloat() * p.wave)
    val intensity = .14f + .52f * rise
    for (x in 0..214 step 2) {
        val crest = round(51 + sin(x * .036f + t * 1.9f) * 14 +
            sin(x * .087f - t * .68f) * 6 + sin(x * .015f + t * .9f) * 16)
        val left = x.toFloat()
        if (crest >= limit(left)) continue
        val depth = 7 + 6 * cos(x * .043f + t)
        val light = intensity * if (x in 34..182) .12f else .26f
        for (j in 1..depth.toInt()) {
            if ((x / 2 + j * 3) % 4 == 0) continue
            val fade = 1 - j / depth
            drawRect(lamp, Offset(left, crest - 3 * j), Size(2f, 2f), light * fade * fade)
        }
        drawRect(lamp, Offset(left, crest), Size(2f, 1f), intensity * .49f)
    }
    for (i in 0..103) {
        val x = (i * 71 % 215).toFloat()
        val y = (i * i * 13 + i * 31 + 7) % 181f
        if (y + 3 >= limit(x)) continue
        val hit = if (i % 5 == (t * 5).toInt() % 5) p.hat * .82f else .05f
        val light = (.18f + .27f * sin(i + t * 2) + hit).coerceIn(0f, 1f)
        if (light <= 0f) continue
        if (i % 12 == 0) lcdStar(x, y, light, 1 + (2 * p.hat).roundToInt())
        else drawRect(white, Offset(x, y), Size(1f, 1f), light)
    }
    if (p.melody < .22f && p.wave < 0f) return
    val phase = t / 1.61f
    val u = (phase % 1f) * 1.83f
    if (u >= 1f) return
    val n = phase.toInt()
    val x = round(64 + n * 73 % 140 - u * 55)
    val y = round(4 + n * 31 % 63 + u * 32)
    if (y + 1 >= limit(x)) return
    val light = sin(u * PI.toFloat()) * .82f
    for (j in 1..11) {
        drawRect(lamp, Offset(x + round(j * 1.6f), y - j), Size(1f, 1f), light * (1 - j / 12f))
    }
    lcdStar(x, y, light, 1)
}

private fun DrawScope.drawLcdMeters(origin: Offset, board: Size, unit: Float, p: LcdPulse) {
    val step = board.height / 42
    for (side in 0..1) {
        val x = if (side == 0) origin.x - 3 * unit else origin.x + board.width + unit
        val beat = if (side == 0) p.kick else p.snare
        val level = ((.04f + .28f * p.bass + .25f * p.energy + .52f * beat) * 42).roundToInt().coerceAtMost(41)
        for (i in 0..41) {
            val y = origin.y + board.height - step * (i + 1)
            val wave = (1 - abs(p.wave * 2500 - i * 32) / 210).coerceAtLeast(0f)
            val light = if (i == level) 1f else if (i < level) .69f else .13f
            drawRect(if (i == level || wave > .5f) white else lamp,
                Offset(x, y), Size(2 * unit, step * .57f), max(light, wave))
        }
    }
}
