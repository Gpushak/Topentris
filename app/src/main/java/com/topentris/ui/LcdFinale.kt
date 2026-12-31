package com.topentris.ui

import android.graphics.Bitmap
import android.graphics.Canvas as PixelCanvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.topentris.audio.Effects
import com.topentris.game.*
import kotlinx.coroutines.delay
import kotlin.math.*

// Same 12-pixel segments and 8 Hz cadence as the LCD sketches.
private const val CELL = 12
private const val W = COLS * CELL
private const val H = ROWS * CELL
private const val PAD = 48
private const val HIT = 6

@Composable
internal fun LcdFinale(
    snap: GameSnapshot, rise: GameEngine.FatalRise?, lcd: LcdMotion,
    field: androidx.compose.ui.geometry.Rect, foreground: Boolean, effects: Effects, finish: () -> Unit,
) {
    val v = LocalVisuals.current
    val music = LocalLcdMusic.current
    val insets = WindowInsets.safeDrawing
    val painter = remember(lcd) { LcdFinalePainter(FinaleBoard(snap, rise), v) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var frame by remember(lcd) { mutableIntStateOf(0) }
    LaunchedEffect(lcd, foreground) {
        if (!foreground) return@LaunchedEffect
        while (frame < 33) {
            delay(LCD_FRAME_MS)
            frame++
            if (rise != null && frame == 4) effects.playSurvivalRise()
        }
        finish()
    }
    Canvas(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val f = frame
        val survival = snap.survival != null
        val start = fieldMetrics(field.width, field.height, survival)
        val zoom = if (field.isEmpty) 1f else finaleEase(f / 5f)
        val unit = start.cell / CELL * (1 - zoom) + min(size.width / 170, size.height / 301) * zoom
        val center = lerp(field.center - origin, size.center + Offset(0f, 9 * unit), zoom)
        val top = center.y - 159 * unit
        drawLcdCity(lcd.cities, music?.city ?: lcd.frozen, Offset(0f, top),
            Size(size.width, 300 * unit), survival, finale = true)
        if (rise == null && f >= 15) {
            val reveal = finaleEase((f - 28) / 5f)
            val y = -insets.getTop(this) * (1 - reveal) + (size.height + insets.getBottom(this)) * reveal
            clipRect(-size.width, y, size.width * 2, size.height * 2) {
                drawGameScrim(v.field.copy(alpha = finaleEase((f - 15) / 7f)), insets)
                if (reveal > 0f) drawRect(v.accent, Offset(-size.width, y), Size(size.width * 3, unit), .58f)
            }
        }
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, Offset.Zero)
            translate(-W / 2f - PAD, -H / 2f - PAD)
        }) { painter.draw(this, f) }
    }
}

private class LcdFinalePainter(private val board: FinaleBoard, v: Visuals) {
    private val dark = v.field.toArgb()
    private val white = v.text.toArgb()
    private val light = v.piece(Piece.T).toArgb()
    private val accent = v.accent.toArgb()
    private val mid = v.piece(Piece.GARBAGE).toArgb()
    private val edge = v.edge.toArgb()
    private val grid = v.grid.toArgb()
    private val ink = Piece.entries.map { v.piece(it).toArgb() }
    private val hit = (board.mouth * CELL).roundToInt()
    private val crack = if (board.rows > 0) LcdCracks(hit) else null
    private val slab = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private val glass = PixelCanvas(slab)
    private val paint = Paint(0)
    private val source = Rect()
    private val target = Rect()

    // Keep the previous LCD exposure as a faint trail. Only rasterize once per tick.
    private class Exposure {
        val bitmap = Bitmap.createBitmap(W + 2 * PAD, H + 2 * PAD, Bitmap.Config.ARGB_8888)
        val canvas = PixelCanvas(bitmap).apply { translate(PAD.toFloat(), PAD.toFloat()) }
        val image = bitmap.asImageBitmap()
    }
    private var current = Exposure()
    private var trail = Exposure()
    private var last = -1

    fun draw(scope: DrawScope, frame: Int) = with(scope) {
        if (frame != last) {
            val reuse = trail
            trail = current
            current = reuse
            current.bitmap.eraseColor(0)
            with(current.canvas) {
                save()
                when {
                    frame <= HIT -> prelude(frame)
                    crack != null -> fracture(frame - HIT, crack)
                    else -> shutdown(frame - HIT)
                }
                restore()
            }
            last = frame
        }
        if (frame in 1..30) drawImage(trail.image, alpha = if (crack != null) .10f else .155f,
            filterQuality = FilterQuality.None)
        drawImage(current.image, filterQuality = FilterQuality.None)
    }

    private fun PixelCanvas.box(x: Int, y: Int, w: Int, h: Int, color: Int, alpha: Float = 1f) {
        paint.color = color
        paint.alpha = (255 * alpha).roundToInt().coerceIn(0, 255)
        drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), paint)
    }

    private fun PixelCanvas.star(x: Int, y: Int, r: Int, color: Int) {
        box(x - r, y, 2 * r + 1, 1, color)
        box(x, y - r, 1, 2 * r + 1, color)
        box(x, y, 1, 1, white)
    }

    private fun PixelCanvas.tile(x: Int, y: Int, color: Int) {
        box(x + 1, y + 1, 11, 11, color)
        box(x + 2, y + 2, 9, 9, dark)
        box(x + 3, y + 3, 7, 7, color)
    }

    private fun PixelCanvas.stack(lift: Int, hot: Boolean) {
        board.forEachTile { x, y, type, space ->
            val offset = min(lift, space * CELL)
            tile(x * CELL, y * CELL - offset, if (hot && y >= ROWS) white else ink[type.ordinal])
        }
    }

    private fun PixelCanvas.rim() {
        box(-2, -1, 2, H + 2, accent)
        box(W, -1, 2, H + 2, accent)
        box(0, H, W, 2, accent)
    }

    private fun PixelCanvas.prelude(f: Int) {
        box(0, 0, W, H, dark, .67f)
        for (x in 1 until COLS) box(x * CELL, 0, 1, H, edge, .23f)
        for (y in 1 until ROWS) box(0, y * CELL, W, 1, edge, .23f)
        save()
        clipRect(0, 0, W, H)
        stack(board.liftPixels(f), true)
        restore()
        rim()
        box(0, -2, W, 2, accent)
        if (crack != null) {
            val a = if (f % 3 == 0) 1f else .49f
            for (i in 1..board.rows) box(-9, H - CELL * i, 4, 10, white, a)
            for (i in 0..3) {
                val y = H - 23 - i * 11 + f % 3 * 3
                for (j in 0..3) {
                    box(-10 + j, y - j, 1, 2, light, a)
                    box(-4 - j, y - j, 1, 2, light, a)
                }
            }
            if (f >= 4) box(0, H - 2, W, 3, white)
        } else if (f > 2) {
            for (x in 4..5) for (y in 0..1) {
                box(x * CELL + 1, y * 4 + 1, 10, 4, white)
                box(x * CELL + 2, y * 4 + 2, 8, 2, dark)
            }
            box(0, -2, W, 2, white)
        }
    }

    private fun PixelCanvas.fracture(t: Int, cracks: LcdCracks) {
        when (t) {
            1 -> translate(-1f, -3f)
            2 -> translate(1f, 2f)
            3 -> translate(-1f, -1f)
        }
        slab.eraseColor(dark)
        glass.stack(board.liftPixels(t + HIT), t < 4)
        for (i in 0 until 24) {
            val x = hit + ((noise(i) - .5f) * min(W, t * 11)).roundToInt()
            val depth = (max(0, t - 4) * noise(i + 140) * 29).roundToInt().coerceAtMost(H)
            glass.box(x, 0, if (i % 4 == 0) 3 else 1, depth, dark, .85f)
            glass.box(x + 1, depth, 1, 4, light, .5f)
        }
        for (i in cracks.shards.indices) {
            val age = max(0f, t - 6 - 1.1f * min(i, 8 - i) - noise(i) * 2)
            val dx = ((i - 4) * age * age * .3f).roundToInt()
            val dy = (age * age * 2.3f - age * (5 + noise(i) * 5)).roundToInt()
            if (dy > H + 14) continue
            save()
            translate(dx.toFloat(), dy.toFloat())
            save()
            clipPath(cracks.shards[i])
            drawBitmap(slab, 0f, 0f, null)
            if (age > 1) box(0, 0, W, H, dark, (age - 1) / 16)
            restore()
            if (i > 0 && age < 11) {
                val ray = cracks.rays[i]
                for (j in 1..ray.lastIndex) {
                    val p = ray[j]
                    if (p.y > t * 38) break
                    val prev = ray[j - 1]
                    seam(prev, p, dark, 3f)
                    seam(prev, p, if (t < 8) white else accent, 1f)
                    if (j % 6 == 2 && age < 1) {
                        val dir = if (i % 2 == 1) 1 else -1
                        val fork = Cell(p.x + 6 * dir, p.y + 5)
                        seam(p, fork, white, 1f)
                        seam(fork, Cell(p.x + 4 * dir, p.y + 10), accent, 1f)
                    }
                }
            }
            restore()
        }
        if (t <= 6) {
            rim()
            box(0, -2, hit - 13, 2, light)
            box(hit + 13, -2, W - hit - 13, 2, light)
        }
        if (t < 8) star(hit, 0, 9 - t, white)
        for (i in 0 until 76) {
            val u = t - noise(i + 19) * 8
            if (u !in 0f..14f) continue
            val x = hit + ((noise(i + 12) - .5f) * u * 22).roundToInt()
            val y = (-noise(i + 87) * 10 * u + u * u * 1.7f).roundToInt()
            box(x, y, i % 2 + 1, 1 + i % 3, light, 1 - u / 15)
        }
    }

    private fun PixelCanvas.seam(a: Cell, b: Cell, color: Int, width: Float) {
        paint.strokeWidth = width
        paint.color = color
        drawLine(a.x + .5f, a.y + .5f, b.x + .5f, b.y + .5f, paint)
    }

    private fun PixelCanvas.shutdown(t: Int) {
        if (t < 15) {
            slab.eraseColor(dark)
            for (y in 0 until ROWS) for (x in 0 until COLS) {
                val piece = board.snap.cellAt(x, y)
                val sweep = t * 3 - y
                val left = x * CELL
                val top = y * CELL
                when {
                    sweep < 0 -> if (piece != null) glass.tile(left, top, ink[piece.ordinal])
                    sweep <= 3 -> glass.tile(left, top, white)
                    else -> {
                        glass.tile(left, top, if (piece == null) edge else mid)
                        glass.box(left + 3, top + 3, 5, 5, if (piece == null) grid else light)
                    }
                }
            }
            // Compress four-pixel scan bands independently, keeping their edges sharp.
            val h = lcdBandHeight(t)
            val top = (H - h) / 2
            for (i in 0 until H / 4) {
                val offset = if (t < 4 || i % 5 == 0) 0 else
                    ((noise(i + (t + HIT) * 57) - .5f) * min(1f, (t - 3) / 6f) * 7).roundToInt()
                val row = top + i * h * 4 / H
                val next = top + (i + 1) * h * 4 / H
                if (next <= row) continue
                source.set(0, i * 4, W, i * 4 + 4)
                target.set(offset, row, W + offset, next)
                drawBitmap(slab, source, target, null)
                if (t > 5 && i % 3 == 0) box(offset, row, W, 1, dark, .45f)
            }
            box(-2, top, 2, h, accent)
            box(W, top, 2, h, accent)
            box(-2, top - 1, W + 4, 1, white)
            box(-2, top + h, W + 4, 1, white)
        }
        if (t in 14..21) {
            val w = lcdBandWidth(t)
            val left = (W - w) / 2
            for (i in -4..4) box(left, H / 2 + i, w, 1, if (abs(i) < 2) white else accent, 1 - abs(i) / 5f)
            box(left - 6, H / 2, w + 12, 1, white)
        }
        if (t in 16..25) star(W / 2, H / 2, 6 - abs(21 - t), if (t < 24) white else mid)
    }
}

internal fun FinaleBoard.liftPixels(frame: Int) = rows * CELL * (frame - 4).coerceIn(0, 4) / 4
internal fun lcdBandHeight(t: Int) = H - ((H - 3) * finaleEase((t - 8) / 7f)).roundToInt()
internal fun lcdBandWidth(t: Int) = W - (W * finaleEase((t - 16) / 5f)).roundToInt()

private fun noise(seed: Int) = (abs(sin(632.71 * seed + 43.21) * 71113) % 1).toFloat()

// Adjacent fragments share the exact same jagged boundary until they separate.
private class LcdCracks(hit: Int) {
    val rays = listOf(
        Cell(0, 0), Cell(0, 51), Cell(0, 140), Cell(0, H), Cell(44, H),
        Cell(89, H), Cell(W, H), Cell(W, 127), Cell(W, 42), Cell(W, 0),
    ).mapIndexed { i, end ->
        if (end.y == 0) listOf(Cell(hit, 0), end) else List(25) { j ->
            val q = j / 24f
            val jitter = (noise(j + 100 * i) - .5f) * min(1f, q * 8) * (1 - q) * 14
            Cell((hit + (end.x - hit) * q + jitter).roundToInt(), (end.y * q + jitter * .48f).roundToInt())
        }
    }
    val shards = rays.zipWithNext { left, right ->
        Path().apply {
            moveTo(hit.toFloat(), 0f)
            for (p in left) lineTo(p.x.toFloat(), p.y.toFloat())
            for (p in right.asReversed()) lineTo(p.x.toFloat(), p.y.toFloat())
            close()
        }
    }
}
